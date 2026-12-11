package challenge.concurrency;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import static java.util.concurrent.Future.State.FAILED;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            // Using mapMulti() to filter FAILED states and extract Throwable in one step
            List<Throwable> wifi1Ex = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B", () -> "wifi-C".substring(25)))
                    .stream()
                    .<Throwable>mapMulti((t, r) -> {
                        if (t.state() == FAILED) {
                            r.accept(t.exceptionNow());
                        }
                    })
                    .toList();

            // Filtering FAILED states and mapping via Future::exceptionNow
            List<Throwable> wifi2Ex = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B".codePointAt(10), () -> "wifi-C"))
                    .stream()
                    .filter(t -> t.state() == FAILED)
                    .map(Future::exceptionNow)
                    .toList();

            // Collecting the failed Future instances 
            List<Future<?>> wifi3Ex = executor.invokeAll(
                    List.of(() -> "wifi-A", () -> "wifi-B", () -> "wifi-C".charAt(10)))
                    .stream()
                    .<Future<?>>map(t -> t) // or use executor.<String>invokeAll(...) for List<Future<String>>
                    .filter(t -> t.state() == FAILED)
                    .toList();

            logger.severe(() -> "wifi1Ex: " + wifi1Ex);
            logger.severe(() -> "wifi2Ex: " + wifi2Ex);
            logger.severe(() -> "wifi3Ex: " + wifi3Ex);
        }
    }
}
