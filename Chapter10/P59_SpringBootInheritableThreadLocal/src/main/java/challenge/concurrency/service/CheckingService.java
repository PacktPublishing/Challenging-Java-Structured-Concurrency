package challenge.concurrency.service;

import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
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
        User user = userService.findUser(name);
     
        Thread.ofVirtual().name("check-orchestrator-", 0).start(() -> {
            
            String ticketId = TICKET_ID.get();
            AtomicReference<Throwable> firstError = new AtomicReference<>();
           
            List<Thread> workers = List.of(
                startWorker("check-internet", firstError, () -> {
                    Status internetStatus = healthService.checkInternetService(user);
                    emailService.send(user, internetStatus, "Internet");
                }),
                startWorker("check-mobile", firstError, () -> {
                    Status mobileStatus = healthService.checkMobileService(user);
                    emailService.send(user, mobileStatus, "Mobile");
                }),
                startWorker("check-tv", firstError, () -> {
                    Status tvStatus = healthService.checkTVService(user);
                    emailService.send(user, tvStatus, "TV");
                }),
                startWorker("check-contract", firstError, () ->
                    contractService.checkContractValidity(user)),
                startWorker("check-payments", firstError, () ->
                    contractService.checkUserPaymentsOnTime(user))
            );

            try {
                for (Thread worker : workers) {
                    worker.join();
                    if (firstError.get() != null) {
                        workers.forEach(Thread::interrupt);
                    }
                }

                Throwable error = firstError.get();
                if (error != null) {
                    logger.log(Level.SEVERE, "Service check failed for ticket " + ticketId, error);
                } else {
                    logger.info(() -> "Request complete for ticket " + ticketId);
                }
                
            } catch (InterruptedException ex) {
                workers.forEach(Thread::interrupt);
                Thread.currentThread().interrupt();
                logger.log(Level.WARNING, "Service check interrupted for ticket " + ticketId, ex);
            }
        });
    }

    private Thread startWorker(String name, AtomicReference<Throwable> firstError, Runnable task) {
        
        return Thread.ofVirtual().name(name + "-", 0).start(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                firstError.compareAndSet(null, t);
            }
        });
    }
}
