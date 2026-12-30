package challenge.concurrency.controller;

import challenge.concurrency.service.CheckingService;
import static challenge.concurrency.ticket.Ticket.TICKET_ID;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/healthcheck")
public class CheckingController {

    private final CheckingService checkingService;

    public CheckingController(CheckingService checkingService) {
        this.checkingService = checkingService;
    }

    @GetMapping("/{name}")
    public ResponseEntity<String> checkUserServices(@PathVariable String name) {
        
        String cleanName = name.trim();
        
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Name must not be blank");
        }

        String ticketId = Objects.requireNonNullElse(TICKET_ID.get(), "UNKNOWN");
        checkingService.checkUserServicesAsync(cleanName);

        return ResponseEntity.accepted().body(
                "Dear " + cleanName + ", your request was registered with ticket #"
                + ticketId + ". You'll receive more details shortly via email."
        );
    }
}
