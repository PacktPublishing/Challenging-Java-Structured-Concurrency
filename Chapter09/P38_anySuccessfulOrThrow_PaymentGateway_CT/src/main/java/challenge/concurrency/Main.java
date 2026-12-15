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

    public record PaymentRequest(String orderId, BigDecimal amount, String currency) {}

    public record ProviderQuote(String provider, BigDecimal fee, String quoteToken) {}

    public record PaymentReceipt(String provider, String transactionId, BigDecimal totalCharged, Instant timestamp) {}

    public static class PaymentRoutingException extends Exception {
        public PaymentRoutingException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static void main(String[] args) throws InterruptedException, PaymentRoutingException {
        
        var request = new PaymentRequest("ORD-" + UUID.randomUUID().toString().substring(0, 8),
                new BigDecimal("149.99"), "EUR");
        List<String> providers = List.of("Stripe-EU", "Adyen-EU", "Braintree-US");

        PaymentReceipt receipt = processCheckout(request, providers);
        logger.info(() -> "Checkout completed: " + receipt);
    }

    public static PaymentReceipt processCheckout(PaymentRequest request, List<String> providers)
            throws InterruptedException, PaymentRoutingException {

        // Race read-only quote/health checks (safe to cancel or discard duplicates)
        ProviderQuote winningQuote = findFastestAvailableProvider(request, providers);

        // Charge ONLY the winning provider (no risk of double-charging)
        return executeCharge(request, winningQuote);
    }

    private static ProviderQuote findFastestAvailableProvider(PaymentRequest request, List<String> providers)
            throws InterruptedException, PaymentRoutingException {

        // StructuredTaskScope<ProviderQuote, ProviderQuote, PaymentRoutingException>
        try (var scope = StructuredTaskScope.open(
                Joiner.<ProviderQuote, PaymentRoutingException>anySuccessfulOrThrow(
                        cause -> new PaymentRoutingException(
                                "No payment provider available to route order " + request.orderId(),
                                cause)))) {

            Map<String, Subtask<ProviderQuote>> subtasks = new LinkedHashMap<>();
            for (String provider : providers) {
                subtasks.put(provider, scope.fork(() -> fetchQuote(provider, request)));
            }

            ProviderQuote winner = scope.join();
           
            subtasks.forEach((provider, subtask) ->
                    logger.info(() -> provider + " quote state: " + subtask.state()));

            return winner;
        }
    }

    private static ProviderQuote fetchQuote(String provider, PaymentRequest request)
            throws InterruptedException {
        logger.info(() -> "Requesting read-only quote from " + provider + " for " + request.orderId());

        // network latency
        long latency = (long) (Math.random() * 1500);
        Thread.sleep(latency);

        if (Math.random() < 0.5) {
            throw new RuntimeException(provider + " quote endpoint returned HTTP 503");
        }

        BigDecimal fee = request.amount().multiply(new BigDecimal("0.015"));
        return new ProviderQuote(provider, fee, "QT-" + UUID.randomUUID().toString().substring(0, 8));
    }

    private static PaymentReceipt executeCharge(PaymentRequest request, ProviderQuote quote) {
        
        BigDecimal total = request.amount().add(quote.fee());
        logger.info(() -> "Charging " + total + " " + request.currency()
                + " via winning provider " + quote.provider() + " using token " + quote.quoteToken());

        return new PaymentReceipt(
                quote.provider(),
                "TX-" + UUID.randomUUID().toString().substring(0, 8),
                total,
                Instant.now());
    }
}
