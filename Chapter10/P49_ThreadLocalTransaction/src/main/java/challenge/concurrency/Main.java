package challenge.concurrency;

import challenge.concurrency.transaction.TransactionManagement;
import java.sql.SQLException;

public class Main {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    public static void main(String[] args) throws InterruptedException {
        
        Thread transaction1Thread = Thread.ofVirtual().start(Main::executeTransaction); // or Thread.ofPlatform()
        Thread transaction2Thread = Thread.ofVirtual().start(Main::executeTransaction); // or Thread.ofPlatform()

        transaction1Thread.join();
        transaction2Thread.join();
    }

    private static void executeTransaction() {
        try {
            TransactionManagement.begin();
            TransactionManagement.commit();
        } catch (SQLException ex) {
            try {
                TransactionManagement.rollback();
            } catch (SQLException ex1) {
                // handle rollback exception
            }
        } finally {
            TransactionManagement.clearTransactionContext();
        }
    }
}
