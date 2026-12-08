package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.ThreadFactory;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    // unchecked exception for simulating an injury
    static class InjuryException extends RuntimeException {

        public InjuryException(String message) {
            super(message);
        }
    }

    public static void main(String[] args) throws InterruptedException {

        // UncaughtExceptionHandler property
        Thread.UncaughtExceptionHandler medicalHandler = (Thread t, Throwable e)
                -> logger.log(Level.SEVERE, () -> String.format(
                "Medical team dispatched for %s: %s", t.getName(), e.getMessage()));

        // name property (auto-incrementing from 1)
        ThreadFactory lifterFactory = Thread.ofVirtual()
                .name("Powerlifter-", 1)
                .uncaughtExceptionHandler(medicalHandler)
                .factory();

        // Task 1 -> audit all properties on Powerlifter-1
        Thread pl1 = lifterFactory.newThread(() -> {
            Thread current = Thread.currentThread();

            // audit name
            logger.info(() -> "1. Name: " + current.getName());

            // audit daemon status (always true; setDaemon(false) throws IllegalArgumentException)
            logger.info(() -> "2. Is daemon? " + current.isDaemon());
            try {
                current.setDaemon(false);
            } catch (IllegalArgumentException ex) {
                logger.warning(() -> "   Attempted setDaemon(false) -> Caught: " + ex);
            }

            // audit priority (always 5 / NORM_PRIORITY; setPriority() is ignored)
            current.setPriority(Thread.MAX_PRIORITY);
            logger.info(() -> "3. Priority after setPriority(10): " + current.getPriority()
                    + " (fixed at NORM_PRIORITY)");

            // audit ThreadGroup (always "VirtualThreads", maxPriority=10, activeCount()=0)
            ThreadGroup group = current.getThreadGroup();
            logger.info(() -> String.format("4. ThreadGroup: name='%s', maxPriority=%d, activeCount=%d",
                    group.getName(), group.getMaxPriority(), group.activeCount()));

            try {
                Thread.sleep(Duration.ofSeconds(1));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            
            logger.info(() -> current.getName() + " completed deadlift cleanly!");
        });

        // Task 2 -> trigger the UncaughtExceptionHandler on Powerlifter-2
        Thread pl2 = lifterFactory.newThread(() -> {
            
            String name = Thread.currentThread().getName();
            logger.info(() -> name + " starting heavy attempt...");
            
            try {
                Thread.sleep(Duration.ofMillis(500));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            
            throw new InjuryException("Lower back strain during lockout!");
        });
      
        pl1.start();
        pl2.start();

        pl1.join();
        pl2.join();

        logger.info("Audit complete. Main thread exiting.");
    }
}
