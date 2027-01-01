// Main.java
package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static class Terminal {

        public static String connect(String service) throws ConnectionException {
            
            logger.info(() -> "Service " + service + " (" + Thread.currentThread() + ") "
                    + "attempts to acquire a connection ...");

            try {
                Thread.sleep(Duration.ofMillis(300));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while connecting " + service, ex);
            }

            double roll = ThreadLocalRandom.current().nextDouble();
            
            if (roll < 0.15d) {
                throw new ConnectionException(ConnectionStatus.CONNECTION_EXHAUSTED); // unrecoverable
            }
            
            if (roll < 0.45d) {
                throw new ConnectionException(ConnectionStatus.CONNECTION_REFUSED);   // triggers bad restart
            }
            
            if (roll < 0.75d) {
                throw new ConnectionException(ConnectionStatus.CONNECTION_TIMEOUT);   // recoverable
            }

            return service + " connected";
        }

        // should be called ONLY when no services are trying to connect
        public static String restart() {
            logger.warning(() -> "Restarting terminal from " + Thread.currentThread() + " ...");
            return "restarted";
        }
    }

    public static void main(String[] args) {
        
        try {
            List<String> services = Stream.of("S1", "S2", "S3", "S4", "S5", "S6")
                    .gather(mapConcurrent(3, service -> {
                        try {
                            return Terminal.connect(service);
                        } catch (ConnectionException ex) {
                            return switch (ex.getStatus()) {
                                case CONNECTION_TIMEOUT -> service + " timeout";
                                case CONNECTION_REFUSED -> Terminal.restart(); // DON'T DO THIS: other services are still connecting!
                                case CONNECTION_EXHAUSTED -> throw new RuntimeException(ex);
                            };
                        }
                    }))
                    .toList();

            logger.info(() -> "Connected services: " + services);
        } catch (RuntimeException e) {
            logger.severe(() -> "Pipeline aborted: " + e.getCause());
        }
    }
}
