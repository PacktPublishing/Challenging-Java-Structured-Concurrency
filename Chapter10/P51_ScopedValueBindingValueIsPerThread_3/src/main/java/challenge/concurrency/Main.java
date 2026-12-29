package challenge.concurrency;

import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<String> TENANT_ID = ScopedValue.newInstance();

    public static void main(String[] args) {

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 1; i <= 3; i++) {
                String tenant = "tenant-" + i;

                // Using call() instead of run() allows InterruptedException from join() to propagate
                executor.submit(() -> ScopedValue.where(TENANT_ID, tenant).call(() -> {
                    logger.info(() -> Thread.currentThread()
                            + " | parent sees: " + TENANT_ID.get());

                    // Spawn an unmanaged (raw) child thread inside the scope
                    // ScopedValue doesn't leak to arbitrary child threads (as InheritableThreadLocal)
                    Thread unmanagedChild = Thread.ofVirtual().start(() -> {
                        logger.info(() -> Thread.currentThread()
                                + " | unmanaged child sees: "
                                + TENANT_ID.orElse("Not bound"));
                    });
                    
                    unmanagedChild.join();

                    return null;
                }));
            }
        }
    }
}
