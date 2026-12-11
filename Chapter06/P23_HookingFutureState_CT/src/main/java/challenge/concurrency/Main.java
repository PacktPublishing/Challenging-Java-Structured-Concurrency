package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {
        String courier = findCourier();
        logger.info(courier);
    }

    public static String findCourier() {

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            return executor.invokeAny(
                    List.of(Main::fanCourier,
                            Main::cargusCourier,
                            Main::samedayCourier),
                    3, TimeUnit.SECONDS
            );

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return "The courier search was interrupted";
        } catch (TimeoutException ex) {
            return "No courier responded within the allotted time";
        } catch (ExecutionException ex) {
            return "No couriers are available";
        }
    }

    public static String fanCourier() {
        // return "Fan-Courier";
        throw new RuntimeException("Closed");
    }

    public static String cargusCourier() throws InterruptedException {
        // Thread.sleep(Duration.ofSeconds(5));
        // return "Cargus-Courier";
        throw new RuntimeException("Closed");
    }

    public static String samedayCourier() {
        // return "Sameday-Courier";
        throw new RuntimeException("Closed");
    }
}
