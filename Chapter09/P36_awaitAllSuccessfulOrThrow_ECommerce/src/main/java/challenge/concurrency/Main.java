package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        OrderRequest request = new OrderRequest(
                "ORD-2026-884", "user_42", "192.168.1.50",
                List.of("SKU-LAPTOP-01", "SKU-MOUSE-02"),
                "tok_visa_4242");

        try {
            OrderReceipt receipt = checkout(request);
            logger.info(() -> "Checkout succeeded: " + receipt);
        } catch (CheckoutException e) {
            logger.severe(() -> "Handled domain error: " + e.getMessage());
            logger.severe(() -> "Root cause: " + e.getCause());
        }
    }
    
    public static OrderReceipt checkout(OrderRequest request) throws InterruptedException, CheckoutException {
        
        // StructuredTaskScope<Object, Void, CheckoutException>
        try (var scope = StructuredTaskScope.open(
                Joiner.awaitAllSuccessfulOrThrow(cause -> {
                    logger.severe(() -> "Checkout failed for order " 
                            + request.orderId() + ": " + cause.getMessage());

                    // map specific subtasks to failures
                    return switch (cause) {
                        case OutOfStockException e ->
                            new CheckoutException("Item unavailable: " + e.itemSku(), e);
                        case FraudDetectedException e ->
                            new CheckoutException("Order flagged by security", e);
                        case PaymentDeclinedException e ->
                            new CheckoutException("Payment method declined", e);
                        default ->
                            new CheckoutException("Checkout failed due to a system error", cause);
                    };
                }))) {
            
            Subtask<InventoryLock> inventoryTask 
                    = scope.fork(() -> InventoryService.reserve(request.items()));
            Subtask<RiskScore> fraudTask 
                    = scope.fork(() -> FraudService.evaluate(request.user(), request.ip()));
            Subtask<PaymentAuth> paymentTask 
                    = scope.fork(() -> PaymentGateway.authorize(request.paymentDetails()));
           
            scope.join();

            return new OrderReceipt(request.orderId(), inventoryTask.get(),
                    fraudTask.get(), paymentTask.get());
        }
    }

    public record OrderRequest(String orderId, String user, String ip,
            List<String> items, String paymentDetails) {}

    public record InventoryLock(String reservationId, List<String> reservedSkus) {}

    public record RiskScore(int score, String status) {}

    public record PaymentAuth(String transactionId, String status) {}

    public record OrderReceipt(String orderId, InventoryLock inventory,
            RiskScore fraudCheck, PaymentAuth payment) {}

    public static class CheckoutException extends Exception {

        public CheckoutException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class OutOfStockException extends Exception {

        private final String itemSku;

        public OutOfStockException(String itemSku) {
            super("Out of stock: " + itemSku);
            this.itemSku = itemSku;
        }

        public String itemSku() {
            return itemSku;
        }
    }

    public static class FraudDetectedException extends Exception {

        public FraudDetectedException(String message) {
            super(message);
        }
    }

    public static class PaymentDeclinedException extends Exception {

        public PaymentDeclinedException(String message) {
            super(message);
        }
    }

    static class InventoryService {

        static InventoryLock reserve(List<String> items) throws InterruptedException, OutOfStockException {
            
            Thread.sleep(Duration.ofMillis(120));
            
            // Uncomment to test OutOfStockException mapping
            // throw new OutOfStockException(items.getFirst());
            
            return new InventoryLock("RES-991", items);
        }
    }

    static class FraudService {

        static RiskScore evaluate(String user, String ip) throws InterruptedException, FraudDetectedException {
            
            Thread.sleep(Duration.ofMillis(80));
            
            // Uncomment to test FraudDetectedException mapping and fast cancellation
            // throw new FraudDetectedException("Suspicious IP: " + ip);
            
            return new RiskScore(12, "APPROVED");
        }
    }

    static class PaymentGateway {

        static PaymentAuth authorize(String paymentDetails) throws InterruptedException, PaymentDeclinedException {
            
            Thread.sleep(Duration.ofMillis(200));
            
            // Uncomment to test PaymentDeclinedException mapping
            // throw new PaymentDeclinedException("Insufficient funds for " + paymentDetails);
            
            return new PaymentAuth("TXN-55410", "AUTHORIZED");
        }
    }
}
