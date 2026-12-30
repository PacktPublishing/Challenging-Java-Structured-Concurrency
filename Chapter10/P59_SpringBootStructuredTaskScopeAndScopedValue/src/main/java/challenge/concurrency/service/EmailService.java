package challenge.concurrency.service;

import challenge.concurrency.service.HealthService.Status;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger logger = Logger.getLogger(EmailService.class.getName());

    public void send(User user, Status status, String service) {
        
        String ticketId = TICKET_ID.orElse("UNKNOWN");
        logger.info(() -> "TO: " + user.name() + "@gmail.com | SUBJECT: "
                + service + " status (" + ticketId + ") BODY: Status of " + service + " is " + status.statusType());
    }
}
