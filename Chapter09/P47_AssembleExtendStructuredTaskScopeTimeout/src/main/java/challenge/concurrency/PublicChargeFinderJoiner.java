package challenge.concurrency;

import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;

public class PublicChargeFinderJoiner
        implements StructuredTaskScope.Joiner<List<PublicECS>, PublicECS, PublicECSException> {

    private static final int DEFAULT_GOLDEN_TIME_MIN = 25;

    private final int goldenTimeMin;
    private final Queue<List<PublicECS>> ecsResults = new ConcurrentLinkedQueue<>();
    private final Queue<Throwable> ecsExceptions = new ConcurrentLinkedQueue<>();
    private volatile boolean timedOut;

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

    @Override
    public PublicECS timeout() throws PublicECSException {
        this.timedOut = true;
        return result();
    }

    private PublicECSException wrappingECSExceptions() {
        
        String message = timedOut
                ? "Timed out while searching for public ECS stations"
                : "Public ECS exception";

        var exceptionWrapper = new PublicECSException(message);
        
        if (timedOut) {
            exceptionWrapper.addSuppressed(new CancelledByTimeoutException());
        }
        
        ecsExceptions.forEach(exceptionWrapper::addSuppressed);
        
        return exceptionWrapper;
    }
}
