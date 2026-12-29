package challenge.concurrency;

import challenge.concurrency.dao.DAO;
import challenge.concurrency.dao.DAOImpl;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        DAO dao = new DAOImpl();

        Thread dbClient1Thread = Thread.ofVirtual().start(() -> {
            dao.sqlOperation1();
            String result = dao.sqlOperation2();
            logger.info(() -> "Client 1 received: " + result);
        });

        Thread dbClient2Thread = Thread.ofVirtual().start(() -> {
            dao.sqlOperation1();
            String result = dao.sqlOperation2();
            logger.info(() -> "Client 2 received: " + result);
        });

        dbClient1Thread.join();
        dbClient2Thread.join();
    }
}
