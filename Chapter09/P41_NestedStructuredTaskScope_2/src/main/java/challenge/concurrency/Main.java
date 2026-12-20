package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void fastTask() {
        logger.info("Sleep 5 seconds (fast task) ...");
        try {
            Thread.sleep(Duration.ofSeconds(5));
            logger.info("Done sleeping 5 seconds (fast task) ...");
        } catch (InterruptedException ex) {
            logger.info("Fast task was interrupted ...");
            Thread.currentThread().interrupt();
        }
    }

    public static void slowTask() {
        logger.info("Sleep 10 seconds (slow task) ...");
        try {
            Thread.sleep(Duration.ofSeconds(10));
            logger.info("Done sleeping 10 seconds (slow task) ...");
        } catch (InterruptedException ex) {
            logger.info("Slow task was interrupted ...");
            Thread.currentThread().interrupt();
        }
    }

    public static void main(String[] args) throws InterruptedException, ExecutionException {

        try (var fastScope = StructuredTaskScope.open()) {

            Subtask<?> fastSubtask = fastScope.fork(() -> fastTask());

            // Hierarchical nesting, slowScope is opened inside a forked subtask (different owner)
            // and additionalSubtask fails inside slowScope after 3 seconds
            Subtask<?> slowScopeSubtask = fastScope.fork(() -> {
                try (var slowScope = StructuredTaskScope.open()) {

                    Subtask<?> slowSubtask = slowScope.fork(() -> slowTask());

                    Subtask<?> additionalSubtask = slowScope.fork(() -> {
                        Thread.sleep(Duration.ofSeconds(3)); // faster than the fast task
                        throw new RuntimeException("Additional task failed ...");
                    });

                    slowScope.join();

                    logger.info(() -> "Slow subtask state: " + slowSubtask.state());
                    logger.info(() -> "Additional subtask state: " + additionalSubtask.state());
                }
                return null;
            });

            fastScope.join();

            logger.info(() -> "Fast subtask state: " + fastSubtask.state());
            logger.info(() -> "Slow scope subtask state: " + slowScopeSubtask.state());
        }
    }
}
