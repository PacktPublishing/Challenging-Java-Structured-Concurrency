package challenge.concurrency.service;

import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadFactory;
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
        String ticketId = TICKET_ID.orElse("UNKNOWN");
        User user = userService.findUser(name);

        Thread.ofVirtual().name("check-orchestrator-", 0).start(() ->
            ScopedValue.where(TICKET_ID, ticketId).run(() -> runChecks(user, ticketId))
        );
    }

    private void runChecks(User user, String ticketId) {
        ThreadFactory factory = Thread.ofVirtual().name("check-worker-", 0).factory();

        try (var scope = StructuredTaskScope.open(cf -> cf.withThreadFactory(factory))) {

            scope.fork(() -> {
                Status internetStatus = healthService.checkInternetService(user);
                emailService.send(user, internetStatus, "Internet");
            });
            scope.fork(() -> {
                Status mobileStatus = healthService.checkMobileService(user);
                emailService.send(user, mobileStatus, "Mobile");
            });
            scope.fork(() -> {
                Status tvStatus = healthService.checkTVService(user);
                emailService.send(user, tvStatus, "TV");
            });
            scope.fork(() -> contractService.checkContractValidity(user));
            scope.fork(() -> contractService.checkUserPaymentsOnTime(user));

            scope.join();
            
            logger.info(() -> "Request complete for ticket " + ticketId);

        } catch (ExecutionException ex) {
            logger.log(Level.SEVERE, "Service check failed for ticket " + ticketId, ex.getCause());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Service check interrupted for ticket " + ticketId, ex);
        }
    }
}
