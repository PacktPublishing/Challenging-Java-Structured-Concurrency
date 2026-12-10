package challenge.concurrency;

import java.time.Duration;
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

    static boolean dropOff() {
        return true;
    }

    public static void main(String[] args) throws InterruptedException {

        Runnable fiveSleepTask = () -> {
            logger.info(() -> Thread.currentThread().toString() + " | preparing to sleep 5 seconds");
            logger.info(() -> Thread.currentThread().toString() + " | sleeping (blocking)");
            try {
                Thread.sleep(Duration.ofSeconds(5));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            logger.info(() -> Thread.currentThread().toString() + " | sleep done");
        };

        Runnable oneSleepTask = () -> {
            logger.info(() -> Thread.currentThread().toString() + " | preparing to sleep 1 second");
            logger.info(() -> Thread.currentThread().toString() + " | sleeping (blocking)");
            while (dropOff()) {
                Thread.onSpinWait(); // CPU-bound busy wait; never unmounts
            }
            logger.info(() -> Thread.currentThread().toString() + " | sleep done");
        };
        
        logger.info(() -> "This application will hang forever (you must stop it manually)...");

        Thread vtThread1 = Thread.ofVirtual()
                .name("sleepFive").start(fiveSleepTask);
        Thread vtThread2 = Thread.ofVirtual()
                .name("sleepOne").start(oneSleepTask);

        vtThread1.join();
        vtThread2.join();
    }
}
