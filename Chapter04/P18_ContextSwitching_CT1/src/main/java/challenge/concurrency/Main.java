package challenge.concurrency;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
        
        System.setProperty("jdk.virtualThreadScheduler.parallelism", "2");
        System.setProperty("jdk.virtualThreadScheduler.maxPoolSize", "2");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    private static final int MAX_NR_OF_THREADS = 100;
    private static final AtomicInteger switchCount = new AtomicInteger(0);

    static class VtPtThreadFactory implements ThreadFactory {

        @Override
        public Thread newThread(Runnable r) {
            // return Thread.ofPlatform().unstarted(r); // platform thread
            return Thread.ofVirtual().unstarted(r);
        }
    }

    private static String extractCarrierName(Thread thread) {
        
        String info = thread.toString(); 
        int atIndex = info.indexOf('@');
        return (atIndex != -1) ? info.substring(atIndex + 1) : info;
    }

    public static void taskNr(int nr) {
        String beforeCarrier = extractCarrierName(Thread.currentThread());

        try {
            Thread.sleep(Duration.ofSeconds(2));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        String afterCarrier = extractCarrierName(Thread.currentThread());

        if (!beforeCarrier.equals(afterCarrier)) {
            switchCount.incrementAndGet();
        }
    }

    public static void main(String[] args) {                

        Instant start = Instant.now();

        try (ExecutorService vtptExecutor = Executors
                .newThreadPerTaskExecutor(new VtPtThreadFactory())) {
            
            for (int i = 0; i < MAX_NR_OF_THREADS; i++) {
                int nr = i;
                vtptExecutor.submit(() -> taskNr(nr));
            }
        }

        Duration elapsed = Duration.between(start, Instant.now());
        logger.info(() -> "Total time: " + elapsed.toMillis() + " ms");
        logger.info(() -> "Carrier switches: " + switchCount.get() + " / " + MAX_NR_OF_THREADS);
    }
}
