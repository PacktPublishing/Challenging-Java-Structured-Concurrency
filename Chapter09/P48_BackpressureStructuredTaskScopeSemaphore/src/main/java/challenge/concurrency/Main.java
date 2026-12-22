package challenge.concurrency;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.IntStream;

public final class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int SAMPLE_LIMIT = 5;

    public static void main(String[] args) {

        List<Integer> sensorIds = IntStream.rangeClosed(1, 10_000).boxed().toList();
        int maxConcurrentRequests = 10;
        int maxAllowedFailures = 5;
        Duration batchTimeout = Duration.ofSeconds(30);

        Instant start = Instant.now();
        try {
            SensorAggregator.AggregationResult result = SensorAggregator.collectTemperatures(
                    sensorIds, maxConcurrentRequests, maxAllowedFailures, batchTimeout);

            long elapsedMs = Duration.between(start, Instant.now()).toMillis();

            logger.info(() -> String.format("Elapsed: %d ms", elapsedMs));
            logger.info(() -> String.format("Status: %s", result.status()));
            logger.info(() -> String.format("Readings: %d/%d",
                    result.readings().size(), result.totalSensors()));
            logger.info(() -> String.format("Failures: %d", result.failureCount()));

            if (!result.readings().isEmpty()) {
                
                double average = result.readings().stream()
                        .mapToDouble(SensorAggregator.SensorReading::celsius)
                        .average().orElseThrow();                
                logger.info(() -> String.format("Average: %.2f C", average));

                int displayed = Math.min(SAMPLE_LIMIT, result.readings().size());
                logger.info(() -> String.format("Sample readings (showing %d of %d collected):",
                        displayed, result.readings().size()));

                result.readings().stream().limit(SAMPLE_LIMIT).forEach(r ->
                        logger.info(() -> String.format("Sensor #%d: %.2f C", r.sensorId(), r.celsius())));
            }
            if (result.abortedEarly()) {
                logger.warning(() -> "Batch aborted: " + result.status() + "; partial readings are available.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.severe("Polling interrupted");
        }
    }
}
