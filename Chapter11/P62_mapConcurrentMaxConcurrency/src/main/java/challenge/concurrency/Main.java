package challenge.concurrency;

import java.time.Duration;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    private static final int MAX_CONCURRENCY = 4;

    public static void main(String[] args) {

        logger.info("Max concurrency of 1 (sequential virtual threads, ~30s total):");
        IntStream.rangeClosed(1, 10)
                .boxed()
                .gather(mapConcurrent(1, Main::simulateIoTask))
                .forEach(x -> logger.info(() -> "New x: " + x));

        logger.info("");
        logger.info(() -> "Max concurrency of " + MAX_CONCURRENCY + " (bounded virtual threads, ~9s total):");
        IntStream.rangeClosed(1, 10)
                .boxed()
                .gather(mapConcurrent(MAX_CONCURRENCY, Main::simulateIoTask))
                .forEach(x -> logger.info(() -> "New x: " + x));
    }

    private static int simulateIoTask(int x) {
        
        try {
            Thread.sleep(Duration.ofSeconds(3));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Task interrupted", ex);
        }

        logger.info(() -> Thread.currentThread().toString());
        
        return x * 2;
    }
}
