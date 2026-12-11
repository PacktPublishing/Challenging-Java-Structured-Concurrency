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

    // Simulating a CPU-intensive task (Spigot algorithm for Pi)
    private static String genPIDigits(int nrDigits) {
        StringBuilder sbpi = new StringBuilder();

        int[] arrDigits = new int[nrDigits + 1];
        int carryOn = 0;

        for (int i = 0; i <= nrDigits; ++i) {
            arrDigits[i] = 2000;
        }

        for (int i = nrDigits; i > 0; i -= 14) {
            int sum = 0;
            for (int j = i; j > 0; --j) {
                sum = sum * j + 10000 * arrDigits[j];
                arrDigits[j] = sum % (j * 2 - 1);
                sum /= j * 2 - 1;
            }

            sbpi.append(String.format("%04d", carryOn + sum / 10000));
            carryOn = sum % 10000;
        }
        return sbpi.toString();
    }

    private static void cpuBoundTask(int taskId) {
        logger.info(() -> taskId + ": " + Thread.currentThread());
        logger.info(() -> taskId + " [#" + Thread.currentThread().threadId() + "] : Generate PI digits ----> ");
        String pi = genPIDigits(200_000); // for 100_000 and virtual threads, early workers finish and get reused
        logger.info(() -> taskId + " [#" + Thread.currentThread().threadId() + "] : PI digits generated (" + pi.length() + " chars) <----");
    }

    public static void main(String[] args) throws InterruptedException {
        Thread[] threads = new Thread[TASKS_NR];
        long globalStart = System.nanoTime();

        for (int i = 0; i < threads.length; i++) {
            int taskId = i + 1;
            // Switch to Thread.ofVirtual().start(...) and compare the results
            threads[i] = Thread.ofPlatform().start(() -> {
                long taskStart = System.nanoTime();
                cpuBoundTask(taskId);
                logger.info(() -> "Task time cpuBoundTask #" + taskId + " (s): "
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
Once again, the non-executor (Thread.ofPlatform()/Thread.ofVirtual()) and 
executor (newThreadPerTaskExecutor()/newVirtualThreadPerTaskExecutor()) versions
produce the same runtime performance (21s total, ~14s per task) and 
1-to-1 carrier thread saturation.
*/