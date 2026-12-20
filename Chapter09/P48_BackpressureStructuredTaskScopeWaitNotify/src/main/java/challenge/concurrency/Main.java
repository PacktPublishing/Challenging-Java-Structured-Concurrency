package challenge.concurrency;

import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static final int SENSORS = 10_000;

    private static String readSensor(int id) throws InterruptedException {

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Thread.sleep(rnd.nextInt(20)); // simulate network latency

        // simulate occasional sensor failures (~0.04% failure rate so most runs complete or abort late)
        if (rnd.nextInt(2_500) == 0) {
            throw new RuntimeException("Sensor #" + id + " failed to respond");
        }

        double temp = rnd.nextDouble(-20, 45);
        return String.format("Sensor-%05d: %.1f°C", id, temp);
    }

    public static void main(String[] args) throws InterruptedException {

        var joiner = new SensorTaskJoiner(10, 5);

        List<String> readings;

        try (var scope = StructuredTaskScope.open(joiner)) {

            joiner.bindScope(scope);

            for (int i = 0; i < SENSORS; i++) {
                if (scope.isCancelled()) {
                    break;
                }

                int sensorId = i;
                joiner.fork(() -> readSensor(sensorId)); // NOT scope.fork(...) !!!
            }

            readings = scope.join();
        }

        logger.info(() -> String.format(
                "Collected %,d readings (failures: %d, exceptions: %d, throttled tasks: %,d)",
                readings.size(), joiner.getFailureCount(),
                joiner.exceptions().size(), joiner.getBackpressureEvents()));
    }
}
