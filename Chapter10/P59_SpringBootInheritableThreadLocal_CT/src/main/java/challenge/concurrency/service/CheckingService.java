package challenge.concurrency.service;

import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

            // each submitted task spawns a new child virtual thread inheriting TICKET_ID
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                
                List<Future<?>> tasks = List.of(
                    executor.submit(() -> {
                        Status internetStatus = healthService.checkInternetService(user);
                        emailService.send(user, internetStatus, "Internet");
                    }),
                    executor.submit(() -> {
                        Status mobileStatus = healthService.checkMobileService(user);
                        emailService.send(user, mobileStatus, "Mobile");
                    }),
                    executor.submit(() -> {
                        Status tvStatus = healthService.checkTVService(user);
                        emailService.send(user, tvStatus, "TV");
                    }),
                    executor.submit(() -> contractService.checkContractValidity(user)),
                    executor.submit(() -> contractService.checkUserPaymentsOnTime(user))
                );

                try {
                    for (Future<?> task : tasks) {
                        task.get();
                    }
                    
                    logger.info(() -> "Request complete for ticket " + ticketId);
                    
                } catch (ExecutionException ex) {
                    tasks.forEach(task -> task.cancel(true));
                    logger.log(Level.SEVERE, "Service check failed for ticket " + ticketId, ex.getCause());
                } catch (InterruptedException ex) {
                    tasks.forEach(task -> task.cancel(true));
                    Thread.currentThread().interrupt();
                    logger.log(Level.WARNING, "Service check interrupted for ticket " + ticketId, ex);
                }
            }
        });
    }
}
