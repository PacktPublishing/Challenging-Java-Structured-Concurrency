package challenge.concurrency;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import static java.util.concurrent.Future.State.SUCCESS;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            // Using mapMulti() to filter SUCCESS states and cast to String in one step
            List<String> wifi1 = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B", () -> "wifi-C"))
                    .stream()
                    .<String>mapMulti((t, r) -> {
                        if (t.state() == SUCCESS) {
                            r.accept((String) t.resultNow());
                        }
                    })
                    .toList();

            // Filtering SUCCESS states and converting resultNow() via toString()
            List<String> wifi2 = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B", () -> "wifi-C"))
                    .stream()
                    .filter(t -> t.state() == SUCCESS)
                    .map(t -> t.resultNow().toString())
                    .toList();

            // Without an explicit type witness on invokeAll(), target-type inference yields List<Object>
            List<Object> wifi3 = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B", () -> "wifi-C"))
                    .stream()
                    .filter(t -> t.state() == SUCCESS)
                    .map(Future::resultNow)
                    .toList();

            logger.info(() -> "wifi1: " + wifi1);
            logger.info(() -> "wifi2: " + wifi2);
            logger.info(() -> "wifi3: " + wifi3);
        }
    }
}
