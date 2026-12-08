package challenge.concurrency;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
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

    private static final ThreadGroup adminPtThreadGroup = new ThreadGroup("PlatformThreads");

    // custom platform thread factory that creates unstarted platform threads
    private static final class AdminThreadFactory implements ThreadFactory {

        private static final Thread.UncaughtExceptionHandler EXCEPTION_HANDLER
                = (t, e) -> logger.log(Level.SEVERE, e, () -> "Admin thread exception: " + t.getName());

        private static final ThreadGroup THREAD_GROUP
                = new ThreadGroup("AdminPlatformThreads");

        private static final String NAME_PREFIX = "adminPtThread";
        private final AtomicLong threadNumber = new AtomicLong(0);

        @Override
        public Thread newThread(Runnable task) {
            return Thread.ofPlatform()
                    .name(NAME_PREFIX + "-" + threadNumber.getAndIncrement())
                    .uncaughtExceptionHandler(EXCEPTION_HANDLER)
                    .daemon(true)
                    .priority(Thread.MIN_PRIORITY)
                    .group(THREAD_GROUP)
                    .unstarted(task);
        }
    }

    public static void main(String[] args) throws InterruptedException {        

        Runnable voidTask = () -> logger.info(
                () -> "I'm a thread: " + Thread.currentThread().toString());

        // a thread factory to create unstarted threads from OfPlatform builder
        ThreadFactory adminThreadFactory0 = Thread.ofPlatform()
                .name("adminPlatformThread-", 0)
                .uncaughtExceptionHandler(adminThreadExceptionHandler)
                .daemon(true)
                .priority(Thread.MIN_PRIORITY)
                .group(adminPtThreadGroup)
                .factory();

        // Thread.Builder builder = Thread.ofPlatform();
        // ThreadFactory adminThreadFactory0 = builder.factory(); 
        AdminThreadFactory adminThreadFactory1 = new AdminThreadFactory();

        Thread platformThread0 = adminThreadFactory0.newThread(voidTask);
        Thread platformThread1 = adminThreadFactory1.newThread(voidTask);

        platformThread0.start();
        platformThread1.start();

        platformThread0.join();
        platformThread1.join();
    }
}
