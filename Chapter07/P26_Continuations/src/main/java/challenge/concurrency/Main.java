package challenge.concurrency;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        Runnable voidTask = () -> {
            logger.info(Thread.currentThread().toString());
            try {
                // minimum delay of 500ms ensures carrier threads rotate
                Thread.sleep(ThreadLocalRandom.current().nextLong(500, 2000));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            logger.info(Thread.currentThread().toString());
        };

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < Runtime.getRuntime().availableProcessors() + 1; i++) {
                executor.submit(voidTask);
            }
        }
    }
}
