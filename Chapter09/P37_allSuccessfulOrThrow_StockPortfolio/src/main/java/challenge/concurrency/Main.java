package challenge.concurrency;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty(
                "java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s%6$s%n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {
        
        logger.info("--- Call for valid tickers ---");
        List<String> validTickers = List.of("AAPL", "MSFT", "GOOGL", "NVDA");              
        BigDecimal totalValue = calculatePortfolioValue(validTickers);
        logger.info(() -> "Total portfolio value: $" + totalValue);
      
        logger.info("\n\n--- Call for invalid tickers ---");
        List<String> invalidTickers = List.of("AAPL", "UNKNOWN", "NVDA");
        try {
            calculatePortfolioValue(invalidTickers);
        } catch (PortfolioException e) {
            logger.severe(() -> "Caught domain exception: " + e.getMessage() 
                    + " | Root cause: " + e.getCause());
        }
    }

    public static BigDecimal calculatePortfolioValue(List<String> tickers) throws InterruptedException {
        // StructuredTaskScope<StockQuote, List<StockQuote>, PortfolioException>
        try (var scope = StructuredTaskScope.open(
                Joiner.<StockQuote, PortfolioException>allSuccessfulOrThrow(cause -> {
                    logger.severe(() -> "Failed to fetch stock quote: " + cause.getMessage());
                    return new PortfolioException("Unable to compute portfolio value", cause);
                }))) {

            for (String ticker : tickers) {
                scope.fork(() -> StockService.fetchQuote(ticker));
            }

            List<StockQuote> quotes = scope.join();

            return quotes.stream()
                    .map(StockQuote::price)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    public record StockQuote(String ticker, BigDecimal price) {}

    public static class PortfolioException extends RuntimeException {
        public PortfolioException(String message) {
            super(message);
        }

        public PortfolioException(String message, Throwable cause) {
            super(message, cause);
        }
    }
    
    static class StockService {

        private static final Map<String, BigDecimal> PRICES = Map.of(
                "AAPL", new BigDecimal("228.50"), "MSFT", new BigDecimal("442.10"),
                "GOOGL", new BigDecimal("185.75"), "NVDA", new BigDecimal("138.90")
        );

        static StockQuote fetchQuote(String ticker) throws InterruptedException {
            
            // network latency
            Thread.sleep(ThreadLocalRandom.current().nextInt(50, 200));

            BigDecimal price = PRICES.get(ticker);
            if (price == null) {
                throw new IllegalArgumentException("Unknown ticker symbol: " + ticker);
            }

            logger.info(() -> "Fetched " + ticker + ": $" + price);
            
            return new StockQuote(ticker, price);
        }
    }
}