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
        long globalStart = System.nanoTime();

        // switch to Executors.newVirtualThreadPerTaskExecutor() and compare the results
        try (ExecutorService executor = Executors.newThreadPerTaskExecutor(Executors.defaultThreadFactory())) {
            for (int i = 0; i < TASKS_NR; i++) {
                int taskId = i + 1;
                executor.submit(() -> {
                    long taskStart = System.nanoTime();
                    ioBoundTask(taskId);
                    logger.info(() -> "Task time ioBoundTask #" + taskId + " (s): "
                            + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - taskStart));
                });

                Thread.sleep(Duration.ofSeconds(1)); // stagger incoming requests
            }
        }

        logger.info(() -> "Total execution time for " + TASKS_NR + " tasks (s): "
                + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - globalStart));
    }
}

/* Assuming the following output:

--- Executors.newThreadPerTaskExecutor(Executors.defaultThreadFactory()) ---

[08:54:13] [INFO   ] 1: Thread[#28,pool-1-thread-1,5,main] 
[08:54:13] [INFO   ] 1 [#28] : Database query ---->  
[08:54:14] [INFO   ] 2: Thread[#29,pool-1-thread-2,5,main] 
[08:54:14] [INFO   ] 2 [#29] : Database query ---->  
[08:54:15] [INFO   ] 3: Thread[#30,pool-1-thread-3,5,main] 
[08:54:15] [INFO   ] 3 [#30] : Database query ---->  
[08:54:16] [INFO   ] 4: Thread[#31,pool-1-thread-4,5,main] 
[08:54:16] [INFO   ] 4 [#31] : Database query ---->  
[08:54:16] [INFO   ] 1 [#28] : Result set <---- 
[08:54:16] [INFO   ] 1 [#28] : Service request ---->  
[08:54:17] [INFO   ] 2 [#29] : Result set <---- 
[08:54:17] [INFO   ] 5: Thread[#32,pool-1-thread-5,5,main] 
[08:54:17] [INFO   ] 2 [#29] : Service request ---->  
[08:54:17] [INFO   ] 5 [#32] : Database query ---->  
[08:54:18] [INFO   ] 6: Thread[#33,pool-1-thread-6,5,main] 
[08:54:18] [INFO   ] 6 [#33] : Database query ---->  
[08:54:18] [INFO   ] 3 [#30] : Result set <---- 
[08:54:18] [INFO   ] 3 [#30] : Service request ---->  
[08:54:18] [INFO   ] 1 [#28] : JSON response <---- 
[08:54:18] [INFO   ] 1 [#28] : Print report ---->  
[08:54:19] [INFO   ] 7: Thread[#34,pool-1-thread-7,5,main] 
[08:54:19] [INFO   ] 4 [#31] : Result set <---- 
[08:54:19] [INFO   ] 2 [#29] : JSON response <---- 
[08:54:19] [INFO   ] 4 [#31] : Service request ---->  
[08:54:19] [INFO   ] 2 [#29] : Print report ---->  
[08:54:19] [INFO   ] 7 [#34] : Database query ---->  
[08:54:19] [INFO   ] 1 [#28] : 200 OK <---- 
[08:54:19] [INFO   ] Task time ioBoundTask #1 (s): 6 
[08:54:20] [INFO   ] 5 [#32] : Result set <---- 
[08:54:20] [INFO   ] 8: Thread[#35,pool-1-thread-8,5,main] 
[08:54:20] [INFO   ] 5 [#32] : Service request ---->  
[08:54:20] [INFO   ] 8 [#35] : Database query ---->  
[08:54:20] [INFO   ] 2 [#29] : 200 OK <---- 
[08:54:20] [INFO   ] Task time ioBoundTask #2 (s): 6 
[08:54:20] [INFO   ] 3 [#30] : JSON response <---- 
[08:54:20] [INFO   ] 3 [#30] : Print report ---->  
[08:54:21] [INFO   ] 6 [#33] : Result set <---- 
[08:54:21] [INFO   ] 4 [#31] : JSON response <---- 
[08:54:21] [INFO   ] 6 [#33] : Service request ---->  
[08:54:21] [INFO   ] 4 [#31] : Print report ---->  
[08:54:21] [INFO   ] 3 [#30] : 200 OK <---- 
[08:54:21] [INFO   ] Task time ioBoundTask #3 (s): 6 
[08:54:22] [INFO   ] 5 [#32] : JSON response <---- 
[08:54:22] [INFO   ] 7 [#34] : Result set <---- 
[08:54:22] [INFO   ] 5 [#32] : Print report ---->  
[08:54:22] [INFO   ] 7 [#34] : Service request ---->  
[08:54:22] [INFO   ] 4 [#31] : 200 OK <---- 
[08:54:22] [INFO   ] Task time ioBoundTask #4 (s): 6 
[08:54:23] [INFO   ] 8 [#35] : Result set <---- 
[08:54:23] [INFO   ] 6 [#33] : JSON response <---- 
[08:54:23] [INFO   ] 8 [#35] : Service request ---->  
[08:54:23] [INFO   ] 6 [#33] : Print report ---->  
[08:54:23] [INFO   ] 5 [#32] : 200 OK <---- 
[08:54:23] [INFO   ] Task time ioBoundTask #5 (s): 6 
[08:54:24] [INFO   ] 7 [#34] : JSON response <---- 
[08:54:24] [INFO   ] 7 [#34] : Print report ---->  
[08:54:24] [INFO   ] 6 [#33] : 200 OK <---- 
[08:54:24] [INFO   ] Task time ioBoundTask #6 (s): 6 
[08:54:25] [INFO   ] 8 [#35] : JSON response <---- 
[08:54:25] [INFO   ] 8 [#35] : Print report ---->  
[08:54:25] [INFO   ] 7 [#34] : 200 OK <---- 
[08:54:25] [INFO   ] Task time ioBoundTask #7 (s): 6 
[08:54:26] [INFO   ] 8 [#35] : 200 OK <---- 
[08:54:26] [INFO   ] Task time ioBoundTask #8 (s): 6 
[08:54:26] [INFO   ] Total execution time for 8 tasks (s): 13 

--- Executors.newVirtualThreadPerTaskExecutor() ---
[08:55:26] [INFO   ] 1: VirtualThread[#29]/runnable@ForkJoinPool-1-worker-1 
[08:55:26] [INFO   ] 1 [#29] : Database query ---->  
[08:55:27] [INFO   ] 2: VirtualThread[#33]/runnable@ForkJoinPool-1-worker-1 
[08:55:27] [INFO   ] 2 [#33] : Database query ---->  
[08:55:28] [INFO   ] 3: VirtualThread[#34]/runnable@ForkJoinPool-1-worker-1 
[08:55:28] [INFO   ] 3 [#34] : Database query ---->  
[08:55:29] [INFO   ] 4: VirtualThread[#35]/runnable@ForkJoinPool-1-worker-1 
[08:55:29] [INFO   ] 4 [#35] : Database query ---->  
[08:55:29] [INFO   ] 1 [#29] : Result set <---- 
[08:55:29] [INFO   ] 1 [#29] : Service request ---->  
[08:55:30] [INFO   ] 5: VirtualThread[#36]/runnable@ForkJoinPool-1-worker-1 
[08:55:30] [INFO   ] 2 [#33] : Result set <---- 
[08:55:30] [INFO   ] 5 [#36] : Database query ---->  
[08:55:30] [INFO   ] 2 [#33] : Service request ---->  
[08:55:31] [INFO   ] 6: VirtualThread[#39]/runnable@ForkJoinPool-1-worker-2 
[08:55:31] [INFO   ] 6 [#39] : Database query ---->  
[08:55:31] [INFO   ] 3 [#34] : Result set <---- 
[08:55:31] [INFO   ] 3 [#34] : Service request ---->  
[08:55:31] [INFO   ] 1 [#29] : JSON response <---- 
[08:55:31] [INFO   ] 1 [#29] : Print report ---->  
[08:55:32] [INFO   ] 7: VirtualThread[#40]/runnable@ForkJoinPool-1-worker-2 
[08:55:32] [INFO   ] 4 [#35] : Result set <---- 
[08:55:32] [INFO   ] 2 [#33] : JSON response <---- 
[08:55:32] [INFO   ] 4 [#35] : Service request ---->  
[08:55:32] [INFO   ] 7 [#40] : Database query ---->  
[08:55:32] [INFO   ] 2 [#33] : Print report ---->  
[08:55:32] [INFO   ] 1 [#29] : 200 OK <---- 
[08:55:33] [INFO   ] Task time ioBoundTask #1 (s): 6 
[08:55:33] [INFO   ] 5 [#36] : Result set <---- 
[08:55:33] [INFO   ] 8: VirtualThread[#41]/runnable@ForkJoinPool-1-worker-4 
[08:55:33] [INFO   ] 5 [#36] : Service request ---->  
[08:55:33] [INFO   ] 8 [#41] : Database query ---->  
[08:55:33] [INFO   ] 3 [#34] : JSON response <---- 
[08:55:33] [INFO   ] 2 [#33] : 200 OK <---- 
[08:55:33] [INFO   ] 3 [#34] : Print report ---->  
[08:55:33] [INFO   ] Task time ioBoundTask #2 (s): 6 
[08:55:34] [INFO   ] 6 [#39] : Result set <---- 
[08:55:34] [INFO   ] 6 [#39] : Service request ---->  
[08:55:34] [INFO   ] 4 [#35] : JSON response <---- 
[08:55:34] [INFO   ] 4 [#35] : Print report ---->  
[08:55:34] [INFO   ] 3 [#34] : 200 OK <---- 
[08:55:34] [INFO   ] Task time ioBoundTask #3 (s): 6 
[08:55:35] [INFO   ] 5 [#36] : JSON response <---- 
[08:55:35] [INFO   ] 5 [#36] : Print report ---->  
[08:55:35] [INFO   ] 7 [#40] : Result set <---- 
[08:55:35] [INFO   ] 7 [#40] : Service request ---->  
[08:55:35] [INFO   ] 4 [#35] : 200 OK <---- 
[08:55:35] [INFO   ] Task time ioBoundTask #4 (s): 6 
[08:55:36] [INFO   ] 8 [#41] : Result set <---- 
[08:55:36] [INFO   ] 8 [#41] : Service request ---->  
[08:55:36] [INFO   ] 6 [#39] : JSON response <---- 
[08:55:36] [INFO   ] 5 [#36] : 200 OK <---- 
[08:55:36] [INFO   ] 6 [#39] : Print report ---->  
[08:55:36] [INFO   ] Task time ioBoundTask #5 (s): 6 
[08:55:37] [INFO   ] 7 [#40] : JSON response <---- 
[08:55:37] [INFO   ] 7 [#40] : Print report ---->  
[08:55:37] [INFO   ] 6 [#39] : 200 OK <---- 
[08:55:37] [INFO   ] Task time ioBoundTask #6 (s): 6 
[08:55:38] [INFO   ] 8 [#41] : JSON response <---- 
[08:55:38] [INFO   ] 8 [#41] : Print report ---->  
[08:55:38] [INFO   ] 7 [#40] : 200 OK <---- 
[08:55:38] [INFO   ] Task time ioBoundTask #7 (s): 6 
[08:55:39] [INFO   ] 8 [#41] : 200 OK <---- 
[08:55:39] [INFO   ] Task time ioBoundTask #8 (s): 6 
[08:55:39] [INFO   ] Total execution time for 8 tasks (s): 13 
*/

// Here are the conclusions for 8 tasks:

/*
A) Same performance, wall-clock (13s Total, 6s Per Task)

-> There are 8 tasks (TASKS_NR = 8), each taking 6 seconds of I/O wait time, 
   staggered by 1 second between submissions: 7s stagger + 6s for the final task = 13s.
-> Virtual threads are not faster than platform threads. Each individual task still takes 
   6 seconds to finish in both runs.

B) Major difference in carrier/OS thread usage

-> Platform threads (newThreadPerTaskExecutor) created 8 dedicated platform threads 
   (pool-1-thread-1 through pool-1-thread-8), tying up 8 OS threads that sit idle during
   every blocking I/O step.
-> Virtual threads (newVirtualThreadPerTaskExecutor) created 8 virtual threads 
   (#29, #33, #34, #35, #36, #39, #40, #41), but executed all 8 of them using only 3 carrier 
   platform threads (worker-1, worker-2, and worker-4) out of the 8 available in ForkJoinPool-1!
-> Notice how tasks 1 through 5 all start on worker-1 (#29, #33, #34, #35, #36) because each
   virtual thread unmounts when it hits Database query, freeing worker-1 to pick up 
   the next incoming request.

C) Scalability takeaway (what happens when tasks exceed availableProcessors())

-> At TASKS_NR = 8 (matching 8 CPU cores), both approaches handle the load without problem.
-> However, if incoming requests spike from 8 to 10,000, newThreadPerTaskExecutor(defaultThreadFactory())
   would attempt to spawn 10,000 OS threads (risking OOM or OS context-switching overhead), 
   whereas newVirtualThreadPerTaskExecutor() would multiplex all 10,000 virtual threads onto 
   the existing 8 carrier threads.
*/