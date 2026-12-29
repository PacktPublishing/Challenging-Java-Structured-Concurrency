package challenge.concurrency;

import challenge.concurrency.transaction.TransactionManagement;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        Thread transaction1Thread = Thread.ofVirtual().start(Main::executeTransaction); // or Thread.ofPlatform()
        Thread transaction2Thread = Thread.ofVirtual().start(Main::executeTransaction); // or Thread.ofPlatform()

        transaction1Thread.join();
        transaction2Thread.join();
    }

    private static void executeTransaction() {
        boolean started = false;
        try {
            TransactionManagement.begin();
            started = true;
            TransactionManagement.commit();
        } catch (SQLException ex) {
            if (started) { // only rollback if begin() actually succeeded
                try {
                    TransactionManagement.rollback();
                } catch (SQLException ex1) {
                    logger.log(Level.SEVERE, "Rollback failed", ex1);
                }
            } else {
                logger.log(Level.SEVERE, "Transaction failed to begin", ex);
            }
        } finally {
            TransactionManagement.clearTransactionContext();
        }
    }
}
