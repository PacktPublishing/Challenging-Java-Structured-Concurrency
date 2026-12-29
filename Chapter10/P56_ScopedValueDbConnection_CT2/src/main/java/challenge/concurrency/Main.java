package challenge.concurrency;

import challenge.concurrency.dao.DAO;
import challenge.concurrency.dao.DAOImpl;
import challenge.concurrency.dao.DatabaseConnection;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    public static void main(String[] args) throws InterruptedException {

        DAO dao = new DAOImpl();

        Thread dbClient1Thread = Thread.ofVirtual().start(() -> // or Thread.ofPlatform()
            DatabaseConnection.executeWithConnection(() -> {
                dao.sqlOperation1();
                dao.sqlOperation2();
            })
        );

        Thread dbClient2Thread = Thread.ofVirtual().start(() -> // or Thread.ofPlatform()
            DatabaseConnection.executeWithConnection(() -> {
                dao.sqlOperation1();
                dao.sqlOperation2();
            })
        );

        dbClient1Thread.join();
        dbClient2Thread.join();
    }
}
