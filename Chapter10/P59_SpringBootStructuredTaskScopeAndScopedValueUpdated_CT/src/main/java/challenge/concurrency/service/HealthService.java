package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.BATCH_ID;
import static challenge.concurrency.ticket.Ticket.NODE_NAME;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    private static final Logger logger = Logger.getLogger(HealthService.class.getName());
    
    private static final int MAX_LATENCY_MS = 3500;
    private static final long HEDGE_DELAY_MS = 400;

    public enum StatusType { OK, WARNING, NOT_WORKING }
    public record Status(StatusType statusType, String servedByNode, boolean hedged) {}

    public Status checkInternetService(User user) throws InterruptedException {
        return raceWithHedge(user, "Internet");
    }

    public Status checkMobileService(User user) throws InterruptedException {
        return raceWithHedge(user, "Mobile");
    }

    public Status checkTVService(User user) throws InterruptedException {
        return raceWithHedge(user, "TV");
    }

    private Status raceWithHedge(User user, String serviceName) throws InterruptedException {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        
        String batchPrefix = BATCH_ID.isBound() ? "batch=" + BATCH_ID.get() + " | " : "";
        CountDownLatch primaryDoneOrFailed = new CountDownLatch(1);

        try (var raceScope = StructuredTaskScope.open(
                Joiner.<Status>anySuccessfulOrThrow(),
                cf -> cf.withName("hedge-" + serviceName.toLowerCase()))) {
            
            raceScope.fork(() -> ScopedValue.where(NODE_NAME, "PRIMARY-EU").call(() -> {
                
                try {
                    return probeNode(user, serviceName, ctx, batchPrefix, false);
                } finally {
                    primaryDoneOrFailed.countDown();
                }
            }));

            // apply HEDGE_DELAY_MS
            boolean primaryFinishedEarly = primaryDoneOrFailed.await(HEDGE_DELAY_MS, TimeUnit.MILLISECONDS);
            if (!primaryFinishedEarly) {
                
                logger.info(() -> String.format(
                        "[%sticket=%s] PRIMARY-EU exceeded %dms for %s - launching hedged BACKUP-US",
                        batchPrefix, ctx.ticketId(), HEDGE_DELAY_MS, serviceName));

                raceScope.fork(() -> ScopedValue.where(NODE_NAME, "BACKUP-US")
                        .call(() -> probeNode(user, serviceName, ctx, batchPrefix, true)));
            }

            return raceScope.join();
        } catch (ExecutionException ex) {
            throw new IllegalStateException("All diagnostic nodes failed for " 
                            + serviceName + " | ticket " + ctx.ticketId(), ex.getCause()
            );
        }
    }

    private Status probeNode(User user, String serviceName, RequestContext ctx,
            String batchPrefix, boolean hedged) throws InterruptedException {

        String node = NODE_NAME.orElse("LOCAL");
        long latency = ThreadLocalRandom.current().nextLong(150, MAX_LATENCY_MS);

        logger.info(() -> String.format(
                "[%sticket=%s | tier=%s | node=%s%s] Probing %s for %s (est. %dms)...",
                batchPrefix, ctx.ticketId(), ctx.tier(), node,
                hedged ? " (HEDGED)" : "", serviceName, user.name(), latency));

        Thread.sleep(latency);

        // simulate occasional 15% node glitch
        if (ThreadLocalRandom.current().nextInt(100) < 15) {
            throw new IllegalStateException("Node " + node + " returned 503 for " + serviceName);
        }

        return new Status(StatusType.OK, node, hedged);
    }
}
