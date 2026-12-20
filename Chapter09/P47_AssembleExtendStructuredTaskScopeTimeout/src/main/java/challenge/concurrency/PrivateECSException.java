package challenge.concurrency;

public class PrivateECSException extends RuntimeException {

    public PrivateECSException(String msg) {
        super(msg);
    }

    public PrivateECSException(String msg, Throwable t) {
        super(msg, t);
    }
}

