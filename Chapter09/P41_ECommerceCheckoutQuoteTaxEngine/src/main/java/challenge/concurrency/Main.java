package challenge.concurrency;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
  
    record CartItem(String sku, String name, BigDecimal basePrice) {}

    sealed interface QuoteComponent permits ShippingQuote, TaxQuote {}
    record ShippingQuote(String carrier, BigDecimal cost) implements QuoteComponent {}
    record TaxQuote(String provider, BigDecimal taxAmount) implements QuoteComponent {}

    record PricedLineItem(CartItem item, ShippingQuote shipping, TaxQuote tax, BigDecimal total) {}
    record CheckoutSummary(List<PricedLineItem> availableItems, List<CartItem> unavailableItems) {}

    public static void main(String[] args) throws InterruptedException {

        List<CartItem> cart = List.of(
                new CartItem("SKU-101", "Mechanical Keyboard", new BigDecimal("120.00")),
                new CartItem("SKU-102", "27-inch 4K Monitor", new BigDecimal("350.00")),
                new CartItem("SKU-103", "USB-C Docking Station", new BigDecimal("85.00")),
                new CartItem("SKU-104", "Ergonomic Mouse", new BigDecimal("60.00")),
                new CartItem("SKU-105", "USB Disk KM", new BigDecimal("80.00"))
        );

        CheckoutSummary summary = quoteCart(cart, Duration.ofMillis(500));

        logger.info("::: Checkout summary done :::");
        
        summary.availableItems().forEach(line -> logger.info(() ->
                line.item().sku() + " (" + line.item().name() + ") -> Total: $" + line.total()
                + " [Shipping: " + line.shipping().carrier() + " $" + line.shipping().cost()
                + ", Tax: " + line.tax().provider() + " $" + line.tax().taxAmount() + "]"));

        if (!summary.unavailableItems().isEmpty()) {
            logger.warning(() -> "Unavailable items (retry/remove): "
                    + summary.unavailableItems().stream().map(CartItem::sku).toList());
        }
    }

    // Cart quoting with SLA (allUntil and withTimeout)
    private static CheckoutSummary quoteCart(List<CartItem> cart, Duration slaTimeout)
            throws InterruptedException {

        try (var scope = open(
                Joiner.<PricedLineItem>allUntil(_ -> false),
                cf -> cf.withName("checkout-quote-scope")
                        .withThreadFactory(Thread.ofVirtual().name("cart-item-", 0).factory())
                        .withTimeout(slaTimeout))) {

            for (CartItem item : cart) {
                scope.fork(() -> priceLineItem(item));
            }

            List<Subtask<PricedLineItem>> tasks = scope.join();

            List<PricedLineItem> available = tasks.stream()
                    .filter(task -> task.state() == SUCCESS)
                    .map(Subtask::get)
                    .toList();

            // collect failed items
            List<CartItem> unavailable = new ArrayList<>();
            for (int i = 0; i < cart.size(); i++) {
                if (tasks.get(i).state() != SUCCESS) {
                    unavailable.add(cart.get(i));
                }
            }

            return new CheckoutSummary(available, List.copyOf(unavailable));
        }
    }

    // Shipping and Tax quote
    private static PricedLineItem priceLineItem(CartItem item) throws InterruptedException {

        try (var scope = open(
                Joiner.<QuoteComponent>allSuccessfulOrThrow(),
                cf -> cf.withName("price-" + item.sku())
                        .withThreadFactory(Thread.ofVirtual()
                                .name("price-" + item.sku() + "-", 0).factory()))) {

            scope.fork(() -> fetchFastest(
                    "shipping-hedge-" + item.sku(),
                    "ship-" + item.sku() + "-",
                    List.of(
                            () -> queryCarrier("DHL", item, new BigDecimal("12.50")),
                            () -> queryCarrier("FedEx", item, new BigDecimal("14.00"))
                    )));

            scope.fork(() -> fetchFastest(
                    "tax-hedge-" + item.sku(),
                    "tax-" + item.sku() + "-",
                    List.of(
                            () -> queryTaxEngine("Avalara", item),
                            () -> queryTaxEngine("Vertex", item)
                    )));

            List<QuoteComponent> components = scope.join();

            ShippingQuote shipping = null;
            TaxQuote tax = null;
            for (QuoteComponent component : components) {
                switch (component) {
                    case ShippingQuote s -> shipping = s;
                    case TaxQuote t -> tax = t;
                }
            }

            BigDecimal total = item.basePrice().add(shipping.cost()).add(tax.taxAmount());
            
            return new PricedLineItem(item, shipping, tax, total);

        } catch (ExecutionException e) {
            logger.warning(() -> "Unable to price " + item.sku()
                    + ": " + e.getCause().getMessage() + " [" + Thread.currentThread() + "]");
            throw new RuntimeException("Pricing failed for " + item.sku(), e.getCause());
        }
    }

    // Hedged request
    private static <T> T fetchFastest(String scopeName, String threadPrefix,
            List<Callable<T>> providers) throws InterruptedException {

        try (var scope = open(
                Joiner.<T>anySuccessfulOrThrow(),
                cf -> cf.withName(scopeName)
                        .withThreadFactory(Thread.ofVirtual()
                                .name(threadPrefix, 0).factory()))) {

            for (Callable<T> provider : providers) {
                scope.fork(provider);
            }

            return scope.join();

        } catch (ExecutionException e) {
            throw new RuntimeException("All providers failed for " + scopeName, e.getCause());
        }
    }
   
    private static ShippingQuote queryCarrier(String carrier, CartItem item, BigDecimal rate)
            throws InterruptedException {

        Thread.sleep((long) (50 + Math.random() * 150));
        
        if (Math.random() < 0.30d) {
            throw new RuntimeException(carrier + " API timeout for " + item.sku());
        }

        logger.info(() -> carrier + " quoted $" + rate + " for " + item.sku()
                + " by " + Thread.currentThread());
        
        return new ShippingQuote(carrier, rate);
    }

    private static TaxQuote queryTaxEngine(String engine, CartItem item)
            throws InterruptedException {

        Thread.sleep((long) (50 + Math.random() * 150));

        if (Math.random() < 0.30d) {
            throw new RuntimeException(engine + " service unavailable for " + item.sku());
        }

        BigDecimal tax = item.basePrice()
                .multiply(new BigDecimal("0.19"))
                .setScale(2, RoundingMode.HALF_UP);

        logger.info(() -> engine + " calculated $" + tax + " tax for " + item.sku()
                + " by " + Thread.currentThread());
        
        return new TaxQuote(engine, tax);
    }
}
