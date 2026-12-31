package challenge.concurrency;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class Main {

    static {        
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int NR_TASKS = 10;

    private static final ThreadLocal<String> threadLocal = new ThreadLocal<>();
    private static final ScopedValue<String> scopedValue = ScopedValue.newInstance();

    public static void main(String[] args) {

        logger.info("ThreadLocal (pooled platform threads - requires try/finally cleanup):");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_TASKS)) {
            for (int i = 0; i < NR_TASKS; i++) {
                executor.submit(() -> {
                    threadLocal.set(Thread.currentThread().toString());
                    
                    try {
                        logger.info(threadLocal.get());
                    } finally {                       
                        threadLocal.remove();
                    }
                });
            }
        }

        logger.info("");
        logger.info("ScopedValue (pooled platform threads - automatic cleanup and nested propagation):");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_TASKS)) {
            for (int i = 0; i < NR_TASKS; i++) {
                executor.submit(() -> {
                    
                    ScopedValue.where(scopedValue, Thread.currentThread().toString())
                            .run(Main::downstreamWork);
                });
            }
        }
    }

    private static void downstreamWork() {
        
        // accessed down the call stack without passing method parameters
        logger.info(scopedValue.get());
    }
}
