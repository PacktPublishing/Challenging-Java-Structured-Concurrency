package challenge.concurrency;

import java.util.concurrent.ThreadFactory;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static class AdminThreadFactory implements ThreadFactory {

        private final ThreadFactory delegate;

        public AdminThreadFactory(boolean virtual) {
            Thread.Builder builder = virtual
                    ? Thread.ofVirtual().name("virtualThread-", 0)
                    : Thread.ofPlatform().name("platformThread-", 0);

            this.delegate = builder.factory();
        }

        @Override
        public Thread newThread(Runnable task) {
            return delegate.newThread(task);
        }
    }

    public static void main(String[] args) throws InterruptedException {

        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        Runnable voidTask = () -> logger.info(Thread.currentThread().toString());

        // virtual threads ("virtualThread-0", "virtualThread-1")
        ThreadFactory virtualFactory = new AdminThreadFactory(true);
        Thread vt0 = virtualFactory.newThread(voidTask);
        Thread vt1 = virtualFactory.newThread(voidTask);
        vt0.start();
        vt1.start();
        vt0.join();
        vt1.join();

        // platform threads ("platformThread-0", "platformThread-1")
        ThreadFactory platformFactory = new AdminThreadFactory(false);
        Thread pt0 = platformFactory.newThread(voidTask);
        Thread pt1 = platformFactory.newThread(voidTask);
        pt0.start();
        pt1.start();
        pt0.join();
        pt1.join();
    }
}
