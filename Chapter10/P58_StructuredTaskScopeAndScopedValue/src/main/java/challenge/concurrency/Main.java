package challenge.concurrency;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int NR_THREADS = 10;

    private static final InheritableThreadLocal<String> threadLocal = new InheritableThreadLocal<>();
    private static final ScopedValue<String> scopedValue = ScopedValue.newInstance();

    public static void runThreadLocal() {

        // unstructured child thread inheriting a copy from the parent
        Thread child = Thread.ofPlatform().start(() -> {
            try {
                logger.info(() -> "In TH (inherited): " + threadLocal.get());
            } finally {
                // clean up the child's copy
                threadLocal.remove();
            }
        });

        logger.info(() -> "Out TH (parent):   " + threadLocal.get());
        joinUnchecked(child);
    }

    public static void runScopedValue() {

        // all forked virtual threads inherit scopedValue
        try (var scope = StructuredTaskScope.open(Joiner.awaitAllSuccessfulOrThrow())) {
            scope.fork(() -> {
                logger.info(() -> "In SV (inherited): " + scopedValue.get());
            });

            logger.info(() -> "Out SV (parent):   " + scopedValue.get());

            scope.join();

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        }
    }

    public static void main(String[] args) {
        
        logger.info("InheritableThreadLocal:");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_THREADS)) {
            
            for (int i = 0; i < NR_THREADS; i++) {
                executor.submit(() -> {
                    
                    threadLocal.set("Parent-TH-" + Thread.currentThread().getName());
                    
                    try {
                        runThreadLocal();
                    } finally {
                        threadLocal.remove();
                    }
                });
            }
        }

        logger.info("");
        logger.info("ScopedValue and StructuredTaskScope:");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_THREADS)) {
            
            for (int i = 0; i < NR_THREADS; i++) {
                executor.submit(() -> {
                    
                    ScopedValue.where(scopedValue, "Parent-SV-" + Thread.currentThread().getName())
                            .run(Main::runScopedValue);
                });
            }
        }
    }

    private static void joinUnchecked(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }
}
