package challenge.concurrency.dao;

import java.sql.Connection;
import static java.sql.DriverManager.getConnection;
import java.sql.SQLException;

final class DatabaseConnection {

    private static final ThreadLocal<Connection> dbConn = new ThreadLocal<>();

    private DatabaseConnection() {
        throw new AssertionError("Cannot be instantiated");
    }

    static Connection openDbConnection() {
        Connection conn = dbConn.get();
        try {
            if (conn == null || conn.isClosed()) {
                conn = getConnection("jdbc:oracle:thin:@localhost:1521:xe", "root", "root");
                dbConn.set(conn);
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Cannot connect to the database", ex);
        }
        return conn;
    }

    static void closeDbConnection() {

        Connection conn = dbConn.get();

        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException ex) {
                throw new RuntimeException("Cannot close the database connection", ex);
            } finally {
                dbConn.remove();
            }
        }
    }
}
