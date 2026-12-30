package challenge.concurrency.service;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;

public final class BestEffortReportJoiner
        implements Joiner<BestEffortReportJoiner.CheckOutcome, BestEffortReportJoiner.DiagnosticReport, RuntimeException> {

    public record CheckOutcome(String checkName, boolean success, String details) {
        
        public static CheckOutcome ok(String checkName, String details) {
            
            return new CheckOutcome(checkName, true, details);
        }

        public static CheckOutcome failure(String checkName, Throwable error) {
            
            String message = (error != null && error.getMessage() != null)
                    ? error.getMessage() : "Check failed";
            
            return new CheckOutcome(checkName, false, message);
        }
    }

    public record DiagnosticReport(String customerName, String ticketId, List<CheckOutcome> outcomes,
            boolean timedOut, boolean coalesced) {

        public long passedCount() {
            return outcomes.stream().filter(CheckOutcome::success).count();
        }

        public long failedCount() {
            return outcomes.stream().filter(o -> !o.success()).count();
        }
    }

    private final String customerName;
    private final String ticketId;
    private final ConcurrentLinkedQueue<Subtask<CheckOutcome>> subtasks = new ConcurrentLinkedQueue<>();

    public BestEffortReportJoiner(String customerName, String ticketId) {
        this.customerName = customerName;
        this.ticketId = ticketId;
    }

    @Override
    public boolean onFork(Subtask<CheckOutcome> subtask) {
        subtasks.add(subtask);
        return false;
    }

    @Override
    public boolean onComplete(Subtask<CheckOutcome> subtask) {
        return false;
    }

    @Override
    public DiagnosticReport timeout() {
        return buildReport(true);
    }

    @Override
    public DiagnosticReport result() {
        return buildReport(false);
    }

    private DiagnosticReport buildReport(boolean timedOut) {
        
        List<CheckOutcome> results = subtasks.stream()
                .map(this::extractOutcome)
                .toList();
        
        return new DiagnosticReport(customerName, ticketId, results, timedOut, false);
    }

    private CheckOutcome extractOutcome(Subtask<CheckOutcome> subtask) {
        
        return switch (subtask.state()) {
            case SUCCESS -> subtask.get();
            case FAILED -> CheckOutcome.failure("Unknown Check", subtask.exception());
            case UNAVAILABLE -> new CheckOutcome("Incomplete Check", false, "Cancelled before completion (SLA timeout)");
        };
    }
}
