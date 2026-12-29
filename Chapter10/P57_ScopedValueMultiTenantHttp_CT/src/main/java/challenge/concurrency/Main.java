package challenge.concurrency;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {

        OrderService orderService = new OrderService();

        // even on a reused single-thread pool, ScopedValue unbinds automatically on scope exit
        try (var serverPool = Executors.newFixedThreadPool(1)) {
            serverPool.submit(() -> handleHttpRequest(orderService, "TENANT_A", "CUSTOMER", "Laptop"));
            serverPool.submit(() -> handleHttpRequest(orderService, "TENANT_B", "ADMIN", "Monitor"));
        }
    }

    private static void handleHttpRequest(OrderService service, String tenantId, String role, String item) {

        String traceId = UUID.randomUUID().toString().substring(0, 8);
        try {
            // unbind when callWithContext() exits
            String result = RequestContextHolder.callWithContext(
                    new RequestContext(traceId, tenantId, role),
                    () -> service.placeOrder(item)
            );

            logger.info(() -> "[" + traceId + "] Completed: " + result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.severe(() -> "[" + traceId + "] Interrupted: " + e.getMessage());
        } catch (ExecutionException e) {
            logger.severe(() -> "[" + traceId + "] Failed: " + e.getCause().getMessage());
        } catch (Exception e) {
            logger.severe(() -> "[" + traceId + "] Unexpected error: " + e.getMessage());
        }
    }
}
