package challenge.concurrency.service;

import challenge.concurrency.service.BestEffortReportJoiner.CheckOutcome;
import challenge.concurrency.service.BestEffortReportJoiner.DiagnosticReport;
import challenge.concurrency.service.ContractService.BulkheadResult;
import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.BATCH_ID;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import challenge.concurrency.ticket.Ticket.UserTier;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.ThreadFactory;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class CheckingService {

    private static final Logger logger = Logger.getLogger(CheckingService.class.getName());
    private static final Duration BATCH_SLA = Duration.ofSeconds(8);

    public record BatchReport(String batchId, int totalCustomers, boolean batchTimedOut, List<DiagnosticReport> reports) {}

    private final UserService userService;
    private final ContractService contractService;
    private final HealthService healthService;
    private final EmailService emailService;
    private final SingleflightCoalescer singleflight;

    public CheckingService(UserService userService, ContractService contractService,
            HealthService healthService, EmailService emailService,
            SingleflightCoalescer singleflight) {
        this.userService = userService;
        this.contractService = contractService;
        this.healthService = healthService;
        this.emailService = emailService;
        this.singleflight = singleflight;
    }

    public void checkUserServicesAsync(String name) {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        Thread.ofVirtual().name("check-orchestrator-", 0).start(() ->
            ScopedValue.where(REQUEST_CONTEXT, ctx).run(() ->
                runWithSingleflight(name, ctx, outcome -> {})));
    }

    public DiagnosticReport checkUserServicesStreaming(String name, Consumer<CheckOutcome> progressListener) {
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        return runWithSingleflight(name, ctx, progressListener);
    }
        
    public BatchReport checkBatchUsers(List<String> customerNames, UserTier tier) {
        
        String batchId = UUID.randomUUID().toString();
        ThreadFactory batchFactory = Thread.ofVirtual().name("batch-customer-", 0).factory();
        var batchJoiner = new BatchJoiner(batchId, customerNames);

        return ScopedValue.where(BATCH_ID, batchId).call(() -> {
            
            try (var batchScope = StructuredTaskScope.open(
                    batchJoiner, cf -> cf.withThreadFactory(batchFactory).withTimeout(BATCH_SLA))) {

                for (String rawName : customerNames) {
                    
                    String cleanName = rawName.trim();
                    RequestContext customerCtx = new RequestContext(
                            UUID.randomUUID().toString(), tier, Instant.now().plusMillis(tier.slaMillis()));
                    
                    batchScope.fork(() ->
                        ScopedValue.where(REQUEST_CONTEXT, customerCtx).call(() ->
                            runWithSingleflight(cleanName, customerCtx, outcome -> {})
                        )
                    );
                }

                BatchReport report = batchScope.join();
                
                logger.info(() -> String.format("Batch %s finished for %d customers (timedOut=%s)",
                        batchId, customerNames.size(), report.batchTimedOut()));
                
                return report;

            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                logger.log(Level.WARNING, "Batch " + batchId + " interrupted", ex);
                
                return new BatchReport(batchId, customerNames.size(), true, List.of());
            }
        });
    }

    private static final class BatchJoiner
            implements Joiner<DiagnosticReport, BatchReport, RuntimeException> {

        private final String batchId;
        private final List<String> customerNames;
        private final List<Subtask<DiagnosticReport>> subtasks = new CopyOnWriteArrayList<>();

        BatchJoiner(String batchId, List<String> customerNames) {
            this.batchId = batchId;
            this.customerNames = customerNames;
        }

        @Override
        public boolean onFork(Subtask<DiagnosticReport> subtask) {
            subtasks.add(subtask);
            
            return false;
        }

        @Override
        public boolean onComplete(Subtask<DiagnosticReport> subtask) {
            
            return false;
        }

        @Override
        public BatchReport timeout() {
            return buildBatchReport(true);
        }

        @Override
        public BatchReport result() {
            return buildBatchReport(false);
        }

        private BatchReport buildBatchReport(boolean timedOut) {
            
            List<DiagnosticReport> reports = new ArrayList<>(subtasks.size());
            
            for (int i = 0; i < subtasks.size(); i++) {
                
                Subtask<DiagnosticReport> task = subtasks.get(i);
                String name = customerNames.get(i).trim();
                
                if (task.state() == Subtask.State.SUCCESS) {
                    reports.add(task.get());
                } else {
                    reports.add(new DiagnosticReport(name, "BATCH-CANCELLED", 
                            List.of(new CheckOutcome("Batch SLA", false, "Cancelled when 8s batch SLA expired")),
                            true, false));
                }
            }
            
            return new BatchReport(batchId, customerNames.size(), timedOut, reports);
        }
    }


    private DiagnosticReport runWithSingleflight(String name, RequestContext ctx,
            Consumer<CheckOutcome> progressListener) {

        String coalescingKey = name.toLowerCase() + ":" + ctx.tier().name();
        User user = userService.findUser(name);

        return singleflight.execute(coalescingKey, ctx.ticketId(), progressListener,
                broadcastListener -> executeChecksWithReport(user, ctx, broadcastListener)
        );
    }

    private DiagnosticReport executeChecksWithReport(User user,
            RequestContext ctx, Consumer<CheckOutcome> progressListener) {

        ThreadFactory factory = Thread.ofVirtual().name("check-worker-", 0).factory();
        Duration slaTimeout = Duration.ofMillis(ctx.tier().slaMillis());

        try (var scope = StructuredTaskScope.open(
                new BestEffortReportJoiner(user.name(), ctx.ticketId()),
                cf -> cf.withThreadFactory(factory).withTimeout(slaTimeout))) {

            scope.fork(wrapCheck("Internet", progressListener, () -> {
                Status status = healthService.checkInternetService(user);
                return formatHealthStatus(status);
            }));

            scope.fork(wrapCheck("Mobile", progressListener, () -> {
                Status status = healthService.checkMobileService(user);
                return formatHealthStatus(status);
            }));

            scope.fork(wrapCheck("TV", progressListener, () -> {
                Status status = healthService.checkTVService(user);
                return formatHealthStatus(status);
            }));

            scope.fork(wrapCheck("Contract Validity", progressListener, () -> {
                BulkheadResult res = contractService.checkContractValidity(user);
                return "ACTIVE (bulkhead wait: " + res.waitedMillis() + "ms)";
            }));

            scope.fork(wrapCheck("Payment Status", progressListener, () -> {
                BulkheadResult res = contractService.checkUserPaymentsOnTime(user);
                return "ON_TIME (bulkhead wait: " + res.waitedMillis() + "ms)";
            }));

            DiagnosticReport report = scope.join();
            emailService.sendConsolidatedReport(user, report);

            if (report.timedOut()) {
                logger.log(Level.WARNING, "SLA timeout ({0}ms) reached for ticket {1}",
                        new Object[]{slaTimeout.toMillis(), ctx.ticketId()});
            } else {
                logger.info(() -> "Diagnostics finished for ticket " + ctx.ticketId());
            }
            
            return report;

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Diagnostics interrupted for ticket " + ctx.ticketId(), ex);
            
            return new DiagnosticReport(user.name(), ctx.ticketId(), List.of(), false, false);
        }
    }

    private String formatHealthStatus(Status status) {
        
        return status.statusType() + " (via " + status.servedByNode() 
                + (status.hedged() ? " · HEDGED)" : ")");
    }

    private Callable<CheckOutcome> wrapCheck(String checkName,
            Consumer<CheckOutcome> progressListener, Callable<String> task) {
        
        return () -> {
            try {
                String details = task.call();
                CheckOutcome outcome = CheckOutcome.ok(checkName, details);
                progressListener.accept(outcome);
                
                return outcome;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw ex;
            } catch (Exception ex) {
                CheckOutcome outcome = CheckOutcome.failure(checkName, ex);
                progressListener.accept(outcome);
                
                return outcome;
            }
        };
    }
}
