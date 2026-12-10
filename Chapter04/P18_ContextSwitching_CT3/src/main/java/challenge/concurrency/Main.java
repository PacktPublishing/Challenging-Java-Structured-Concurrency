package challenge.concurrency;

import java.time.Duration;
import java.time.Instant;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        System.setProperty("jdk.virtualThreadScheduler.parallelism", "1");
        System.setProperty("jdk.virtualThreadScheduler.maxPoolSize", "1");
        System.setProperty("jdk.virtualThreadScheduler.minRunnable", "1");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    // helper class havomg a static initializer that performs a blocking operation
    static class SlowInitializer {

        static {
            logger.info(() -> Thread.currentThread().toString() + " | entering <clinit> (pinning carrier)");
            try {
                Thread.sleep(Duration.ofSeconds(5)); // pins carrier thread
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            logger.info(() -> Thread.currentThread().toString() + " | exiting <clinit>");
        }

        static void load() {
            // this method trigger static initialization only once
        }
    }

    public static void main(String[] args) throws InterruptedException {

        Instant start = Instant.now();

        Runnable fiveSleepTask = () -> {
            logger.info(() -> Thread.currentThread().toString() + " | preparing to sleep 5 seconds");
            logger.info(() -> Thread.currentThread().toString() + " | sleeping (blocking via <clinit>)");

            SlowInitializer.load(); // triggers static block and pins the carrier thread

            logger.info(() -> Thread.currentThread().toString() + " | sleep done");
        };

        Runnable oneSleepTask = () -> {
            logger.info(() -> Thread.currentThread().toString() + " | preparing to sleep 1 second");
            logger.info(() -> Thread.currentThread().toString() + " | sleeping (blocking)");

            try {
                Thread.sleep(Duration.ofSeconds(1)); // unmounts normally once it gets a carrier
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }

            logger.info(() -> Thread.currentThread().toString() + " | sleep done");
        };

        Thread vtThread1 = Thread.ofVirtual()
                .name("sleepFive").start(fiveSleepTask);

        // pause ensures sleepFive mounts first and triggers <clinit>
        Thread.sleep(Duration.ofMillis(50));

        Thread vtThread2 = Thread.ofVirtual()
                .name("sleepOne").start(oneSleepTask);

        vtThread1.join();
        vtThread2.join();

        long elapsedSeconds = Duration.between(start, Instant.now()).toSeconds();
        logger.info(() -> "Total execution time: ~" + elapsedSeconds + " seconds");
    }
}
