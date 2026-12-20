package challenge.concurrency;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.logging.Logger;

import static java.util.concurrent.StructuredTaskScope.open;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    record Client(String id) {}

    // Simulation of a physical resource that implements AutoCloseable.
    record Connection(Client client, String terminal) implements AutoCloseable {

        @Override
        public void close() throws IOException {

            logger.warning(() -> "Closing unused/rolled-back connection: " + this);

            // Simulate a 20% probability of failure during cleanup.
            if (Math.random() < 0.2d) {
                throw new IOException("Failed to close connection to " + terminal);
            }
        }
    }

    public static void main(String[] args) throws InterruptedException {

        List<Client> clients = List.of(
                new Client("C1"), new Client("C2"), new Client("C3"),
                new Client("C4"), new Client("C5")
        );

        List<Connection> connections = connectClients(clients);

        logger.info(() -> "All connections established: " + connections);

        // On success, the caller owns these connections
        // and must close them when they are no longer needed.
        if (!connections.isEmpty()) {
            logger.info("Closing established connections ...");
            closeConnections(connections, null);
        }
    }
    
    // All clients must connect successfully    
    private static List<Connection> connectClients(List<Client> clients) throws InterruptedException {

        // Track every successfully acquired client connection
        var acquired = new ConcurrentLinkedQueue<Connection>();
        boolean successful = false;

        try {
            List<Connection> connections;

            try (var scope = open(Joiner.<Connection>allSuccessfulOrThrow())) {

                for (Client client : clients) {
                    scope.fork(() -> {
                        Connection connection = connectToTerminal(client);

                        // Register the resource immediately after successful acquisition
                        acquired.add(connection);

                        return connection;
                    });
                }

                // Requires every client to succeed
                connections = scope.join();
            }

            // The scope has now closed successfully (ownership can safely transfer to the caller)
            successful = true;

            return connections;

        } catch (ExecutionException e) {
            
            Throwable cause = e.getCause();
            logger.severe(() -> "Failed to connect all clients: " + cause);

            // A subtask interruption is reported as a subtask failure, not as an interruption
            // of the scope's owner thread
            if (cause instanceof InterruptedException) {
                logger.warning("A client connection subtask was interrupted");
            }

            return List.of();

        } finally {
            if (!successful) {

                logger.info("Rolling back acquired client connections ...");

                // The scope has already closed, so all subtasks have terminated before this cleanup begins
                closeConnections(acquired, null);
            }
        }
    }
   
    // First successful terminal wins
    private static Connection connectToTerminal(Client client)
            throws InterruptedException {

        // Track every successfully opened physical connection, including connections 
        // from losing terminal subtasks
        var opened = new ConcurrentLinkedQueue<Connection>();
        Connection winner = null;
        boolean transferred = false;

        try {
            try (var scope = open(Joiner.<Connection>anySuccessfulOrThrow())) {

                for (String terminal : List.of("FirstTerminal", "SecondTerminal", "ThirdTerminal")) {

                    scope.fork(() -> {
                        Connection connection = openTerminal(client, terminal);

                        // Track the physical resource independently of the Joiner's completion callbacks
                        opened.add(connection);

                        return connection;
                    });
                }

                // First successfully completed terminal wins.
                winner = scope.join();
            }

            // The inner scope has closed successfully (all terminal subtasks have terminated)
            // The winner's ownership can now transfer to the calling client subtask
            transferred = true;

            Connection selected = winner;

            logger.info(() -> "Client " + client + " connected to terminal: " + selected);

            return winner;

        } catch (ExecutionException e) {

            throw new RuntimeException("Client " + client + " cannot be connected to any terminal", e);

        } finally {

            // If ownership transferred successfully, preserve the winner and close all losers
            // Otherwise, close every acquired connection, including a winner that was never transferred
            closeConnections(opened, transferred ? winner : null);
        }
    }
   
    // Simulate opening a physical connection.
    private static Connection openTerminal(Client client, String terminalName) {
      
        if (Math.random() < 0.5d) {
            throw new RuntimeException(terminalName + " is not available");
        }

        Connection connection = new Connection(client, terminalName);

        logger.info(() -> "Opened physical connection to " + terminalName + " for " + client);

        return connection;
    }
  
    // Shared resource cleanup
    private static void closeConnections(Collection<Connection> connections, Connection retained) {

        for (Connection connection : connections) {

            // Preserve the resource whose ownership has been successfully transferred
            if (connection == retained) {
                continue;
            }

            try {
                connection.close();
            } catch (IOException e) {

                // Log the cleanup failure and continue closing the remaining connections
                logger.severe(() -> "Failed to close connection " + connection + ": " + e);
            }
        }
    }
}