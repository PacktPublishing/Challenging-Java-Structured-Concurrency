package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        int targetThreads = 2_000_000;
        CountDownLatch startedLatch = new CountDownLatch(targetThreads);

        for (int i = 1; i <= targetThreads; i++) {
            
            int current = i;
            Thread.startVirtualThread(() -> {
                if (current % 100_000 == 0) {
                    logger.info(() -> "Started virtual threads: " + current);
                }
                
                startedLatch.countDown();
                LockSupport.park();
            });
        }

        startedLatch.await(); // wait until all 2M virtual threads have started and reached the park point
        logger.info("All virtual threads parked. Inspect heap/CPU now.");
        
        Thread.sleep(Duration.ofMinutes(5)); // keeps JVM alive for "jcmd" inspection
    }
}
