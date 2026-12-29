package challenge.concurrency.dao;

import java.sql.Connection;
import static java.sql.DriverManager.getConnection;
import java.sql.SQLException;

public final class DatabaseConnection {

    private static final ScopedValue<Connection> DB_CONN = ScopedValue.newInstance();

    private DatabaseConnection() {
        throw new AssertionError("Cannot be instantiated");
    }

    public static void executeWithConnection(Runnable task) {
        
        try (Connection conn = getConnection("jdbc:oracle:thin:@localhost:1521:xe", "root", "root")) {
            ScopedValue.where(DB_CONN, conn).run(task);
        } catch (SQLException ex) {
            throw new RuntimeException("Database connection error", ex);
        }
    }

    static Connection currentConnection() {
        
        if (!DB_CONN.isBound()) {
            throw new IllegalStateException("No database connection bound to the current scope");
        }
        return DB_CONN.get();
    }
}
