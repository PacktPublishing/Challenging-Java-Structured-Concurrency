package challenge.concurrency;

import java.lang.Thread.Builder.OfPlatform;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {  

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    // custom ThreadGroup acting as the Head Referee for a specific lifting group
    static class LiftingFlightGroup extends ThreadGroup {

        public LiftingFlightGroup(String flightName) {
            super(flightName);
        }

        @Override
        public void uncaughtException(Thread lifter, Throwable e) {
            logger.log(Level.SEVERE, e, () -> String.format(
                    "Referee alert: Incident in '%s' involving %s: %s",
                    getName(), lifter.getName(), e.getMessage()
            ));

            // halt the remaining lifters in this flight
            logger.warning(() -> "Halting all active lifts in " + getName() + "...");
            this.interrupt();
        }
    }

    public static void main(String[] args) throws InterruptedException {

        // create the thread group for the Heavyweight Flight
        ThreadGroup heavyweightFlight = new LiftingFlightGroup("Heavyweight-Flight-A");

        // configure a platform thread builder bound to this flight's ThreadGroup
        OfPlatform flightBuilder = Thread.ofPlatform()
                .group(heavyweightFlight)
                .name("Powerlifter-", 1); // Names threads Powerlifter-1, Powerlifter-2, etc.

        // Powerlifter 1 performs several deadlift without problems
        Thread pl1 = flightBuilder.start(() -> {

            String name = Thread.currentThread().getName();
            try {
                for (int attempt = 1; attempt <= 3; attempt++) {
                    int currentAttempt = attempt;
                    logger.info(() -> name + " attempting deadlift #" + currentAttempt + "...");
                    Thread.sleep(Duration.ofSeconds(1));
                }
                
                logger.info(() -> name + " completed all lifts!");
            } catch (InterruptedException e) {
                logger.warning(() -> name + " stopped lift due to flight halt!");
            }
        });

        // Powerlifter 2 encounters a sudden bar/equipment failure (uncaught exception)
        Thread pl2 = flightBuilder.start(() -> {
            
            String name = Thread.currentThread().getName();
            try {
                logger.info(() -> name + " attempting deadlift #1...");
                Thread.sleep(Duration.ofMillis(1500));
                throw new IllegalStateException("Barbell collar slipped!");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        // check how many lifters are currently active in this flight
        logger.info(() -> "Active lifters in " + heavyweightFlight.getName() + ": "
                + heavyweightFlight.activeCount());

        pl1.join();
        pl2.join();
        logger.info("Heavyweight Flight A closed!");
    }
}
