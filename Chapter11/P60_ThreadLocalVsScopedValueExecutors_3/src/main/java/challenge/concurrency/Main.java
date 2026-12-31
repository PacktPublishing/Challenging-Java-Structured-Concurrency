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
        
        // read outer value ("Out TH: ...")
        logger.info(() -> "Before rebind: " + threadLocal.get());

        // save the previous value before overwriting
        String previous = threadLocal.get();
        threadLocal.set("In TH (rebound): " + Thread.currentThread());
        
        try {
            logger.info(() -> "During rebind: " + threadLocal.get());
        } finally {
            // restore the previous value on exit
            threadLocal.set(previous);
        }

        // verify outer value is restored ("Out TH: ...")
        logger.info(() -> "After rebind: " + threadLocal.get());
    }

    public static void runScopedValue() {
        
        // read outer value ("Out SV: ...")
        logger.info(() -> "Before rebind: " + scopedValue.get());

        // rebinding on the same thread
        ScopedValue.where(scopedValue, "In SV (rebound): " + Thread.currentThread())
                .run(() -> logger.info(() -> "During rebind: " + scopedValue.get()));

        // outer value ("Out SV: ...") is automatically restored
        logger.info(() -> "After rebind: " + scopedValue.get());
    }

    public static void main(String[] args) {
        
        logger.info("ThreadLocal (manual save and restore required for rebinding):");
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
        logger.info("ScopedValue (automatic nested rebinding and restoration):");
        try (ExecutorService executor = Executors.newFixedThreadPool(NR_THREADS)) {
            for (int i = 0; i < NR_THREADS; i++) {
                executor.submit(() -> {
                    ScopedValue.where(scopedValue, "Out SV: " + Thread.currentThread())
                            .run(Main::runScopedValue);
                });
            }
        }
    }
}
