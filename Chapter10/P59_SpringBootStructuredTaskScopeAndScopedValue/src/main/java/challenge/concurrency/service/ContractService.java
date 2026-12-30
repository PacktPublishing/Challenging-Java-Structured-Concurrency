package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class ContractService {

    private static final Logger logger = Logger.getLogger(ContractService.class.getName());
    private static final int LATENCY = 3000;

    public boolean checkContractValidity(User user) {
        
        logger.info(() -> "Checking contract validity of " + user + " | ticket " + TICKET_ID.orElse("UNKNOWN"));
        simulateLatency(LATENCY);
        
        return true;
    }

    public boolean checkUserPaymentsOnTime(User user) {
        
        logger.info(() -> "Checking if payments are on time for " + user + " | ticket " + TICKET_ID.orElse("UNKNOWN"));
        simulateLatency(LATENCY);
        
        return true;
    }

    private void simulateLatency(long maxMillis) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(maxMillis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Contract check interrupted", ex);
        }
    }
}
