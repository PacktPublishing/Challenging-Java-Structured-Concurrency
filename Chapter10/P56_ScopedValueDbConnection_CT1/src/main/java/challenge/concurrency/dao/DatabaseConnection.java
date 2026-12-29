package challenge.concurrency.dao;

import java.sql.Connection;
import static java.sql.DriverManager.getConnection;
import java.sql.SQLException;

final class DatabaseConnection {

    private static final ScopedValue<Connection> DB_CONN = ScopedValue.newInstance();

    private DatabaseConnection() {
        throw new AssertionError("Cannot be instantiated");
    }

    static void executeWithConnection(Runnable task) {

        executeWithConnection(() -> {
            task.run();
            return null;
        });
    }

    static <T, X extends Throwable> T executeWithConnection(
            ScopedValue.CallableOp<T, X> task) throws X {

        Connection conn;
        try {
            conn = getConnection("jdbc:oracle:thin:@localhost:1521:xe", "root", "root");
        } catch (SQLException ex) {
            throw new RuntimeException("Cannot connect to the database", ex);
        }

        Throwable taskException = null;
        try {
            return ScopedValue.where(DB_CONN, conn).call(task);
        } catch (Throwable t) {
            taskException = t;
            throw t;
        } finally {
            try {
                conn.close();
            } catch (SQLException closeEx) {
                
                if (taskException != null) {
                    taskException.addSuppressed(closeEx);
                } else {
                    throw new RuntimeException("Cannot close the database connection", closeEx);
                }
            }
        }
    }

    static Connection currentConnection() {

        if (!DB_CONN.isBound()) {
            throw new IllegalStateException("No database connection bound to the current scope");
        }

        return DB_CONN.get();
    }
}
