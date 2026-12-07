package challenge.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public class Main {

    private static final int NUMBER_OF_PROCESSORS
            = Runtime.getRuntime().availableProcessors();

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        // ensure values are at least 1, and maxPoolSize >= parallelism
        int parallelism = Math.max(1, NUMBER_OF_PROCESSORS / 2);
        int maxPoolSize = parallelism; // or higher, e.g., parallelism * 2

        System.setProperty("jdk.virtualThreadScheduler.parallelism", String.valueOf(parallelism));
        System.setProperty("jdk.virtualThreadScheduler.maxPoolSize", String.valueOf(maxPoolSize));
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        // This is the task (job) executed by the virtual threads
        Runnable voidTask = () -> logger.info(Thread.currentThread().toString());

        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < NUMBER_OF_PROCESSORS; i++) {
            threads.add(Thread.startVirtualThread(voidTask));
        }

        for (Thread thread : threads) {
            // blocks until this thread finishes 
            // (this is needed because virtual threads are daemon threads
            // and the JVM will exit immediately without waiting for them)
            thread.join();
        }
    }
}
