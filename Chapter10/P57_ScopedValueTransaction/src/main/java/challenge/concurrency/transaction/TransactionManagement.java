package challenge.concurrency.transaction;

import challenge.concurrency.IdGenerator;
import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class TransactionManagement {

    private static final Logger logger = Logger.getLogger(TransactionManagement.class.getName());

    private static final ScopedValue<String> TRANSACTION_ID = ScopedValue.newInstance();

    private TransactionManagement() {
        throw new AssertionError("Cannot be instantiated");
    }

    public static void executeInTransaction(Runnable transactionalTask) {
        
        String txId = IdGenerator.fetchStringId();

        ScopedValue.where(TRANSACTION_ID, txId).run(() -> {
            
            boolean started = false;
            try {
                begin();
                started = true;

                transactionalTask.run();

                commit();
            } catch (Exception ex) { // handles both SQLException and unchecked exceptions
                
                if (started) { // only rollback if begin() succeeded
                    try {
                        rollback();
                    } catch (SQLException rollbackEx) {
                        ex.addSuppressed(rollbackEx);
                    }
                }
                
                logger.log(Level.SEVERE, "Transaction " + txId + " aborted", ex);
            }
            
        }); // TRANSACTION_ID is unbound here
    }

    public static String currentTransactionId() {
        
        if (!TRANSACTION_ID.isBound()) {
            throw new IllegalStateException("No active transaction in the current scope");
        }
        
        return TRANSACTION_ID.get();
    }

    private static void begin() throws SQLException {
        logger.info(() -> "Begin transaction " + TRANSACTION_ID.get()
                + " | " + Thread.currentThread());

        if (ThreadLocalRandom.current().nextDouble() < 0.2d) {
            throw new SQLException("Begin transaction exception");
        }
    }

    private static void commit() throws SQLException {
        logger.info(() -> "Commit transaction " + TRANSACTION_ID.get()
                + " | " + Thread.currentThread());

        if (ThreadLocalRandom.current().nextDouble() < 0.2d) {
            throw new SQLException("Commit transaction exception");
        }
    }

    private static void rollback() throws SQLException {
        logger.info(() -> "Rollback transaction " + TRANSACTION_ID.get()
                + " | " + Thread.currentThread());
    }
}
