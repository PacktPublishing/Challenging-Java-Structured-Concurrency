package challenge.concurrency;

import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;

public class PublicChargeFinderJoiner
        implements StructuredTaskScope.Joiner<List<PublicECS>, PublicECS, PublicECSException> {

    private static final int DEFAULT_GOLDEN_TIME_MIN = 25;

    private final int goldenTimeMin;
    private final Queue<List<PublicECS>> ecsResults = new ConcurrentLinkedQueue<>();
    private final Queue<Throwable> ecsExceptions = new ConcurrentLinkedQueue<>();

    public PublicChargeFinderJoiner() {
        this(DEFAULT_GOLDEN_TIME_MIN);
    }

    public PublicChargeFinderJoiner(int goldenTimeMin) {
        this.goldenTimeMin = goldenTimeMin;
    }

    @Override
    public boolean onComplete(StructuredTaskScope.Subtask<List<PublicECS>> subtask) {
        return switch (subtask.state()) {
            case SUCCESS -> {
                List<PublicECS> publicEcs = subtask.get();
                if (!publicEcs.isEmpty()) {
                    ecsResults.add(publicEcs);
                    yield publicEcs.stream()
                    .anyMatch(ecs -> ecs.availableInMin() < goldenTimeMin);
                }
                yield false;
            }
            case FAILED -> {
                ecsExceptions.add(subtask.exception());
                yield false;
            }
            case UNAVAILABLE ->
                throw new IllegalStateException("Subtask is still running");
        };
    }

    @Override
    public PublicECS result() throws PublicECSException {
        return ecsResults.stream()
                .flatMap(List::stream)
                .min(Comparator.comparingInt(PublicECS::availableInMin)
                        .thenComparingInt(PublicECS::distanceKm))
                .orElseThrow(this::wrappingECSExceptions);
    }

    private PublicECSException wrappingECSExceptions() {
        String message = ecsExceptions.isEmpty()
                ? "No public ECS stations found near client location"
                : "Failed to find an available public ECS";

        var exceptionWrapper = new PublicECSException(message);
        ecsExceptions.forEach(exceptionWrapper::addSuppressed);
        return exceptionWrapper;
    }

    @Override
    public PublicECS timeout() throws PublicECSException {
        return result();
    }
}
