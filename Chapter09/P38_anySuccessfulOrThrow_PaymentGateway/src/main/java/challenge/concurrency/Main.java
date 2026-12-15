package challenge.concurrency;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

    public record PaymentRequest(String idempotencyKey, BigDecimal amount, String currency) {}

    public record PaymentReceipt(String provider, String transactionId, Instant timestamp) {}

    public static class PaymentGatewayException extends Exception {
        public PaymentGatewayException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static void main(String[] args) throws InterruptedException, PaymentGatewayException {
        
        var request = new PaymentRequest(UUID.randomUUID().toString(), new BigDecimal("149.99"), "EUR");
        List<String> providers = List.of("Stripe-EU", "Adyen-EU", "Braintree-US");

        PaymentReceipt receipt = authorizePayment(request, providers);
        logger.info(() -> "Checkout succeeded via: " + receipt);
    }

    public static PaymentReceipt authorizePayment(PaymentRequest request, List<String> providers)
            throws InterruptedException, PaymentGatewayException {

        // StructuredTaskScope<PaymentReceipt, PaymentReceipt, PaymentGatewayException>
        try (var scope = StructuredTaskScope.open(
                Joiner.<PaymentReceipt, PaymentGatewayException>anySuccessfulOrThrow(
                        cause -> new PaymentGatewayException(
                                "All payment providers failed for idempotencyKey=" + request.idempotencyKey(),
                                cause)))) {

            Map<String, Subtask<PaymentReceipt>> subtasks = new LinkedHashMap<>();
            for (String provider : providers) {
                subtasks.put(provider, scope.fork(() -> callProvider(provider, request)));
            }

            PaymentReceipt winner = scope.join();
            
            subtasks.forEach((provider, subtask) ->
                    logger.info(() -> provider + " state: " + subtask.state()));

            return winner;
        }
    }

    private static PaymentReceipt callProvider(String provider, PaymentRequest request)
            throws InterruptedException {
        
        logger.info(() -> "Sending authorization request to " + provider
                + " [key=" + request.idempotencyKey() + "]");

        // network latency (up to 1.5s) and occasional 503 errors
        long latency = (long) (Math.random() * 1500);
        Thread.sleep(latency);

        if (Math.random() < 0.5) {
            throw new RuntimeException(provider + " returned HTTP 503 Service Unavailable");
        }

        return new PaymentReceipt(
                provider,
                "TX-" + UUID.randomUUID().toString().substring(0, 8),
                Instant.now());
    }
}
