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

    private static class AdminVirtualThreadFactory implements ThreadFactory {

        private final ThreadFactory delegate = Thread.ofVirtual()
                .name("admin-vt-", 0)
                .factory();

        @Override
        public Thread newThread(Runnable task) {
            Runnable wrappedTask = () -> {
                long start = System.nanoTime();
                try {
                    task.run(); // execute the actual task
                } finally {
                    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                    logger.info(() -> Thread.currentThread().getName()
                            + " completed in " + elapsedMs + " ms");
                }
            };

            return delegate.newThread(wrappedTask);
        }
    }

    private static class AdminPlatformThreadFactory implements ThreadFactory {

        private final ThreadFactory delegate = Thread.ofPlatform()
                .name("admin-pt-", 0)
                .factory();

        @Override
        public Thread newThread(Runnable task) {
            Runnable wrappedTask = () -> {
                long start = System.nanoTime();
                try {
                    task.run(); // execute the actual task
                } finally {
                    long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                    logger.info(() -> Thread.currentThread().getName()
                            + " completed in " + elapsedMs + " ms");
                }
            };

            return delegate.newThread(wrappedTask);
        }
    }

    public static void main(String[] args) throws InterruptedException {

        // 1. Virtual threads created via custom AdminVirtualThreadFactory
        ThreadFactory adminVtFactory = new AdminVirtualThreadFactory();

        Thread virtualThread1 = adminVtFactory.newThread(() 
                -> simulateTask("Sync user sessions", 120));
        Thread virtualThread2 = adminVtFactory.newThread(() 
                -> simulateTask("Purge expired cache entries", 80));

        virtualThread1.start();
        virtualThread2.start();

        virtualThread1.join();
        virtualThread2.join();

        // 2. Platform threads created via custom AdminPlatformThreadFactory
        ThreadFactory adminPtFactory = new AdminPlatformThreadFactory();

        Thread platformThread1 = adminPtFactory.newThread(() 
                -> simulateTask("Rotate audit log files", 100));
        Thread platformThread2 = adminPtFactory.newThread(() 
                -> simulateTask("Verify system health metrics", 60));

        platformThread1.start();
        platformThread2.start();

        platformThread1.join();
        platformThread2.join();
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
