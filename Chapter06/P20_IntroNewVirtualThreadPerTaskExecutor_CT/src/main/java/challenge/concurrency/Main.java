package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final int TASK_NR = 5;

    public static void main(String[] args) throws InterruptedException {

        CountDownLatch latch = new CountDownLatch(TASK_NR);

        Runnable voidTask = () -> {
            try {
                logger.info(Thread.currentThread().toString());
                
                Thread.sleep(Duration.ofSeconds(2));
                logger.info(() -> "Task successfully executed by thread #"
                        + Thread.currentThread().threadId());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                latch.countDown();
            }
        };

        VirtualExecutor vExecutor = new VirtualExecutor();
        for (int i = 0; i < TASK_NR; i++) {
            vExecutor.execute(voidTask);
        }

        logger.info("All tasks submitted! Main thread is not blocked.");
        latch.await(); // Keep JVM alive until all 5 virtual threads complete
        logger.info("All tasks finished!");
    }
}
