package challenge.concurrency.dao;

import java.sql.Connection;
import java.util.logging.Logger;

public final class DAOImpl implements DAO {

    private static final Logger logger = Logger.getLogger(DAOImpl.class.getName());

    @Override
    public void sqlOperation1() {
        DatabaseConnection.executeWithConnection(() -> {
            Connection conn = DatabaseConnection.currentConnection();

            logger.info(() -> "Executing SQL operation 1 using connection: "
                    + conn + " by " + Thread.currentThread());
        });
    }

    @Override
    public String sqlOperation2() {
        return DatabaseConnection.executeWithConnection(() -> {
            Connection conn = DatabaseConnection.currentConnection();

            logger.info(() -> "Executing SQL operation 2 using connection: "
                    + conn + " by " + Thread.currentThread());

            return "Result from " + conn;
        });
    }
}
