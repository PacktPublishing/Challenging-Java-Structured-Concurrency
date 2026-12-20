package challenge.concurrency;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.atomic.AtomicInteger;

public final class SensorTaskJoiner
        extends BackpressureTaskJoiner<String, List<String>> {

    private static final int DEFAULT_MAX_FAILURES = 5;

    private final int maxFailures;
    private final AtomicInteger failureCount = new AtomicInteger();

    private final Queue<String> results = new ConcurrentLinkedQueue<>();
    private final Queue<Throwable> exceptions = new ConcurrentLinkedQueue<>();

    public SensorTaskJoiner() {
        this(10, DEFAULT_MAX_FAILURES);
    }

    public SensorTaskJoiner(int maxConcurrency, int maxFailures) {

        super("SensorReader", maxConcurrency);

        if (maxFailures <= 0) {
            throw new IllegalArgumentException("maxFailures must be positive");
        }

        this.maxFailures = maxFailures;
    }

    @Override
    protected boolean handleCompletion(StructuredTaskScope.Subtask<String> subtask) {

        return switch (subtask.state()) {
            case SUCCESS -> {
                results.add(subtask.get());

                yield false;
            }
            case FAILED -> {
                exceptions.add(subtask.exception());

                yield failureCount.incrementAndGet() >= maxFailures;
            }
            case UNAVAILABLE ->
                throw new IllegalStateException("Subtask has not completed");
        };
    }

    @Override
    public List<String> result() {
        return List.copyOf(results);
    }

    @Override
    public List<String> timeout() {
        markCancelled();
        return result();
    }

    public List<Throwable> exceptions() {
        return List.copyOf(exceptions);
    }

    public int getFailureCount() {
        return failureCount.get();
    }

    public int getMaxFailures() {
        return maxFailures;
    }
}
