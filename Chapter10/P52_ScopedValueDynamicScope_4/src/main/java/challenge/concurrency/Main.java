package challenge.concurrency;

import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<String> REQUEST_ID = ScopedValue.newInstance();
    private static final ScopedValue<String> TX_ID = ScopedValue.newInstance();

    public static void main(String[] args) throws InterruptedException {

        Thread vt = Thread.ofVirtual().start(() -> {
            // Outer dynamic scope: binds REQUEST_ID for the entire HTTP request
            ScopedValue.where(REQUEST_ID, "req-101").run(() -> {
                logger.info(() -> "Controller   -> req=" + REQUEST_ID.get()
                        + ", tx=" + TX_ID.orElse("none"));

                serviceLayer();

                // After serviceLayer() exits, TX_ID is unbound, while REQUEST_ID stays active!
                logger.info(() -> "Controller   -> req=" + REQUEST_ID.get()
                        + ", tx=" + TX_ID.orElse("none"));
            });
        });

        vt.join();
    }

    private static void serviceLayer() {
        // Inner nested dynamic scope: adds TX_ID while keeping outer REQUEST_ID visible
        ScopedValue.where(TX_ID, "tx-555").run(() -> {
            logger.info(() -> "Service      -> req=" + REQUEST_ID.get()
                    + ", tx=" + TX_ID.orElse("none"));

            repositoryLayer();
        });
    }

    private static void repositoryLayer() {
        // Deepest nested callee sees BOTH outer REQUEST_ID and inner TX_ID
        logger.info(() -> "Repository   -> req=" + REQUEST_ID.get()
                + ", tx=" + TX_ID.orElse("none"));
    }
}
