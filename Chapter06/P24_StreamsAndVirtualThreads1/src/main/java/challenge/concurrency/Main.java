package challenge.concurrency;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;
import static java.util.stream.Collectors.joining;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException, ExecutionException {

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            // Beware that lazy stream + immediate get() combo runs tasks SEQUENTIALLY!
            IntStream.range(0, 5)
                    .mapToObj(t -> executor.submit(() -> Thread.currentThread() + "(" + t + ")"))
                    .forEach(f -> {
                        try {
                            logger.info(f.get());
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        } catch (ExecutionException ex) {
                            logger.log(Level.SEVERE, "Task failed", ex.getCause());
                        }
                    });

            // Collecting Futures first submits all tasks CONCURRENTLY before waiting
            List<Future<String>> strsFutures = IntStream.range(0, 5)
                    .mapToObj(t -> executor.submit(() -> Thread.currentThread() + "(" + t + ")"))
                    .toList();

            List<String> strsValues = strsFutures.stream()
                    .map(f -> {
                        try {
                            return f.get();
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            return "";
                        } catch (ExecutionException ex) {
                            logger.log(Level.SEVERE, "Task failed", ex.getCause());
                            return "";
                        }
                    })
                    .toList();

            logger.info(() -> "Collected values: " + strsValues);

            // Submitting independent tasks and joining their results
            Future<String> f1 = executor.submit(() -> "wifi-A");
            Future<String> f2 = executor.submit(() -> "wifi-B");
            Future<String> f3 = executor.submit(() -> "wifi-C");

            String strs = Stream.of(f1.get(), f2.get(), f3.get())
                    .collect(joining(", ", "[", "]"));

            logger.info(strs);
        }
    }
}
