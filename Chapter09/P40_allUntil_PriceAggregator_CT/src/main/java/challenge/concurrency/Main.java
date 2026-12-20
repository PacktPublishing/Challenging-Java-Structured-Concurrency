package challenge.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import java.util.function.Supplier;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public record Quote(String provider, double price) {}

    public record QuoteReport(List<Quote> quotes, int failedCount, int timedOutCount) {}

    public static void main(String[] args) throws InterruptedException {
        List<Supplier<Quote>> providers = List.of(
                // fast provider (succeeds)
                () -> {
                    sleepy(Duration.ofMillis(300));
                    return new Quote("Provider-A", 199.99);
                },
                // failing provider (throws exception, does NOT cancel siblings)
                () -> {
                    sleepy(Duration.ofMillis(500));
                    throw new RuntimeException("HTTP 503 Service Unavailable");
                },
                // another fast provider (succeeds despite Provider-B failing)
                () -> {
                    sleepy(Duration.ofMillis(800));
                    return new Quote("Provider-C", 189.50);
                },
                // slow provider (exceeds the 2-second timeout -> UNAVAILABLE)
                () -> {
                    sleepy(Duration.ofSeconds(5));
                    return new Quote("Provider-D", 175.00);
                }
        );

        QuoteReport report = fetchQuotes("LAPTOP-X1", providers);

        logger.info(() -> "Valid quotes: " + report.quotes());
        logger.info(() -> "Failed count: " + report.failedCount());
        logger.info(() -> "Timed-out count: " + report.timedOutCount());
    }

    public static QuoteReport fetchQuotes(String productId, List<Supplier<Quote>> providers)
            throws InterruptedException {

        try (var scope = StructuredTaskScope.open(
                Joiner.<Quote>allUntil(_ -> false),
                cf -> cf.withTimeout(Duration.ofSeconds(2)))) {

            for (var provider : providers) {
                scope.fork(provider::get);
            }

            // Reached after all subtasks finish or the 2-second timeout expires
            List<Subtask<Quote>> subtasks = scope.join();

            List<Quote> quotes = new ArrayList<>();
            int failed = 0;
            int timedOut = 0;

            for (Subtask<Quote> subtask : subtasks) {
                switch (subtask.state()) {
                    case SUCCESS ->
                        quotes.add(subtask.get());
                    case FAILED -> {
                        failed++;
                        logger.warning(() -> "Provider failed for " + productId + ": "
                                + subtask.exception().getMessage());
                    }
                    case UNAVAILABLE -> {
                        timedOut++;
                        logger.warning(() -> "Provider timed out for " + productId);
                    }
                }
            }

            return new QuoteReport(List.copyOf(quotes), failed, timedOut);
        }
    }

    private static void sleepy(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted while fetching quote", e);
        }
    }
}
