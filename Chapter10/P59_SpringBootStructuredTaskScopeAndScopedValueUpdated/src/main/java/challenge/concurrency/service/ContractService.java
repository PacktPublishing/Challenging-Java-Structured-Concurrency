package challenge.concurrency.service;

import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class ContractService {

    private static final Logger logger = Logger.getLogger(ContractService.class.getName());
    private static final int MAX_LATENCY_MS = 2500;

    public boolean checkContractValidity(User user) throws InterruptedException {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        
        logger.info(() -> String.format("[ticket=%s | tier=%s] Checking contract validity for %s",
                ctx.ticketId(), ctx.tier(), user.name()));
        
        simulateLatency();
        
        return true;
    }

    public boolean checkUserPaymentsOnTime(User user) throws InterruptedException {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        
        logger.info(() -> String.format("[ticket=%s | tier=%s] Checking payment history for %s",
                ctx.ticketId(), ctx.tier(), user.name()));
        
        simulateLatency();
        
        return true;
    }

    private void simulateLatency() throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextLong(200, MAX_LATENCY_MS));
    }
}
