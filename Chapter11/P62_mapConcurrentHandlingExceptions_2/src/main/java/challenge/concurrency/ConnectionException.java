package challenge.concurrency;

public class ConnectionException extends Exception {

    private final ConnectionStatus status;

    public ConnectionException(ConnectionStatus status) {
        super(status.name());
        this.status = status;
    }

    public ConnectionStatus getStatus() {
        return status;
    }
}
