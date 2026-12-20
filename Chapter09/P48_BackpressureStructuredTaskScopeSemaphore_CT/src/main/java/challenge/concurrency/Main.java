package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final int SENSORS = 10_000;
    private static final int MAX_CONCURRENCY = 10;
    private static final int MAX_FAILURES = 5;
    private static final Duration OVERALL_TIMEOUT = Duration.ofSeconds(15);

    private static String fetchSensorReading(int sensorId) throws InterruptedException {

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Thread.sleep(Duration.ofMillis(rnd.nextInt(10, 60))); // simulated network I/O

        if (rnd.nextInt(1_000) < 2) { // ~0.2% simulated failure rate
            throw new RuntimeException("Sensor #" + sensorId + " failed to respond");
        }

        double temperature = rnd.nextDouble(-20.0, 45.0);

        return String.format("Sensor-%05d: %.1f°C", sensorId, temperature);
    }

    public static void main(String[] args) throws InterruptedException {

        var joiner = new SensorTaskJoiner(MAX_CONCURRENCY, MAX_FAILURES);
        List<String> readings = readSensors(SENSORS, joiner);

        logger.info(() -> String.format(
                "Collected %,d readings (failures: %d, exceptions: %d, throttled tasks: %,d)",
                readings.size(), joiner.getFailureCount(),
                joiner.exceptions().size(), joiner.getBackpressureEvents()));
    }

    public static List<String> readSensors(int totalSensors, SensorTaskJoiner joiner)
            throws InterruptedException {

        if (totalSensors < 0) {
            throw new IllegalArgumentException("totalSensors cannot be negative");
        }

        Objects.requireNonNull(joiner, "joiner");

        try (var scope = StructuredTaskScope.open(joiner,
                cf -> cf.withTimeout(OVERALL_TIMEOUT))) {

            joiner.bindScope(scope);

            for (int i = 0; i < totalSensors; i++) {
                if (scope.isCancelled() || joiner.isCancellationRequested()) {
                    break;
                }

                int sensorId = i;
                joiner.fork(() -> fetchSensorReading(sensorId)); // NOT scope.fork() !!!
            }

            return scope.join();
        }
    }
}
