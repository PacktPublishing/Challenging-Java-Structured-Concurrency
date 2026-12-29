package challenge.concurrency;

import static java.util.Objects.nonNull;
import static java.util.Objects.requireNonNullElse;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;

public class ChargeFinderJoiner
        implements StructuredTaskScope.Joiner<Charger, Charger, ECSException> {

    private volatile RuntimeException unexpectedError;
    private volatile PrivateECS privateECS;
    private volatile PublicECS publicECS;
    private final Queue<Throwable> ecsExceptions = new ConcurrentLinkedQueue<>();

    @Override
    public boolean onComplete(StructuredTaskScope.Subtask<Charger> subtask) {

        switch (subtask.state()) {
            case SUCCESS -> {
                switch (subtask.get()) {
                    case PrivateECS precs ->
                        this.privateECS = precs;
                    case PublicECS puecs ->
                        this.publicECS = puecs;
                    case ECS ecs ->
                        throw new IllegalStateException("Unexpected ECS result: " + ecs);
                }
            }
            case FAILED -> {
                Throwable ex = subtask.exception();
                if (ex instanceof RuntimeException re
                        && !(ex instanceof PrivateECSException)
                        && !(ex instanceof PublicECSException)) {
                    
                    this.unexpectedError = re;
                    return true; // cancel sibling subtasks 
                }
                
                ecsExceptions.add(ex);
            }
            case UNAVAILABLE ->
                throw new IllegalStateException("Subtask may still be running ...");
        }

        return false;
    }

    @Override
    public Charger result() throws ECSException {

        if (unexpectedError != null) {
            throw unexpectedError;
        }

        PrivateECS localPrivateECS = this.privateECS;
        PublicECS localPublicECS = this.publicECS;

        if (nonNull(localPrivateECS) && nonNull(localPublicECS)) {
            return new ECS(localPrivateECS, localPublicECS);
        }

        try {
            return requireNonNullElse(localPrivateECS, localPublicECS);
        } catch (NullPointerException e) {
            throw wrappingECSExceptions();
        }
    }

    @Override
    public Charger timeout() throws ECSException {
        return result();
    }

    private ECSException wrappingECSExceptions() {

        ECSException exceptionWrapper = new ECSException("No ECS found");
        ecsExceptions.forEach(exceptionWrapper::addSuppressed);

        return exceptionWrapper;
    }
}
