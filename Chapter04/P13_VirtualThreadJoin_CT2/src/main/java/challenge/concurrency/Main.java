package challenge.concurrency;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Duration ROUND_TIME_LIMIT = Duration.ofSeconds(10);

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        // daemon virtual thread for the competition clock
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

        logger.info("::: Championship started :::");
        Thread.startVirtualThread(clockTask);

        // Round 1: Deadlift
        logger.info("::: Round 1: Deadlift (10s limit per powerlifter) :::");
        Instant round1Deadline = Instant.now().plus(ROUND_TIME_LIMIT);

        Thread lifter1Round1 = Thread.ofPlatform().name("Powerlifter-1")
                .start(createLiftTask("Deadlift"));
        Thread lifter2Round1 = Thread.ofPlatform().name("Powerlifter-2")
                .start(createLiftTask("Deadlift"));

        // enforce the exact 10s wall-clock deadline for both powerlifters
        enforceRoundDeadline(lifter1Round1, round1Deadline);
        enforceRoundDeadline(lifter2Round1, round1Deadline);

        // Round 2: Bench Press
        // start only after Round 1 is done
        logger.info("--- Round 2: Bench press (10s limit per powerlifter) ---");
        Instant round2Deadline = Instant.now().plus(ROUND_TIME_LIMIT);

        Thread lifter1Round2 = Thread.ofPlatform().name("Powerlifter-1")
                .start(createLiftTask("Bench Press"));
        Thread lifter2Round2 = Thread.ofPlatform().name("Powerlifter-2")
                .start(createLiftTask("Bench Press"));

        enforceRoundDeadline(lifter1Round2, round2Deadline);
        enforceRoundDeadline(lifter2Round2, round2Deadline);

        logger.info("::: Championship finished :::");
    }

    private static Runnable createLiftTask(String liftType) {
        return () -> {
            String lifterName = Thread.currentThread().getName();
            long prepAndLiftMs = ThreadLocalRandom.current().nextLong(3_000L, 14_000L);

            logger.log(Level.INFO, "{0} is performing {1}...", new Object[]{lifterName, liftType});

            try {
                Thread.sleep(Duration.ofMillis(prepAndLiftMs));
                logger.log(Level.INFO, "{0} completed {1} in {2} ms!",
                        new Object[]{lifterName, liftType, prepAndLiftMs});
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                logger.log(Level.WARNING, "{0} ran out of time and was disqualified from {1}!",
                        new Object[]{lifterName, liftType});
            }
        };
    }

    private static void enforceRoundDeadline(Thread lifterThread, Instant deadline) throws InterruptedException {
        Duration remaining = Duration.between(Instant.now(), deadline);

        boolean finishedInTime = !remaining.isNegative() && lifterThread.join(remaining);

        if (!finishedInTime && lifterThread.isAlive()) {
            lifterThread.interrupt(); // signal the slow lifter to stop
            lifterThread.join();      // wait for the powerlifter to log disqualification
        }
    }
}
