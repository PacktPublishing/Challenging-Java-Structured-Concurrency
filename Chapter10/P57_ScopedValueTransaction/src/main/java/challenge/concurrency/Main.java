package challenge.concurrency;

import challenge.concurrency.transaction.TransactionManagement;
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
        TransactionManagement.executeInTransaction(() -> {
            
            // any method called inside this dynamic scope sees the bound transaction ID
            logger.info(() -> "Executing business logic in transaction "
                    + TransactionManagement.currentTransactionId()
                    + " | " + Thread.currentThread());
        });
    }
}
