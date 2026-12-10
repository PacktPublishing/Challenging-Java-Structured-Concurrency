package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

public class BlockedVirtualThread {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(BlockedVirtualThread.class.getName());

    public static void main(String[] args) throws InterruptedException {
        new BlockedVirtualThread().blockedVirtualThread();
    }

    public void blockedVirtualThread() throws InterruptedException {
        Thread vt1 = Thread.ofVirtual().name("vt1")
                .unstarted(new SynchronousClass());
        Thread vt2 = Thread.ofVirtual().name("vt2")
                .unstarted(new SynchronousClass());

        vt1.start();
        // give vt1 time to enter synchronousCode() and acquire the class monitor lock
        Thread.sleep(Duration.ofMillis(200));

        vt2.start();
        // give vt2 time to attempt entering synchronousCode() and become BLOCKED
        Thread.sleep(Duration.ofMillis(200));

        logger.info(() -> "Thread: " + vt1.getName() + " state: " + vt1.getState()); // WAITING
        logger.info(() -> "Blocked Virtual Thread (" + vt2.getName() + ") state: " + vt2.getState()); // BLOCKED

        // release vt1 so it exits the synchronized method, allowing vt2 to finish
        LockSupport.unpark(vt1);
        vt1.join();
        vt2.join();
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
