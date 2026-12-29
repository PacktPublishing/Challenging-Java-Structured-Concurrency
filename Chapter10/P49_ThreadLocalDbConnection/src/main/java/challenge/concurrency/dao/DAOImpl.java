package challenge.concurrency.dao;

import java.sql.Connection;
import java.util.logging.Logger;

public final class DAOImpl implements DAO {

    private static final Logger logger = Logger.getLogger(DAOImpl.class.getName());

    @Override
    public void sqlOperation1() {
        try {
            Connection conn = DatabaseConnection.openDbConnection();

            logger.info(() -> "Executing SQL operation 1 using connection: "
                    + conn + " by " + Thread.currentThread());
        } finally {
            DatabaseConnection.closeDbConnection();
        }
    }

    @Override
    public void sqlOperation2() {
        try {
            Connection conn = DatabaseConnection.openDbConnection();

            logger.info(() -> "Executing SQL operation 2 using connection: "
                    + conn + " by " + Thread.currentThread());
        } finally {
            DatabaseConnection.closeDbConnection();
        }
    }
}
