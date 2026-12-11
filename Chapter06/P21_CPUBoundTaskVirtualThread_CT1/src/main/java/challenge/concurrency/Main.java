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
        long globalStart = System.nanoTime();

        // Switch to Executors.newVirtualThreadPerTaskExecutor() and compare the results
        try (ExecutorService executor = Executors.newThreadPerTaskExecutor(Executors.defaultThreadFactory())) {
            for (int i = 0; i < TASKS_NR; i++) {
                int taskId = i + 1;
                executor.submit(() -> {
                    long taskStart = System.nanoTime();
                    cpuBoundTask(taskId);
                    logger.info(() -> "Task time cpuBoundTask #" + taskId + " (s): "
                            + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - taskStart));
                });

                Thread.sleep(Duration.ofSeconds(1)); // stagger incoming requests
            }
        }

        logger.info(() -> "Total execution time for " + TASKS_NR + " tasks (s): "
                + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - globalStart));
    }
}

/*
Assuming the following output:

// Executors.newThreadPerTaskExecutor(Executors.defaultThreadFactory())
[09:25:43] [INFO   ] 1: Thread[#28,pool-1-thread-1,5,main] 
[09:25:44] [INFO   ] 1 [#28] : Generate PI digits ---->  
[09:25:44] [INFO   ] 2: Thread[#29,pool-1-thread-2,5,main] 
[09:25:44] [INFO   ] 2 [#29] : Generate PI digits ---->  
[09:25:45] [INFO   ] 3: Thread[#36,pool-1-thread-3,5,main] 
[09:25:45] [INFO   ] 3 [#36] : Generate PI digits ---->  
[09:25:46] [INFO   ] 4: Thread[#37,pool-1-thread-4,5,main] 
[09:25:46] [INFO   ] 4 [#37] : Generate PI digits ---->  
[09:25:47] [INFO   ] 5: Thread[#40,pool-1-thread-5,5,main] 
[09:25:47] [INFO   ] 5 [#40] : Generate PI digits ---->  
[09:25:48] [INFO   ] 6: Thread[#41,pool-1-thread-6,5,main] 
[09:25:48] [INFO   ] 6 [#41] : Generate PI digits ---->  
[09:25:49] [INFO   ] 7: Thread[#42,pool-1-thread-7,5,main] 
[09:25:49] [INFO   ] 7 [#42] : Generate PI digits ---->  
[09:25:50] [INFO   ] 8: Thread[#43,pool-1-thread-8,5,main] 
[09:25:50] [INFO   ] 8 [#43] : Generate PI digits ---->  
[09:25:58] [INFO   ] 1 [#28] : PI digits generated (57145 chars) <---- 
[09:25:58] [INFO   ] Task time cpuBoundTask #1 (s): 14 
[09:25:59] [INFO   ] 2 [#29] : PI digits generated (57145 chars) <---- 
[09:25:59] [INFO   ] Task time cpuBoundTask #2 (s): 14 
[09:26:00] [INFO   ] 3 [#36] : PI digits generated (57145 chars) <---- 
[09:26:00] [INFO   ] Task time cpuBoundTask #3 (s): 14 
[09:26:01] [INFO   ] 4 [#37] : PI digits generated (57145 chars) <---- 
[09:26:01] [INFO   ] Task time cpuBoundTask #4 (s): 14 
[09:26:02] [INFO   ] 5 [#40] : PI digits generated (57145 chars) <---- 
[09:26:02] [INFO   ] Task time cpuBoundTask #5 (s): 14 
[09:26:03] [INFO   ] 6 [#41] : PI digits generated (57145 chars) <---- 
[09:26:03] [INFO   ] Task time cpuBoundTask #6 (s): 14 
[09:26:04] [INFO   ] 7 [#42] : PI digits generated (57145 chars) <---- 
[09:26:04] [INFO   ] Task time cpuBoundTask #7 (s): 14 
[09:26:05] [INFO   ] 8 [#43] : PI digits generated (57145 chars) <---- 
[09:26:05] [INFO   ] Task time cpuBoundTask #8 (s): 14 
[09:26:05] [INFO   ] Total execution time for 8 tasks (s): 21 

// Executors.newVirtualThreadPerTaskExecutor()
[09:27:00] [INFO   ] 1: VirtualThread[#29]/runnable@ForkJoinPool-1-worker-1 
[09:27:00] [INFO   ] 1 [#29] : Generate PI digits ---->  
[09:27:01] [INFO   ] 2: VirtualThread[#32]/runnable@ForkJoinPool-1-worker-2 
[09:27:01] [INFO   ] 2 [#32] : Generate PI digits ---->  
[09:27:02] [INFO   ] 3: VirtualThread[#36]/runnable@ForkJoinPool-1-worker-3 
[09:27:02] [INFO   ] 3 [#36] : Generate PI digits ---->  
[09:27:03] [INFO   ] 4: VirtualThread[#38]/runnable@ForkJoinPool-1-worker-4 
[09:27:03] [INFO   ] 4 [#38] : Generate PI digits ---->  
[09:27:04] [INFO   ] 5: VirtualThread[#40]/runnable@ForkJoinPool-1-worker-5 
[09:27:04] [INFO   ] 5 [#40] : Generate PI digits ---->  
[09:27:05] [INFO   ] 6: VirtualThread[#42]/runnable@ForkJoinPool-1-worker-6 
[09:27:05] [INFO   ] 6 [#42] : Generate PI digits ---->  
[09:27:06] [INFO   ] 7: VirtualThread[#44]/runnable@ForkJoinPool-1-worker-7 
[09:27:06] [INFO   ] 7 [#44] : Generate PI digits ---->  
[09:27:07] [INFO   ] 8: VirtualThread[#46]/runnable@ForkJoinPool-1-worker-8 
[09:27:07] [INFO   ] 8 [#46] : Generate PI digits ---->  
[09:27:15] [INFO   ] 1 [#29] : PI digits generated (57145 chars) <---- 
[09:27:15] [INFO   ] Task time cpuBoundTask #1 (s): 14 
[09:27:15] [INFO   ] 2 [#32] : PI digits generated (57145 chars) <---- 
[09:27:15] [INFO   ] Task time cpuBoundTask #2 (s): 14 
[09:27:17] [INFO   ] 3 [#36] : PI digits generated (57145 chars) <---- 
[09:27:17] [INFO   ] Task time cpuBoundTask #3 (s): 14 
[09:27:18] [INFO   ] 4 [#38] : PI digits generated (57145 chars) <---- 
[09:27:18] [INFO   ] Task time cpuBoundTask #4 (s): 14 
[09:27:18] [INFO   ] 5 [#40] : PI digits generated (57145 chars) <---- 
[09:27:18] [INFO   ] Task time cpuBoundTask #5 (s): 14 
[09:27:19] [INFO   ] 6 [#42] : PI digits generated (57145 chars) <---- 
[09:27:19] [INFO   ] Task time cpuBoundTask #6 (s): 14 
[09:27:20] [INFO   ] 7 [#44] : PI digits generated (57145 chars) <---- 
[09:27:20] [INFO   ] Task time cpuBoundTask #7 (s): 14 
[09:27:21] [INFO   ] 8 [#46] : PI digits generated (57145 chars) <---- 
[09:27:21] [INFO   ] Task time cpuBoundTask #8 (s): 14 
[09:27:21] [INFO   ] Total execution time for 8 tasks (s): 21 

In comparison to the I/O-bound case, we can see that both executors consume the same
number of OS threads (8) and finish in the exact same time (21s total, 14s per task).
This is a good moment to say that virtual threads provide zero benefit for CPU-bound workloads.

Now, let't have some specific conclusions:

A) Same performance (wall-clock) (21s Total, 14s Per Task)

-> We get a true parallelism on 8 cores because TASKS_NR = 8 matches the 8 available processors.
All 8 tasks run in parallel on separate CPU cores. Each task finishes in 14 seconds 
(7s stagger + 14s for task #8 = 21s total).
-> Virtual threads don't make CPU instructions execute faster.

B) 1-to-1 carrier thread saturation (no multiplexing!)

-> If we look at the worker assignments in the virtual thread log we notice that
unlike the I/O-bound case (where 8 virtual threads shared just 3 workers), 
here every single virtual thread has its own carrier platform thread 
(worker-1 through worker-8 across tasks 1 through 8).
-> Why's that? Because genPIDigits(...) is CPU-bound and never hits a blocking point, 
none of the virtual threads ever unmount until they finish. Each virtual thread 
pins a carrier OS thread for its entire 14-second lifetime. This reduce virtual threads 
to a 1-to-1 wrapper over platform threads plus some extra scheduling add.

C) What happens if tasks exceed availableProcessors()?

-> If you increase TASKS_NR from 8 to 16 (or 1,000) CPU-bound tasks:
	--> Virtual threads still have only 8 carrier workers in ForkJoinPool-1. Tasks 9 
            through 16 just sit in the queue waiting for one of the first 8 tasks to 
            finish (no cooperative preemption).
	--> Platform threads (newThreadPerTaskExecutor()) spawn 16+ OS threads that compete
            for the 8 cores via OS preemptive time-slicing, adding context-switching overhead.
	--> Neither newThreadPerTaskExecutor() nor newVirtualThreadPerTaskExecutor() is ideal 
            for heavy CPU-bound workloads. So, use a fixed platform thread pool sized to 
            availableProcessors() (Executors.newFixedThreadPool(TASKS_NR)) or parallel streams.
*/