package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {

        List<Integer> results = List.of();
        try {
            results = Stream.of(1, 2, -3, 4, 5, 6, 7, 8, 9, 10)
                    .gather(mapConcurrent(4, x -> {
                        logger.info(() -> "Started " + x + " on " + Thread.currentThread());

                        try {
                            // -3 fails fast (500ms), 1 and 2 finish in 1s, and 4 continue to run (10s)
                            Duration delay = switch (x) {
                                case -3 -> Duration.ofMillis(500);
                                case 4 -> Duration.ofSeconds(10);
                                default -> Duration.ofSeconds(1);
                            };
                            Thread.sleep(delay);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            logger.warning(() -> "Cancelled " + x + " on " + Thread.currentThread());
                            
                            throw new IllegalStateException("Cancelled task " + x, ex);
                        }

                        if (x < 0) {
                            throw new IllegalArgumentException("Negative numbers are not allowed: " + x);
                        }

                        logger.info(() -> "Completed " + x + " on " + Thread.currentThread());
                        
                        return x * 2;
                    }))
                    .toList();

        } catch (IllegalArgumentException e) {
            logger.severe(() -> "Caught downstream: " + e);
        }

        logger.log(Level.INFO, "Results: {0}", results); // [], in case of exception
    }
}
