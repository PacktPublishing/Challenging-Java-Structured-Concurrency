package challenge.concurrency.controller;

import challenge.concurrency.service.BestEffortReportJoiner.CheckOutcome;
import challenge.concurrency.service.BestEffortReportJoiner.DiagnosticReport;
import challenge.concurrency.service.CheckingService;
import challenge.concurrency.service.CheckingService.BatchReport;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/healthcheck")
public class CheckingController {

    public record BatchRequest(List<String> customers) {}

    private final CheckingService checkingService;

    public CheckingController(CheckingService checkingService) {
        this.checkingService = checkingService;
    }

    @GetMapping("/{name}")
    public ResponseEntity<String> checkUserServices(@PathVariable String name) {
        
        String cleanName = validateName(name);
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        checkingService.checkUserServicesAsync(cleanName);

        return ResponseEntity.accepted().body(
                "Dear " + cleanName + " (" + ctx.tier() + "), your request was registered with ticket #"
                + ctx.ticketId() + ". You'll receive a consolidated report shortly via email."
        );
    }

    @GetMapping(value = "/{name}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamUserServices(@PathVariable String name) {
        
        String cleanName = validateName(name);
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        SseEmitter emitter = new SseEmitter(ctx.tier().slaMillis() + 2000L);

        Thread.ofVirtual().name("sse-stream-", 0).start(() ->
            ScopedValue.where(REQUEST_CONTEXT, ctx).run(() -> {
                try {
                    sendEvent(emitter, "STARTED", Map.of(
                            "ticketId", ctx.ticketId(),
                            "tier", ctx.tier(),
                            "slaMillis", ctx.tier().slaMillis()
                    ));

                    DiagnosticReport report = checkingService.checkUserServicesStreaming(
                            cleanName, outcome -> sendCheckEvent(emitter, outcome));

                    sendEvent(emitter, report.timedOut() ? "TIMEOUT" : "COMPLETED", report);
                    emitter.complete();
                } catch (IOException | UncheckedIOException ex) {
                    emitter.completeWithError(ex);
                } catch (RuntimeException ex) {
                    emitter.completeWithError(ex);
                }
            })
        );

        return emitter;
    }

    @PostMapping("/batch")
    public ResponseEntity<BatchReport> checkBatch(@RequestBody BatchRequest request) {
        
        if (request == null || request.customers() == null || request.customers().isEmpty()) {
            throw new IllegalArgumentException("Customer list must not be empty");
        }
        
        if (request.customers().size() > 50) {
            throw new IllegalArgumentException("Maximum 50 customers allowed per batch");
        }

        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        BatchReport report = checkingService.checkBatchUsers(request.customers(), ctx.tier());
        
        return ResponseEntity.ok(report);
    }

    private String validateName(String name) {
        
        String cleanName = name.trim();
        if (cleanName.isEmpty()) {
            throw new IllegalArgumentException("Name must not be blank");
        }
        
        return cleanName;
    }

    private void sendCheckEvent(SseEmitter emitter, CheckOutcome outcome) {
        try {
            sendEvent(emitter, "CHECK_RESULT", outcome);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object payload) throws IOException {
        emitter.send(SseEmitter.event()
                .name(eventName)
                .data(payload, MediaType.APPLICATION_JSON));
    }
}
