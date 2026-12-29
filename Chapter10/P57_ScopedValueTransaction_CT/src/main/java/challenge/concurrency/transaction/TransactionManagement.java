package challenge.concurrency.transaction;

import challenge.concurrency.IdGenerator;
import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class TransactionManagement {

    private static final Logger logger
            = Logger.getLogger(TransactionManagement.class.getName());

    private static final ScopedValue<String> TRANSACTION_ID
            = ScopedValue.newInstance();

    private TransactionManagement() {
        throw new AssertionError("Cannot be instantiated");
    }

    public static void executeInTransaction(Runnable transactionalTask) {
        Objects.requireNonNull(transactionalTask, "transactionalTask");

        executeInTransaction(() -> {
            transactionalTask.run();
            return null;
        });
    }

    public static <T, X extends Throwable> T executeInTransaction(
            ScopedValue.CallableOp<T, X> transactionalTask) throws X {

        Objects.requireNonNull(transactionalTask, "transactionalTask");

        boolean isNested = TRANSACTION_ID.isBound();
        String txId = isNested
                ? TRANSACTION_ID.get() + ".sub-" + IdGenerator.fetchStringId().substring(0, 8)
                : IdGenerator.fetchStringId();

        // binds a top-level txId or rebinds a nested sub-transaction ID
        return ScopedValue.where(TRANSACTION_ID, txId).call(() -> {
            
            try {
                begin(isNested);
            } catch (SQLException ex) {
                
                logger.log(Level.SEVERE,
                        "Transaction " + txId + " could not start", ex);
                
                throw new TransactionException(
                        "Could not begin transaction " + txId, ex);
            }

            T result;
            try {
                result = transactionalTask.call();
            } catch (Throwable ex) {
                rollbackAfterFailure(txId, isNested, ex);
                throw ex;
            }

            try {
                commit(isNested);
            } catch (SQLException ex) {
                
                logger.log(Level.SEVERE,
                        "Commit failed for transaction " + txId
                        + "; transaction outcome may be unknown", ex);
                
                throw new TransactionException(
                        "Commit failed for transaction " + txId
                        + "; outcome may be unknown", ex);
            }

            return result;
        }); // unbinds top-level txId, or restores parent txId if nested
    }

    public static String currentTransactionId() {
        
        if (!TRANSACTION_ID.isBound()) {
            throw new IllegalStateException(
                    "No transaction ID bound in the current scope");
        }
        
        return TRANSACTION_ID.get();
    }

    private static void rollbackAfterFailure(String txId, boolean isNested, Throwable failure) {
        
        try {
            rollback(isNested);
        } catch (Throwable rollbackFailure) {
            
            if (rollbackFailure != failure) {
                failure.addSuppressed(rollbackFailure);
            }
            
            if (rollbackFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }

        logger.log(Level.SEVERE,
                (isNested ? "Sub-transaction " : "Transaction ") + txId + " aborted", failure);
    }

    private static void begin(boolean isNested) throws SQLException {
        logger.info(() -> (isNested ? "Begin sub-transaction " : "Begin transaction ")
                + TRANSACTION_ID.get() + " | " + Thread.currentThread());
    }

    private static void commit(boolean isNested) throws SQLException {
        logger.info(() -> (isNested ? "Commit sub-transaction " : "Commit transaction ")
                + TRANSACTION_ID.get() + " | " + Thread.currentThread());
    }

    private static void rollback(boolean isNested) throws SQLException {
        logger.info(() -> (isNested ? "Rollback sub-transaction " : "Rollback transaction ")
                + TRANSACTION_ID.get() + " | " + Thread.currentThread());
    }

    public static final class TransactionException extends RuntimeException {
        public TransactionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
