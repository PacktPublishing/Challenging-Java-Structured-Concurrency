package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int TASKS_NR = Runtime.getRuntime().availableProcessors();

    private static boolean simulateIo(int taskId, String startMsg, String endMsg, Duration duration) {
        long threadId = Thread.currentThread().threadId();
        logger.info(() -> taskId + " [#" + threadId + "] : " + startMsg + " ----> ");
        try {
            Thread.sleep(duration);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
        logger.info(() -> taskId + " [#" + threadId + "] : " + endMsg + " <----");
        return true;
    }

    private static void ioBoundTask(int taskId) {
        logger.info(() -> taskId + ": " + Thread.currentThread());
        if (!simulateIo(taskId, "Database query", "Result set", Duration.ofSeconds(3))) return;
        if (!simulateIo(taskId, "Service request", "JSON response", Duration.ofSeconds(2))) return;
        simulateIo(taskId, "Print report", "200 OK", Duration.ofSeconds(1));
    }

    public static void main(String[] args) throws InterruptedException {
        Thread[] threads = new Thread[TASKS_NR];
        long globalStart = System.nanoTime();

        for (int i = 0; i < threads.length; i++) {
            int taskId = i + 1;
            // switch to Thread.ofVirtual().start(...) and compare the results
            threads[i] = Thread.ofPlatform().start(() -> {
                long taskStart = System.nanoTime();
                ioBoundTask(taskId);
                logger.info(() -> "Task time ioBoundTask #" + taskId + " (s): "
                        + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - taskStart));
            });

            Thread.sleep(Duration.ofSeconds(1)); // stagger incoming requests
        }

        for (Thread thread : threads) {
            thread.join();
        }

        logger.info(() -> "Total execution time for " + TASKS_NR + " tasks (s): "
                + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - globalStart));
    }
}

/*
As a conclusion in comparison with using Executors, we can say that:

In terms of runtime performance and thread scheduling, the non-executor (ofPlatform()/ofVirtual()) 
and executor (newThreadPerTaskExecutor()/newVirtualThreadPerTaskExecutor()) 
solutions behave the same. However, the real difference lies in API ergonomics, 
lifecycle safety (AutoCloseable), return values (Future), and exception handling.
So, Executors are the better choice!
*/