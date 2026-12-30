package challenge.concurrency.service;

import challenge.concurrency.service.BestEffortReportJoiner.CheckOutcome;
import challenge.concurrency.service.BestEffortReportJoiner.DiagnosticReport;
import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadFactory;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class CheckingService {

    private static final Logger logger = Logger.getLogger(CheckingService.class.getName());

    private final UserService userService;
    private final ContractService contractService;
    private final HealthService healthService;
    private final EmailService emailService;

    public CheckingService(UserService userService, ContractService contractService,
            HealthService healthService, EmailService emailService) {
        this.userService = userService;
        this.contractService = contractService;
        this.healthService = healthService;
        this.emailService = emailService;
    }

    public void checkUserServicesAsync(String name) {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        User user = userService.findUser(name);

        Thread.ofVirtual().name("check-orchestrator-", 0).start(() ->
            ScopedValue.where(REQUEST_CONTEXT, ctx).run(() ->
                executeChecksWithReport(user, ctx, outcome -> {})
            )
        );
    }

    public DiagnosticReport checkUserServicesStreaming(String name, Consumer<CheckOutcome> progressListener) {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        User user = userService.findUser(name);
        
        return executeChecksWithReport(user, ctx, progressListener);
    }

    private DiagnosticReport executeChecksWithReport(User user, RequestContext ctx, Consumer<CheckOutcome> progressListener) {

        ThreadFactory factory = Thread.ofVirtual().name("check-worker-", 0).factory();
        Duration slaTimeout = Duration.ofMillis(ctx.tier().slaMillis());

        try (var scope = StructuredTaskScope.open(new BestEffortReportJoiner(), cf -> cf
                .withThreadFactory(factory)
                .withTimeout(slaTimeout))) {

            scope.fork(wrapCheck("Internet", progressListener, () -> {
                Status status = healthService.checkInternetService(user);
                return status.statusType() + " (via " + status.servedByNode() + ")";
            }));

            scope.fork(wrapCheck("Mobile", progressListener, () -> {
                Status status = healthService.checkMobileService(user);
                return status.statusType() + " (via " + status.servedByNode() + ")";
            }));

            scope.fork(wrapCheck("TV", progressListener, () -> {
                Status status = healthService.checkTVService(user);
                return status.statusType() + " (via " + status.servedByNode() + ")";
            }));

            scope.fork(wrapCheck("Contract Validity", progressListener, () ->
                contractService.checkContractValidity(user) ? "ACTIVE" : "EXPIRED"
            ));

            scope.fork(wrapCheck("Payment Status", progressListener, () ->
                contractService.checkUserPaymentsOnTime(user) ? "ON_TIME" : "OVERDUE"
            ));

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
            return new DiagnosticReport(java.util.List.of(), false);
        }
    }

    private Callable<CheckOutcome> wrapCheck(String checkName, Consumer<CheckOutcome> progressListener, Callable<String> task) {
        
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
