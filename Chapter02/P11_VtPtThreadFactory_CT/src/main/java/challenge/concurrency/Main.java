package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.ThreadFactory;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static class ConfigurableThreadFactory implements ThreadFactory {

        private final ThreadFactory delegate;

        public ConfigurableThreadFactory(boolean virtual) {
            Thread.Builder builder = virtual
                    ? Thread.ofVirtual().name("custom-vt-", 0)
                    : Thread.ofPlatform().name("custom-pt-", 0);

            this.delegate = builder.factory();
        }

        @Override
        public Thread newThread(Runnable task) {
            Runnable wrappedTask = () -> {
                long start = System.nanoTime();
                try {
                    task.run();
                } finally {
                    long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
                    logger.info(() -> Thread.currentThread().getName()
                            + " completed in " + elapsedMs + " ms");
                }
            };

            return delegate.newThread(wrappedTask);
        }
    }

    public static void main(String[] args) throws InterruptedException {
        
        // virtual threads
        ThreadFactory vtFactory = new ConfigurableThreadFactory(true);

        Thread vt1 = vtFactory.newThread(() -> simulateTask("Fetch remote config", 120));
        Thread vt2 = vtFactory.newThread(() -> simulateTask("Refresh auth token", 90));

        vt1.start();
        vt2.start();
        vt1.join();
        vt2.join();

        // platform threads
        ThreadFactory ptFactory = new ConfigurableThreadFactory(false);

        Thread pt1 = ptFactory.newThread(() -> simulateTask("Compress daily archive", 110));
        Thread pt2 = ptFactory.newThread(() -> simulateTask("Flush disk buffers", 70));

        pt1.start();
        pt2.start();
        pt1.join();
        pt2.join();
    }

    private static void simulateTask(String taskName, long durationMs) {
        try {
            logger.info(() -> "[" + Thread.currentThread() + "] Starting: " + taskName);
            Thread.sleep(Duration.ofMillis(durationMs));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
