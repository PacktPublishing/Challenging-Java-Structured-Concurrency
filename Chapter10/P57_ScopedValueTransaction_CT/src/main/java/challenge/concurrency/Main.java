package challenge.concurrency;

import challenge.concurrency.transaction.TransactionManagement;
import java.sql.SQLException;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        Thread txThread = Thread.ofVirtual().start(Main::executeOrderWorkflow); // or Thread.ofPlatform()
        txThread.join();
    }

    private static void executeOrderWorkflow() {

        TransactionManagement.executeInTransaction(() -> {

            String outerTxId = TransactionManagement.currentTransactionId();
            logger.info(() -> "Outer step 1 | txId=" + outerTxId);

            String auditReceipt = TransactionManagement.executeInTransaction(() -> {

                String subTxId = TransactionManagement.currentTransactionId();
                logger.info(() -> "Inner sub-transaction 1 | txId=" + subTxId);

                return "RECEIPT-" + subTxId;
            });

            logger.info(() -> "Outer step 2 | txId=" + TransactionManagement.currentTransactionId()
                    + " | received=" + auditReceipt);

            try {
                TransactionManagement.executeInTransaction(() -> {

                    String failingSubTxId = TransactionManagement.currentTransactionId();
                    logger.info(() -> "Inner sub-transaction 2 (will fail) | txId=" + failingSubTxId);

                    throw new SQLException("Simulated inventory lock timeout");
                });
            } catch (SQLException ex) {

                logger.warning(() -> "Recovered from sub-transaction failure (" + ex.getMessage()
                        + ") | continuing outer txId=" + TransactionManagement.currentTransactionId());
            }
        });
    }
}
