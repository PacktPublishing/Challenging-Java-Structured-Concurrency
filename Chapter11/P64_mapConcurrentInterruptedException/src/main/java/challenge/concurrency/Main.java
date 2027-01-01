package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        Thread t = Thread.ofPlatform().start(() -> {
            List<Integer> results = Stream.iterate(1, n -> n + 1)
                    .limit(20)
                    .gather(mapConcurrent(3, Main::processX))
                    .toList();

            // check inside 't' BEFORE 't' terminates (isInterrupted() returns false once dead!)
            logger.info(() -> "Inside 't' after mapConcurrent() -> isInterrupted: "
                    + Thread.currentThread().isInterrupted());
            logger.info(() -> "Results: " + results);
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
