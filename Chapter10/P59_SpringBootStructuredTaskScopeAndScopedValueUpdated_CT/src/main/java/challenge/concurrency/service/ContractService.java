package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.BATCH_ID;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class ContractService {

    private static final Logger logger = Logger.getLogger(ContractService.class.getName());
    private static final int MAX_LATENCY_MS = 2000;

    // allow at most 3 concurrent virtual threads to hit the legacy billing backend
    private final Semaphore legacyApiBulkhead = new Semaphore(3, true);

    public record BulkheadResult(boolean valid, long waitedMillis) {}

    public BulkheadResult checkContractValidity(User user) throws InterruptedException {
        return executeWithBulkhead(user, "contract validity");
    }

    public BulkheadResult checkUserPaymentsOnTime(User user) throws InterruptedException {
        return executeWithBulkhead(user, "payment history");
    }

    private BulkheadResult executeWithBulkhead(User user, String operation) throws InterruptedException {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        String batchPrefix = BATCH_ID.isBound() ? "batch=" + BATCH_ID.get() + " | " : "";
        long maxWait = ctx.tier().bulkheadWaitMillis();

        long queueStart = System.currentTimeMillis();
        boolean acquired = legacyApiBulkhead.tryAcquire(maxWait, TimeUnit.MILLISECONDS);
        long waitedMillis = System.currentTimeMillis() - queueStart;

        if (!acquired) {
            throw new IllegalStateException(
                    "Bulkhead full: timed out after " + maxWait + "ms waiting for " + operation);
        }

        try {
            logger.info(() -> String.format(
                    "[%sticket=%s | tier=%s | queued=%dms | permitsLeft=%d] Checking %s for %s",
                    batchPrefix, ctx.ticketId(), ctx.tier(), waitedMillis,
                    legacyApiBulkhead.availablePermits(), operation, user.name()));

            Thread.sleep(ThreadLocalRandom.current().nextLong(250, MAX_LATENCY_MS));
            
            return new BulkheadResult(true, waitedMillis);
        } finally {
            legacyApiBulkhead.release();
        }
    }
}
