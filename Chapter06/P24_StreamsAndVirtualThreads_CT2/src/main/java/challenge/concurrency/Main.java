package challenge.concurrency;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import static java.util.concurrent.Future.State.SUCCESS;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import static java.util.stream.Collectors.partitioningBy;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    public record EndpointStatus(String url, int statusCode, long latencyMs) {}

    public static void main(String[] args) throws InterruptedException {
        List<String> urls = List.of(
                "https://dummyjson.com" + "/users/1",            // 200 OK -> SUCCESS
                "https://dummyjson.com" + "/users/2",            // 200 OK -> SUCCESS
                "https://dummyjson.com" + "/users/999999",       // 404 Not Found -> FAILED
                "https://dummyjson.com" + "/users/1?delay=5000"  // 5s delay -> CANCELLED at 3s
        );

        checkEndpoints(urls);
    }

    public static void checkEndpoints(List<String> urls) throws InterruptedException {

        // Map URLs to Callable tasks via Stream
        List<Callable<EndpointStatus>> tasks = urls.stream()
                .<Callable<EndpointStatus>>map(url -> () -> ping(url))
                .toList();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            // Execute all checks concurrently (3s deadline)
            List<Future<EndpointStatus>> futures = executor.invokeAll(tasks, 3, TimeUnit.SECONDS);

            // Partition Futures into healthy (SUCCESS) vs. unhealthy (FAILED / CANCELLED)
            Map<Boolean, List<Future<EndpointStatus>>> report = futures.stream()
                    .collect(partitioningBy(f -> f.state() == SUCCESS));

            List<EndpointStatus> healthy = report.get(true).stream()
                    .map(Future::resultNow)
                    .toList();

            List<String> unhealthy = report.get(false).stream()
                    .map(f -> switch (f.state()) {
                case FAILED -> {
                    Throwable ex = f.exceptionNow();
                    String msg = (ex.getMessage() != null) ? ex.getMessage() : ex.toString();
                    yield "FAILED -> " + msg;
                }
                case CANCELLED ->
                    "CANCELLED -> Timed out after 3s";
                default ->
                    "UNEXPECTED -> " + f.state();
            })
                    .toList();

            logger.info(() -> "Healthy endpoints (" + healthy.size() + "): " + healthy);
            logger.warning(() -> "Unhealthy endpoints (" + unhealthy.size() + "): " + unhealthy);
        }
    }

    private static EndpointStatus ping(String url) throws IOException, InterruptedException {

        long start = System.nanoTime();

        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
        HttpResponse<Void> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        if (response.statusCode() != 200) {
            throw new IOException(url + " returned HTTP " + response.statusCode());
        }

        return new EndpointStatus(url, response.statusCode(), latencyMs);
    }
}
