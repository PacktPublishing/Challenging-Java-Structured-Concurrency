package challenge.concurrency;

import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<String> REQUEST_USER = ScopedValue.newInstance();

    public static void main(String[] args) {

        // only 2 platform threads are reused for 6 tasks
        try (var pool = Executors.newFixedThreadPool(2)) {

            for (int i = 1; i <= 4; i++) {
                String user = "user-" + i;
                pool.submit(() -> ScopedValue.where(REQUEST_USER, user).run(() -> {
                    logger.info(() -> Thread.currentThread().getName()
                            + " | processing for: " + REQUEST_USER.get());
                }));
            }
           
            // Unlike ThreadLocal, there is zero leftover state from user-1 ... user-4!
            for (int i = 5; i <= 6; i++) {
                pool.submit(() -> {
                    logger.info(() -> Thread.currentThread().getName()
                            + " | unauthenticated task sees: " + REQUEST_USER.orElse("Not bound"));
                });
            }
        }
    }
}
