package challenge.concurrency;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.StructuredTaskScope.Joiner;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final AtomicInteger ACTIVE_BODY_SCOPES = new AtomicInteger(0);

    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final long MAX_DELAY_MILLIS = 10_000;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration OVERALL_TIMEOUT = Duration.ofSeconds(2);

    public static void main(String[] args) throws Exception {

        try (var serverExecutor = Executors.newVirtualThreadPerTaskExecutor();
             HttpClient client = HttpClient.newBuilder()
                     .connectTimeout(CONNECT_TIMEOUT)
                     .build()) {

            HttpServer server = startMockMirrors(serverExecutor);

            try {
                int port = server.getAddress().getPort();

                List<URI> mirrors = List.of(
                        URI.create("http://127.0.0.1:" + port + "/mirror?name=fast&delayMs=40"),
                        URI.create("http://127.0.0.1:" + port + "/mirror?name=medium&delayMs=120"),
                        URI.create("http://127.0.0.1:" + port + "/mirror?name=slow&delayMs=600")
                );

                String payload = raceMirrors(client, mirrors, OVERALL_TIMEOUT);

                logger.info(() -> "Winner payload: " + payload);
            } finally {
                server.stop(0);
            }
        }

        verifyNoActiveBodyScopes();

        logger.info("SUCCESS: HTTP mirror race completed with no active response body scopes.");
    }

    private static String raceMirrors(HttpClient client, List<URI> mirrors, Duration timeout)
            throws Exception {

        Objects.requireNonNull(client, "client");
        Objects.requireNonNull(mirrors, "mirrors");
        Objects.requireNonNull(timeout, "timeout");

        if (mirrors.isEmpty()) {
            throw new IllegalArgumentException("At least one mirror is required");
        }

        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout must be positive");
        }

        List<URI> validatedMirrors = List.copyOf(mirrors);

        for (URI uri : validatedMirrors) {
            String scheme = uri.getScheme();

            if (!uri.isAbsolute()
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null
                    || (!"http".equalsIgnoreCase(scheme)
                    && !"https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("Invalid HTTP mirror URI: " + uri);
            }
        }

        try (var scope = open(
                Joiner.<String>anySuccessfulOrThrow(),
                cf -> cf.withTimeout(timeout))) {

            for (URI uri : validatedMirrors) {
                scope.fork(() -> fetchPayload(client, uri, timeout));
            }

            return scope.join();
        }
    }

    private static String fetchPayload(HttpClient client, URI uri, Duration timeout)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .GET()
                .build();

        HttpResponse<InputStream> response = client.send(
                request,
                HttpResponse.BodyHandlers.limiting(
                        HttpResponse.BodyHandlers.ofInputStream(),
                        MAX_BODY_BYTES));

        InputStream body = Objects.requireNonNull(response.body(), "HTTP response body");
        String mirror = uri.getRawQuery();
        int active = ACTIVE_BODY_SCOPES.incrementAndGet();

        try {
            logger.info(() -> "Opened body scope for " + mirror
                    + " (status=" + response.statusCode()
                    + ", active=" + active + ")");

            try (body) {
                if (response.statusCode() != 200) {
                    throw new IOException("Non-200 from " + mirror + ": " + response.statusCode());
                }

                byte[] bytes = body.readAllBytes();
                String payload = new String(bytes, StandardCharsets.UTF_8);

                logger.info(() -> "Successfully fetched payload from " + mirror
                        + " (" + bytes.length + " bytes)");

                return payload;
            }
        } finally {
            int remaining = ACTIVE_BODY_SCOPES.decrementAndGet();

            logger.info(() -> "Finished body scope for " + mirror
                    + " (active=" + remaining + ")");
        }
    }

    private static HttpServer startMockMirrors(Executor executor) throws IOException {

        Objects.requireNonNull(executor, "executor");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        try {
            server.createContext("/mirror", exchange -> {
                
                try (exchange) {
                    String query = exchange.getRequestURI().getRawQuery();
                    long delayMs;

                    try {
                        delayMs = parseDelayMs(query);
                    } catch (IllegalArgumentException e) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }

                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    byte[] bytes = ("stream-from-" + query).getBytes(StandardCharsets.UTF_8);

                    exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
                    exchange.sendResponseHeaders(200, bytes.length);

                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                }
            });

            server.setExecutor(executor);
            server.start();

            return server;
        } catch (RuntimeException | Error e) {
            server.stop(0);
            throw e;
        }
    }

    private static long parseDelayMs(String query) {

        if (query == null) {
            return 0;
        }

        for (String part : query.split("&")) {
            if (part.startsWith("delayMs=")) {
                long delayMs = Long.parseLong(part.substring("delayMs=".length()));

                if (delayMs < 0 || delayMs > MAX_DELAY_MILLIS) {
                    throw new IllegalArgumentException("Invalid delayMs: " + delayMs);
                }

                return delayMs;
            }
        }

        return 0;
    }

    private static void verifyNoActiveBodyScopes() {

        int activeScopes = ACTIVE_BODY_SCOPES.get();

        if (activeScopes != 0) {
            throw new AssertionError("Active HTTP response body scopes: " + activeScopes);
        }
    }
}
