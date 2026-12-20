package challenge.concurrency;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.StructuredTaskScope;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.FAILED;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.UNAVAILABLE;
import java.util.logging.Logger;

public class PhoneLineJoiner
        implements StructuredTaskScope.Joiner<Operator, Operator, RuntimeException> {

    private static final Logger logger = Logger.getLogger(PhoneLineJoiner.class.getName());

    private volatile Operator result;
    private final Queue<Throwable> exceptions = new ConcurrentLinkedQueue<>();

    @Override
    public boolean onComplete(StructuredTaskScope.Subtask<Operator> subtask) {

        switch (subtask.state()) {
            case SUCCESS -> {
                result = subtask.get();

                return true;
            }
            case FAILED ->
                exceptions.add(subtask.exception());
            case UNAVAILABLE ->
                throw new IllegalStateException("Subtask may still be running ...");
        }

        return false;
    }

    @Override
    public Operator result() {

        Operator connectedOperator = this.result;

        if (connectedOperator != null) {
            return connectedOperator;
        }

        RuntimeException exceptionWrapper = new RuntimeException("No human operator available");
        exceptions.forEach(exceptionWrapper::addSuppressed);

        throw exceptionWrapper;
    }

    @Override
    public Operator timeout() {

        logger.warning(() -> "All human operators are busy ...");

        return new RobotOperator();
    }
}
