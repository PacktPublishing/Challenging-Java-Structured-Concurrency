package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        // Force the virtual thread scheduler to use a single carrier platform thread
        System.setProperty("jdk.virtualThreadScheduler.parallelism", "1");
        System.setProperty("jdk.virtualThreadScheduler.maxPoolSize", "1");
        System.setProperty("jdk.virtualThreadScheduler.minRunnable", "1");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static boolean simulateIo(String taskId, String startMsg, String endMsg, Duration duration) {
        long vThreadId = Thread.currentThread().threadId();
        logger.info(() -> taskId + " [#" + vThreadId + "] : " + startMsg + " ----> ");
        try {
            Thread.sleep(duration);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
        logger.info(() -> taskId + " [#" + vThreadId + "] : " + endMsg + " <----");
        return true;
    }

    private static void mainIoBoundTask() {
        logger.info(() -> "1: " + Thread.currentThread());
        if (!simulateIo("1", "Database query", "Result set", Duration.ofSeconds(3))) return;
        if (!simulateIo("1", "Service request", "JSON response", Duration.ofSeconds(2))) return;
        simulateIo("1", "Print report", "200 OK", Duration.ofSeconds(1));
    }

    private static void otherIoBoundTask() {
        logger.info(() -> "2: " + Thread.currentThread());
        simulateIo("2", "Update data", "Data update done", Duration.ofSeconds(4));
    }

    public static void main(String[] args) {
        long startTime = System.nanoTime();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            executor.submit(() -> {
                mainIoBoundTask();
                logger.info(() -> "Task time mainIoBoundTask (s): "
                        + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime));
            });

            executor.submit(() -> {
                otherIoBoundTask();
                logger.info(() -> "Task time otherIoBoundTask (s): "
                        + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime));
            });
        }
    }
}
