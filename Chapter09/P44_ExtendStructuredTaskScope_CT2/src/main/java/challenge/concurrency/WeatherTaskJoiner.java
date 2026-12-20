package challenge.concurrency;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;
import java.util.logging.Logger;

public class WeatherTaskJoiner
        implements StructuredTaskScope.Joiner<Double, Double, RuntimeException> {

    private static final Logger logger = Logger.getLogger(WeatherTaskJoiner.class.getName());

    private final Queue<Double> temperatures = new ConcurrentLinkedQueue<>();

    @Override
    public boolean onComplete(StructuredTaskScope.Subtask<Double> subtask) {

        switch (subtask.state()) {
            case SUCCESS ->
                temperatures.add(subtask.get());
            case FAILED, UNAVAILABLE -> {
                // ignore failed subtasks and compute average from available results
            }
        }

        return false;
    }

    @Override
    public Double result() {

        logger.info(() -> "Results: " + temperatures);

        return temperatures.stream()
                .mapToDouble(Double::doubleValue)
                .average()
                .orElse(0.0d);
    }

    @Override
    public Double timeout() {
        return result();
    }
}
