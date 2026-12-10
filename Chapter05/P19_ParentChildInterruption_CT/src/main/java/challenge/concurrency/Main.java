package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        AtomicReference<String> result = new AtomicReference<>("No result");

        Thread childThread = Thread.ofVirtual().name("child-vt").start(() -> {
            try {
                logger.info("Child thread is working...");
                Thread.sleep(Duration.ofSeconds(3)); // Simulate child thread working
                result.set("Complete result");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // Restore interrupted status
                logger.severe("Child thread was interrupted. Preparing partial result and cleaning up...");
                result.set("Partial result (50% completed)");
            }
            logger.info("Child thread finished work.");
        });

        Thread.sleep(Duration.ofMillis(1500)); // Let the child thread start its work
        childThread.interrupt();               // Interrupt the child thread

        // Wait for the child thread to finish its post-interruption actions
        childThread.join();

        logger.info(() -> "Parent thread received: " + result.get() + ". Going forward.");
    }
}
