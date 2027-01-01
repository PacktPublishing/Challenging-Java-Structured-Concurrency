package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    record RequestContext(String traceId, String currency) {}
    private static final ScopedValue<RequestContext> CONTEXT = ScopedValue.newInstance();

    // domain models for heterogeneous subtasks
    record FlightOffer(String airline, double price) {}
    record HotelOffer(String hotelName, double pricePerNight) {}
    record WeatherForecast(String summary, int tempCelsius) {}
    record DestinationPackage(String city, FlightOffer flight, HotelOffer hotel, WeatherForecast weather) {}

    public static void main(String[] args) {
        
        var requestContext = new RequestContext("TRACE-9842", "EUR");
        List<String> destinations = List.of("Bucharest", "Tokyo", "Lisbon", "Reykjavik", "Seoul");

        List<DestinationPackage> packages = buildTripPackages(destinations, requestContext);

        logger.info("");
        packages.forEach(pkg -> logger.info(() -> "Assembled package: " + pkg));
    }

    // mapConcurrent() bounds homogeneous destination fan-out (max 3 in flight)
    private static List<DestinationPackage> buildTripPackages(List<String> cities, RequestContext ctx) {
        
        return cities.stream()
                .gather(mapConcurrent(3, city ->
                        // we bind ScopedValue here for each destination's scope
                        ScopedValue.where(CONTEXT, ctx)
                                .call(() -> fetchDestinationPackage(city))))
                .toList();
    }

    // STS automatically inherits CONTEXT
    private static DestinationPackage fetchDestinationPackage(String city) {
        
        logger.info(() -> String.format("[%s] Fetching package for %s on %s",
                CONTEXT.get().traceId(), city, Thread.currentThread()));

        try (var scope = StructuredTaskScope.open(Joiner.allSuccessfulOrThrow())) {
            
            Subtask<FlightOffer> flightTask = scope.fork(() -> fetchFlight(city));
            Subtask<HotelOffer> hotelTask = scope.fork(() -> fetchHotel(city));
            Subtask<WeatherForecast> weatherTask = scope.fork(() -> fetchWeather(city));

            scope.join();

            return new DestinationPackage(city, flightTask.get(), hotelTask.get(), weatherTask.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while building package for " + city, e);
        } catch (ExecutionException e) {
            throw new RuntimeException("Failed to fetch package for " + city, e.getCause());
        }
    }
    
    private static FlightOffer fetchFlight(String city) throws InterruptedException {
        
        simulateNetworkLatency(300, 700);
        
        RequestContext ctx = CONTEXT.get();
        
        logger.info(() -> String.format("[%s]   -> Flight API (%s) in %s on %s",
                ctx.traceId(), city, ctx.currency(), Thread.currentThread()));
        
        return new FlightOffer("SkyLine Air", 420.00);
    }

    private static HotelOffer fetchHotel(String city) throws InterruptedException {
        
        simulateNetworkLatency(200, 600);
        
        RequestContext ctx = CONTEXT.get();
        
        logger.info(() -> String.format("[%s]   -> Hotel API (%s) in %s on %s",
                ctx.traceId(), city, ctx.currency(), Thread.currentThread()));
        
        return new HotelOffer("Grand Central Hotel", 145.00);
    }

    private static WeatherForecast fetchWeather(String city) throws InterruptedException {
        
        simulateNetworkLatency(100, 400);
        
        RequestContext ctx = CONTEXT.get();
        
        logger.info(() -> String.format("[%s]   -> Weather API (%s) on %s",
                ctx.traceId(), city, Thread.currentThread()));
        
        return new WeatherForecast("Clear skies", 22);
    }

    private static void simulateNetworkLatency(int minMs, int maxMs) throws InterruptedException {
        Thread.sleep(Duration.ofMillis(ThreadLocalRandom.current().nextInt(minMs, maxMs)));
    }
}
