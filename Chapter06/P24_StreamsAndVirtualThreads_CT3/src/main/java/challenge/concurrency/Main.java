package challenge.concurrency;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import static java.util.concurrent.Future.State.SUCCESS;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public record FlightOffer(String provider, String flightNumber, BigDecimal priceEur) {}

    public interface FlightProvider {
        String name();
        List<FlightOffer> search(String origin, String destination) throws Exception;
    }

    public static void main(String[] args) throws InterruptedException {
        
        List<FlightProvider> providers = List.of(
                new FastProvider("SkyDeals", 300, List.of(
                        new FlightOffer("SkyDeals", "RO-391", new BigDecimal("149.99")),
                        new FlightOffer("SkyDeals", "RO-395", new BigDecimal("189.50"))
                )),
                new FastProvider("EuroFly", 450, List.of(
                        new FlightOffer("EuroFly", "W6-3001", new BigDecimal("89.00")),
                        new FlightOffer("EuroFly", "W6-3005", new BigDecimal("129.00"))
                )),
                new FailingProvider("BrokenAir"),            // fails -> FAILED
                new FastProvider("SlowWings", 4000, List.of( // 4s > 2s timeout -> CANCELLED
                        new FlightOffer("SlowWings", "BA-885", new BigDecimal("75.00"))
                ))
        );

        List<FlightOffer> topOffers = findCheapestFlights("OTP", "LHR", providers, 3);
        logger.info(() -> "Top 3 cheapest flights (OTP -> LHR): " + topOffers);
    }

    public static List<FlightOffer> findCheapestFlights(
            String origin, String destination, List<FlightProvider> providers, int limit)
            throws InterruptedException {

        // Convert providers into Callable tasks via Stream
        List<Callable<List<FlightOffer>>> tasks = providers.stream()
                .<Callable<List<FlightOffer>>>map(p -> () -> p.search(origin, destination))
                .toList();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            // Query all providers concurrently (2s SLA)
            List<Future<List<FlightOffer>>> futures = executor.invokeAll(tasks, 2, TimeUnit.SECONDS);

            // Log non-SUCCESS states, then flatten, sort by price, and pick the top N
            return futures.stream()
                    .peek(f -> {
                        if (f.state() == Future.State.FAILED) {
                            logger.warning(() -> "Provider failed: " + f.exceptionNow().getMessage());
                        } else if (f.state() == Future.State.CANCELLED) {
                            logger.warning("Provider timed out and was cancelled");
                        }
                    })
                    .filter(f -> f.state() == SUCCESS)
                    .flatMap(f -> f.resultNow().stream())
                    .sorted(Comparator.comparing(FlightOffer::priceEur))
                    .limit(limit)
                    .toList();
        }
    }

    record FastProvider(String name, long delayMs, List<FlightOffer> offers) implements FlightProvider {
        
        @Override
        public List<FlightOffer> search(String origin, String destination) throws InterruptedException {
            Thread.sleep(Duration.ofMillis(delayMs));
            return offers;
        }
    }

    record FailingProvider(String name) implements FlightProvider {
        
        @Override
        public List<FlightOffer> search(String origin, String destination) {
            throw new RuntimeException(name + " API returned HTTP 503 Service Unavailable");
        }
    }
}
