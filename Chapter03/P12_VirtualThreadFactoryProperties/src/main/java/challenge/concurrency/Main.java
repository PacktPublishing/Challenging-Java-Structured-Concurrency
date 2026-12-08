package challenge.concurrency;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final Thread.UncaughtExceptionHandler adminThreadExceptionHandler
            = (Thread t, Throwable e) -> {
                logger.severe(() -> "Thread exception: " + t.getName());
            };

    // custom virtual thread factory that creates unstarted virtual threads
    private static class AdminThreadFactory implements ThreadFactory {

        private static final String NAME_PREFIX = "adminVirtualThread-";
        private final AtomicLong threadNumber = new AtomicLong(0);
        private final Thread.Builder.OfVirtual builder = Thread.ofVirtual();

        @Override
        public Thread newThread(Runnable vt) {
            return builder
                    .name(NAME_PREFIX + threadNumber.getAndIncrement())
                    .unstarted(vt);
        }
    }

    public static void main(String[] args) throws InterruptedException {

        Runnable voidTask = () -> logger.info(
                () -> "I'm the thread: " + Thread.currentThread().toString());

        // a thread factory to create unstarted threads from OfVirtual builder
        ThreadFactory adminThreadFactory0 = Thread.ofVirtual()
                .name("adminVirtualThread-", 0)
                .uncaughtExceptionHandler(adminThreadExceptionHandler)
                .factory();

        // Thread.Builder builder = Thread.ofVirtual();
        // ThreadFactory adminThreadFactory0 = builder.factory();        
        AdminThreadFactory adminThreadFactory1 = new AdminThreadFactory();

        Thread virtualThread0 = adminThreadFactory0.newThread(voidTask);
        Thread virtualThread1 = adminThreadFactory1.newThread(voidTask);

        virtualThread0.start();
        virtualThread1.start();

        virtualThread0.join();
        virtualThread1.join();
    }
}
