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
    private static final int NR_THREADS = 10;

    private static final ThreadLocal<String> threadLocal = new ThreadLocal<>();
    private static final ScopedValue<String> scopedValue = ScopedValue.newInstance();

    public static void runThreadLocal() {
        Thread child = Thread.ofPlatform().start(() -> {
            threadLocal.set("In TH: " + Thread.currentThread());
            try {
                logger.info(threadLocal.get());
            } finally {
                threadLocal.remove();
            }
        });

        logger.info(threadLocal.get());
        joinUnchecked(child);
    }

    public static void runScopedValue() {
        Thread child = Thread.ofPlatform().start(() -> {
            ScopedValue.where(scopedValue, "In SV: " + Thread.currentThread())
                    .run(() -> logger.info(scopedValue.get()));
        });

        logger.info(scopedValue.get());
        joinUnchecked(child);
    }

    public static void main(String[] args) {
        logger.info("ThreadLocal:");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_THREADS)) {
            for (int i = 0; i < NR_THREADS; i++) {
                executor.submit(() -> {
                    threadLocal.set("Out TH: " + Thread.currentThread());
                    try {
                        runThreadLocal();
                    } finally {
                        threadLocal.remove();
                    }
                });
            }
        }

        logger.info("");
        logger.info("ScopedValue:");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_THREADS)) {
            for (int i = 0; i < NR_THREADS; i++) {
                executor.submit(() -> {
                    ScopedValue.where(scopedValue, "Out SV: " + Thread.currentThread())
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
