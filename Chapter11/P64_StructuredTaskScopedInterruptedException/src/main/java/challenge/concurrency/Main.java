package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.logging.Logger;
import java.util.stream.Stream;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        Thread t = Thread.ofPlatform().start(() -> {
                        
            try (var scope = StructuredTaskScope.open(Joiner.<Integer>allSuccessfulOrThrow())) {

                List<Subtask<Integer>> subtasks = Stream.iterate(1, n -> n + 1)
                        .limit(20)
                        .map(n -> scope.fork(() -> processX(n)))
                        .toList();

                // throws InterruptedException when 't' is interrupted, cancels all 20 
                // forked virtual threads, and waits for them to terminate
                scope.join();

                List<Integer> results = subtasks.stream()
                        .map(Subtask::get)
                        .toList();
                
                logger.info(() -> "Results: " + results);

            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                logger.severe(() -> "Scope owner thread was interrupted -> isInterrupted: "
                        + Thread.currentThread().isInterrupted());
            } catch (ExecutionException ex) {
                logger.severe(() -> "A subtask failed: " + ex.getCause());
            }
        });

        Thread.sleep(Duration.ofSeconds(1));
        logger.info(() -> "(Before interrupt()) Thread 't' isInterrupted: " + t.isInterrupted());
        t.interrupt();
        t.join();
    }

    public static int processX(int x) {
        
        try {
            Thread.sleep(Duration.ofSeconds(1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warning(() -> "Worker cancelled for x=" + x + " on " + Thread.currentThread());
            throw new IllegalStateException("Cancelled", e);
        }

        logger.info(() -> "Completed x=" + x + " on " + Thread.currentThread());
        
        return x * 2;
    }
}
