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

        // make ThreadLocal leakage visible if clear() is omitted
        try (var serverPool = Executors.newFixedThreadPool(1)) {
            serverPool.submit(() -> handleHttpRequest(orderService, "TENANT_A", "CUSTOMER", "Laptop"));
            serverPool.submit(() -> handleHttpRequest(orderService, "TENANT_B", "ADMIN", "Monitor"));
        }
    }

    private static void handleHttpRequest(OrderService service, String tenantId, String role, String item) {
        
        String traceId = UUID.randomUUID().toString().substring(0, 8);
        try {
            // #3: forgetting clear() leaks context to the next request
            RequestContextHolder.set(new RequestContext(traceId, tenantId, role));
            String result = service.placeOrder(item);
            
            logger.info(() -> "[" + traceId + "] Completed: " + result);
        } catch (InterruptedException | ExecutionException e) {
            logger.severe(() -> "[" + traceId + "] Failed: " + e.getMessage());
        } finally {
            RequestContextHolder.clear();
        }
    }
}
