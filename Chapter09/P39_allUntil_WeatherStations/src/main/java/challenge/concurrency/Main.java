package challenge.concurrency;

import java.util.List;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
         System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        List<Integer> temps = weatherStationTemps();

        logger.info(temps.toString());
    }

    public static List<Integer> weatherStationTemps() throws InterruptedException {

        try (var scope = open(Joiner.<Integer>allUntil(_ -> false))) {

            scope.fork(() -> weatherStationNorth());
            scope.fork(() -> weatherStationSouth());
            scope.fork(() -> weatherStationEast());
            scope.fork(() -> weatherStationWest());

            // Join subtasks and return all of them in fork order; no exceptions are propagated
            List<Subtask<Integer>> subtasks = scope.join();

            // All subtasks have completed successfully or exceptionally
            return subtasks.stream()
                    .map(subtask -> switch (subtask.state()) {
                        case SUCCESS -> subtask.get();
                        case FAILED -> {
                            if (subtask.exception() instanceof TemperatureException) {
                                yield avgAnnualTemperature();
                            } else {
                                throw new RuntimeException(subtask.exception());
                            }
                        }
                        case UNAVAILABLE -> throw new IllegalStateException("Subtask unavailable");
                    })
                    .toList();
        }
    }

    public static int weatherStationNorth() {

        if (Math.random() < 0.5d) { throw new TemperatureException("North weather station exception"); }

        return ThreadLocalRandom.current().nextInt(20, 35);
    }

    public static int weatherStationSouth() {

        if (Math.random() < 0.5d) { throw new TemperatureException("South weather station exception"); }

        return ThreadLocalRandom.current().nextInt(25, 38);
    }

    public static int weatherStationWest() {

        if (Math.random() < 0.5d) { throw new TemperatureException("West weather station exception"); }

        return ThreadLocalRandom.current().nextInt(17, 32);
    }

    public static int weatherStationEast() {

        if (Math.random() < 0.5d) { throw new TemperatureException("East weather station exception"); }

        return ThreadLocalRandom.current().nextInt(27, 36);
    }

    // local service
    public static int avgAnnualTemperature() {
        return 25;
    }
}
