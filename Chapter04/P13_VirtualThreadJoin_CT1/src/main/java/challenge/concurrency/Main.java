package challenge.concurrency;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final long MAX_REST_MS = 15_000L;
    private static final long MAX_POSSIBLE_SLEEP_MS = 20_000L;

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        // This is the task (job) executed by the daemon thread (clock thread)
        Runnable clockTask = () -> {
            while (!Thread.currentThread().isInterrupted()) {
                logger.info(() -> LocalTime.now().format(TIME_FORMATTER));
                try {
                    Thread.sleep(Duration.ofSeconds(1));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
        };

        // This is the task (job) executed by the non-daemon threads (powerlifter's threads)
        Runnable deadliftTask = () -> {
            String lifterName = Thread.currentThread().getName();
            long restBreakMs = 0;

            while (restBreakMs <= MAX_REST_MS) {
                logger.info(() -> "Deadlift of " + lifterName);
                restBreakMs = ThreadLocalRandom.current().nextLong(MAX_POSSIBLE_SLEEP_MS);

                try {
                    Thread.sleep(Duration.ofMillis(restBreakMs));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }

            logger.log(Level.INFO, "{0} exceeded rest limit ({1} ms) and is out!", new Object[]{lifterName, restBreakMs});
        };

        logger.info("Start deadlift contest ...");

        // Start the virtual (daemon) clock thread
        Thread.startVirtualThread(clockTask);

        // create and start the platform (non-daemon) powerlifter threads sequentially
        Thread.ofPlatform().name("Powerlifter-1").start(deadliftTask).join(); // calling join() respects the scenario
        Thread.ofPlatform().name("Powerlifter-2").start(deadliftTask).join();                
    }
}
