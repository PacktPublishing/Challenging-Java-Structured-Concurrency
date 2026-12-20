package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.logging.Logger;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    record User(String id, String name) {}
    record Order(String orderId, double amount) {}
    record Dashboard(User user, List<Order> orders) {}

    public static void main(String[] args) throws InterruptedException {
        System.out.println("--- Scenario 1: Both services respond within 2 seconds ---");
        Dashboard fastDashboard = loadDashboard("user-101", 500, 800);
        System.out.println("Loaded: " + fastDashboard + "\n");

        System.out.println("--- Scenario 2: Order service is too slow (triggers 2s timeout) ---");
        Dashboard timedOutDashboard = loadDashboard("user-101", 500, 3500);
        System.out.println("Loaded: " + timedOutDashboard);
    }

    static Dashboard loadDashboard(String userId, long userDelayMs, long orderDelayMs)
            throws InterruptedException {

        // Uses the default joiner (awaitAllSuccessfulOrThrow) with a 2-second timeout
        try (var scope = StructuredTaskScope.open(cf -> cf.withTimeout(Duration.ofSeconds(2)))) {

            var task1 = scope.fork(() -> fetchUser(userId, userDelayMs));
            var task2 = scope.fork(() -> fetchOrders(userId, orderDelayMs));

            scope.join(); // Waits until both finish, one fails, or 2 seconds pass

            // Safe to call .get() because join() succeeded without throwing
            return new Dashboard(task1.get(), task2.get());

        } catch (ExecutionException e) {
            if (e.getCause() instanceof CancelledByTimeoutException) {
                System.err.println("Timeout: Dashboard services did not respond within 2 seconds.");
                return new Dashboard(new User(userId, "Guest (Fallback)"), List.of());
            }
            throw new RuntimeException("A downstream service failed", e.getCause());
        }
    }

    private static User fetchUser(String userId, long delayMs) throws InterruptedException {
        
        Thread.sleep(delayMs); // network I/O
        return new User(userId, "Elena Popescu");
    }

    private static List<Order> fetchOrders(String userId, long delayMs) throws InterruptedException {
        
        try {
            Thread.sleep(delayMs); // slow database/API query
            return List.of(new Order("ORD-99", 149.50), new Order("ORD-100", 42.00));
        } catch (InterruptedException e) {
            System.out.println("fetchOrders() was interrupted when the 2s timeout expired!");
            throw e;
        }
    }
}
