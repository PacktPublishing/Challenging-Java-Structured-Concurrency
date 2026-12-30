package challenge.concurrency.service;

import challenge.concurrency.service.BestEffortReportJoiner.CheckOutcome;
import challenge.concurrency.service.BestEffortReportJoiner.DiagnosticReport;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;

@Component
public class SingleflightCoalescer {

    private static final Logger logger = Logger.getLogger(SingleflightCoalescer.class.getName());

    private static final class InFlightExecution {
        final String primaryTicketId;
        final CompletableFuture<DiagnosticReport> future = new CompletableFuture<>();
        final CopyOnWriteArrayList<CheckOutcome> completedEvents = new CopyOnWriteArrayList<>();
        final CopyOnWriteArrayList<Consumer<CheckOutcome>> listeners = new CopyOnWriteArrayList<>();

        InFlightExecution(String primaryTicketId, Consumer<CheckOutcome> initialListener) {
            this.primaryTicketId = primaryTicketId;
            this.listeners.add(initialListener);
        }

        void publishEvent(CheckOutcome outcome) {
            
            completedEvents.add(outcome);
            listeners.forEach(listener -> listener.accept(outcome));
        }

        void attachFollower(Consumer<CheckOutcome> followerListener) {
            
            completedEvents.forEach(followerListener);
            listeners.add(followerListener);
        }
    }

    private final ConcurrentHashMap<String, InFlightExecution> inFlight = new ConcurrentHashMap<>();

    public DiagnosticReport execute(String key, String followerTicketId, Consumer<CheckOutcome> progressListener,
            Function<Consumer<CheckOutcome>, DiagnosticReport> work) {

        InFlightExecution created = new InFlightExecution(followerTicketId, progressListener);
        InFlightExecution existing = inFlight.putIfAbsent(key, created);

        if (existing != null) {
            logger.info(() -> String.format(
                    "[SINGLEFLIGHT] Coalescing ticket=%s into active run primaryTicket=%s for key=%s",
                    followerTicketId, existing.primaryTicketId, key));

            existing.attachFollower(progressListener);
            DiagnosticReport shared = existing.future.join();
            
            return new DiagnosticReport(shared.customerName(), followerTicketId,
                    shared.outcomes(), shared.timedOut(), true);
        }

        try {
            DiagnosticReport report = work.apply(created::publishEvent);
            created.future.complete(report);
            
            return report;
        } catch (Throwable t) {
            created.future.completeExceptionally(t);
            throw t;
        } finally {
            inFlight.remove(key, created);
        }
    }
}
