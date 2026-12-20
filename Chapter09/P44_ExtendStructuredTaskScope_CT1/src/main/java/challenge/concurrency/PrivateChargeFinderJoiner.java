package challenge.concurrency;

import java.util.Comparator;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.FAILED;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.UNAVAILABLE;

public class PrivateChargeFinderJoiner
        implements StructuredTaskScope.Joiner<PrivateECS, PrivateECS, PrivateECSException> {

    private final Queue<PrivateECS> ecsResults = new ConcurrentLinkedQueue<>();
    private final Queue<Throwable> ecsExceptions = new ConcurrentLinkedQueue<>();

    @Override
    public boolean onComplete(StructuredTaskScope.Subtask<PrivateECS> subtask) {

        switch (subtask.state()) {
            case SUCCESS ->
                ecsResults.add(subtask.get());
            case FAILED ->
                ecsExceptions.add(subtask.exception());
            case UNAVAILABLE -> {
                throw new IllegalStateException("Subtask may still running ...");
            }
        }

        return false;
    }

    @Override
    public PrivateECS result() throws PrivateECSException {

        return ecsResults.stream()
                .min(Comparator.comparingDouble(PrivateECS::pricePerMin)
                        .thenComparingInt(PrivateECS::distanceKm))
                .orElseThrow(this::wrappingECSExceptions);
    }

    @Override
    public PrivateECS timeout() throws PrivateECSException {
        return result();
    }

    private PrivateECSException wrappingECSExceptions() {

        PrivateECSException exceptionWrapper
                = new PrivateECSException("Private ECS exception");
        ecsExceptions.forEach(exceptionWrapper::addSuppressed);

        return exceptionWrapper;
    }
}
