package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.NODE_NAME;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    private static final Logger logger = Logger.getLogger(HealthService.class.getName());
    private static final int MAX_LATENCY_MS = 4500;

    public enum StatusType { OK, WARNING, NOT_WORKING }
    public record Status(StatusType statusType, String servedByNode) {}

    public Status checkInternetService(User user) throws InterruptedException {
        return raceDiagnosticNodes(user, "Internet");
    }

    public Status checkMobileService(User user) throws InterruptedException {
        return raceDiagnosticNodes(user, "Mobile");
    }

    public Status checkTVService(User user) throws InterruptedException {
        return raceDiagnosticNodes(user, "TV");
    }

    private Status raceDiagnosticNodes(User user, String serviceName) throws InterruptedException {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        // Nested StructuredTaskScope: first node to succeed wins and cancels the slower node
        try (var raceScope = StructuredTaskScope.open(
                Joiner.<Status>anySuccessfulOrThrow(),
                cf -> cf.withName("race-" + serviceName.toLowerCase()))) {

            raceScope.fork(() -> ScopedValue.where(NODE_NAME, "PRIMARY-EU")
                    .call(() -> probeNode(user, serviceName, ctx)));

            raceScope.fork(() -> ScopedValue.where(NODE_NAME, "BACKUP-US")
                    .call(() -> probeNode(user, serviceName, ctx)));

            return raceScope.join();
            
        } catch (ExecutionException ex) {
            throw new IllegalStateException("All diagnostic nodes failed for " 
                    + serviceName + " | ticket " + ctx.ticketId(), ex.getCause());
        }
    }

    private Status probeNode(User user, String serviceName, RequestContext ctx) throws InterruptedException {
        
        String node = NODE_NAME.orElse("LOCAL");        
        long latency = ThreadLocalRandom.current().nextLong(300, MAX_LATENCY_MS);

        logger.info(() -> String.format("[ticket=%s | tier=%s | node=%s] Probing %s for %s (est. %dms)...",
                ctx.ticketId(), ctx.tier(), node, serviceName, user.name(), latency));

        Thread.sleep(latency);

        // simulate occasional node glitch (10% chance) so the backup node can rescue the check
        if (ThreadLocalRandom.current().nextInt(10) == 0) {
            throw new IllegalStateException("Node " + node + " returned 503 for " + serviceName);
        }

        return new Status(StatusType.OK, node);
    }
}
