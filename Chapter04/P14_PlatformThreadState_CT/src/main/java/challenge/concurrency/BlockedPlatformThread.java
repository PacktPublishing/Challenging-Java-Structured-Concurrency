package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

public class BlockedPlatformThread {        
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(BlockedPlatformThread.class.getName());
    
    public void blockedPlatformThread() throws InterruptedException {

        Thread pt1 = Thread.ofPlatform().name("pt1").unstarted(new SynchronousClass());
        Thread pt2 = Thread.ofPlatform().name("pt2").unstarted(new SynchronousClass());

        pt1.start();
        // give pt1 time to enter synchronousCode() and acquire the class monitor lock
        Thread.sleep(Duration.ofMillis(200));

        pt2.start();
        // give pt2 time to attempt entering synchronousCode() and become BLOCKED
        Thread.sleep(Duration.ofMillis(200));

        logger.info(() -> "Thread: " + pt1.getName() + " state: " + pt1.getState()); // WAITING
        logger.info(() -> "Blocked Platform Thread (" + pt2.getName() + ") state: " + pt2.getState()); // BLOCKED

        // release pt1 so it exits the synchronized method, allowing pt2 to finish
        LockSupport.unpark(pt1);
        pt1.join();
        pt2.join();
    }

    private static class SynchronousClass implements Runnable {

        @Override
        public void run() {
            logger.info(() -> "Thread in run(): " + Thread.currentThread().getName());
            synchronousCode();
        }

        public static synchronized void synchronousCode() {
            logger.info(() -> "Thread in synchronousCode(): " + Thread.currentThread().getName());
            // parks without releasing the SynchronousClass.class monitor lock and consumes 0% CPU
            LockSupport.park();
        }
    }
}