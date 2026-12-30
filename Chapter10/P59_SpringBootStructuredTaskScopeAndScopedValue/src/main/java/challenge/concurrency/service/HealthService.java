package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    private static final Logger logger = Logger.getLogger(HealthService.class.getName());
    private static final int LATENCY = 5000;

    public enum StatusType { OK, WARNING, NOT_WORKING }
    public record Status(StatusType statusType) {}

    public Status checkInternetService(User user) {
        
        logger.info(() -> "Checking internet service for " + user + " | ticket " + TICKET_ID.orElse("UNKNOWN"));
        simulateLatency(LATENCY);
        
        return new Status(StatusType.OK);
    }

    public Status checkMobileService(User user) {
        
        logger.info(() -> "Checking mobile service for " + user + " | ticket " + TICKET_ID.orElse("UNKNOWN"));
        simulateLatency(LATENCY);
        
        return new Status(StatusType.OK);
    }

    public Status checkTVService(User user) {
        
        logger.info(() -> "Checking TV service for " + user + " | ticket " + TICKET_ID.orElse("UNKNOWN"));
        simulateLatency(LATENCY);
        
        return new Status(StatusType.OK);
    }

    private void simulateLatency(long maxMillis) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(maxMillis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Health check interrupted", ex);
        }
    }
}
