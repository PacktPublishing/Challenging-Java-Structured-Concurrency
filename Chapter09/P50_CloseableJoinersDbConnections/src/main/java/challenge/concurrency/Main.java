package challenge.concurrency;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static java.util.concurrent.StructuredTaskScope.open;
import java.util.concurrent.TimeUnit;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final AtomicInteger OPEN_CONNECTIONS = new AtomicInteger();
    private static final AtomicInteger TOTAL_OPENED = new AtomicInteger();
    private static final AtomicInteger TOTAL_CLOSED = new AtomicInteger();
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    private static final List<DbConnection> ALL_CONNECTIONS
            = java.util.Collections.synchronizedList(new ArrayList<>());
    
    // Simulating JDBC connection with acquisition and cleanup   
    record DbConnection(String replicaName, int connectionId, AtomicBoolean closed,
            AtomicInteger closeAttempts, boolean failOnClose) implements AutoCloseable {

        static DbConnection connect(String replicaName, long latencyMs, boolean fail)
                throws InterruptedException, IOException {

            try {
                Thread.sleep(latencyMs);
            } catch (InterruptedException e) {
                logger.info(() -> "[" + replicaName + "] Handshake interrupted before connection opened.");
                throw e;
            }

            if (fail) {
                throw new IOException("Replica [" + replicaName + "] refused connection");
            }

            return openConnection(replicaName, false);
        }

        static DbConnection openConnection(String replicaName, boolean failOnClose) {

            int id = NEXT_ID.incrementAndGet();

            DbConnection conn = new DbConnection(replicaName, id, new AtomicBoolean(),
                    new AtomicInteger(), failOnClose);

            ALL_CONNECTIONS.add(conn);

            TOTAL_OPENED.incrementAndGet();
            int active = OPEN_CONNECTIONS.incrementAndGet();

            logger.info(() -> "Opended: " + conn.replicaName() + " #" + conn.connectionId()
                    + " (active=" + active + ")");

            return conn;
        }

        @Override
        public void close() throws IOException {

            int attempts = closeAttempts.incrementAndGet();

            if (!closed.compareAndSet(false, true)) {
                logger.warning(() -> "Duplicate close: " + replicaName
                        + " #" + connectionId + " (attempts=" + attempts + ")");
                return;
            }

            TOTAL_CLOSED.incrementAndGet();
            int remaining = OPEN_CONNECTIONS.decrementAndGet();

            logger.warning(() -> "Closed: " + replicaName + " #" + connectionId
                    + " (active=" + remaining + ")");

            if (failOnClose) {
                throw new IOException("Simulated close failure: " + replicaName);
            }
        }
    }

    public static void main(String[] args) throws Exception {

        run("1. Hedged read race", Main::testHedgedReadRace);
        run("2. Shard rollback", Main::testShardAllOrRollback);
        run("3. Partial replica outage", Main::testPartialReplicaOutage);
        run("4. SLA timeout", Main::testReplicaSlaTimeout);
        run("5. All successful resources", Main::testAllSuccessfulConnections);
        run("6. All subtasks failed", Main::testAllSubtasksFailed);
        run("7. Late acquisition after cancellation", Main::testLateAcquisition);
        run("8. Concurrent registration and shutdown", Main::testConcurrentRegistryShutdown);
        run("9. Cleanup failure", Main::testCleanupFailure);
        run("10. Error-handler failure", Main::testErrorHandlerFailure);
        run("11. Owner interruption", Main::testOwnerInterruption);
        run("12. Duplicate resource identity", Main::testDuplicateResourceIdentity);
        run("13. Empty scopes", Main::testEmptyScopes);
        run("14. Idempotent cleanup", Main::testIdempotentCleanup);
        run("15. Concurrent winner races", Main::testConcurrentWinnerRaces);

        logger.info("\nTest Success: All tests (scenarios) passed without resource leaks.");
    }

    @FunctionalInterface
    interface TestCase {

        void run() throws Exception;
    }

    private static void run(String name, TestCase test) throws Exception {

        logger.info(() -> "\n::: " + name + " :::");

        int before = ALL_CONNECTIONS.size();

        test.run();

        verifyNoLeaks();
        verifyExactlyOnceClosed(before);

        logger.info(() -> "Passed: " + name);
    }
    
    // Test 1: First successful replica wins.    
    private static void testHedgedReadRace() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-eu-central", 50, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-eu-west", 50, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-us-east", 500, false)));

            try (DbConnection winner = scope.join()) {
                check(!winner.closed().get(), "Winner must be open");

                logger.info(() -> "Winning replica: " + winner.replicaName());
            }
        }
    }
    
    // Test 2: One shard fails, acquired resources are rolled back
    private static void testShardAllOrRollback() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-1", 40, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-2", 60, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-3", 120, true)));

            try (var connections = scope.join()) {
                throw new AssertionError("Expected shard failure");
            }

        } catch (ExecutionException e) {
            check(e.getCause() instanceof IOException, "Expected IOException");
        }
    }
   
    // Test 3: Failed replicas don't prevent later success
    private static void testPartialReplicaOutage() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-1", 20, true)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-2", 30, true)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-3", 80, false)));

            try (DbConnection winner = scope.join()) {
                check(winner.replicaName().equals("replica-3"), "Unexpected winning replica");
            }
        }
    }
    
    // Test 4: Timeout cancels slow acquisitions
    private static void testReplicaSlaTimeout() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner, cf -> cf.withTimeout(Duration.ofMillis(150)))) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-slow-1", 600, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("replica-slow-2", 700, false)));

            try (DbConnection winner = scope.join()) {
                throw new AssertionError("Expected timeout");
            }

        } catch (ExecutionException e) {
            check(e.getCause() instanceof CancelledByTimeoutException, "Expected CancelledByTimeoutException");
        }
    }
    
    // Test 5: All resources succeed and ownership is transferred.
    private static void testAllSuccessfulConnections() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-1", 20, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-2", 30, false)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("shard-3", 40, false)));

            try (var connections = scope.join()) {

                check(connections.resources().size() == 3, "Expected 3 connections");
                check(OPEN_CONNECTIONS.get() == 3, "Expected 3 active connections");

                for (DbConnection connection : connections.resources()) {
                    check(!connection.closed().get(), "Transferred resource was closed prematurely");
                }
            }
        }
    }
   
    // Test 6: Every subtask fails
    private static void testAllSubtasksFailed() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.connect("failed-1", 20, true)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("failed-2", 30, true)));

            scope.fork(joiner.track(()
                    -> DbConnection.connect("failed-3", 40, true)));

            try (DbConnection winner = scope.join()) {
                throw new AssertionError("Expected all subtasks to fail");
            }

        } catch (ExecutionException e) {
            check(e.getCause() instanceof IOException, "Expected IOException");
            check(e.getSuppressed().length == 2, "Expected 2 suppressed failures");
        }
    }

    // Test 7: A resource is acquired AFTER scope cancellation
    private static void testLateAcquisition() throws Exception {

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        AtomicReference<DbConnection> lateConnection = new AtomicReference<>();

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(() -> {
                started.countDown();

                awaitUninterruptibly(release);

                DbConnection connection = DbConnection.openConnection("late-replica", false);

                lateConnection.set(connection);

                return connection;
            }));

            await(started);

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("fast-replica", false)));

            try {
                try (DbConnection winner = scope.join()) {
                    check(winner.replicaName().equals("fast-replica"), "Unexpected winner");
                }
            } finally {
                // Allow the cancelled subtask to acquire its resource.
                release.countDown();
            }
        }

        check(lateConnection.get() != null, "Late acquisition did not occur");
        check(lateConnection.get().closed().get(), "Late resource was not closed");
    }

    // Test 8: Registry closes while a tracked acquisition is pending
    private static void testConcurrentRegistryShutdown() throws Exception {

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<DbConnection> acquired = new AtomicReference<>();

        var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable();

        Thread worker = Thread.ofVirtual().start(() -> {
            try {
                joiner.track(() -> {
                    started.countDown();
                    await(release);

                    DbConnection connection = DbConnection.openConnection("shutdown-race", false);

                    acquired.set(connection);

                    return connection;
                }).call();

            } catch (Throwable e) {
                failure.set(e);
            }
        });

        try {
            await(started);

            joiner.close();

        } finally {
            release.countDown();
            worker.join();
        }

        check(acquired.get() != null, "Expected resource acquisition");
        check(acquired.get().closed().get(), "Resource acquired after shutdown was not closed");
        check(failure.get() instanceof IllegalStateException, "Expected IllegalStateException after registry shutdown");
    }
    
    // Test 9: One resource throws while closing. Remaining resources must still be closed.    
    private static void testCleanupFailure() throws Exception {

        AtomicInteger reported = new AtomicInteger();

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(
                error -> reported.incrementAndGet()); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("normal-1", false)));

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("close-failure", true)));

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("normal-2", false)));

            var connections = scope.join();

            try {
                connections.close();
                throw new AssertionError("Expected cleanup failure");

            } catch (IllegalStateException e) {
                check(e.getSuppressed().length == 1, "Expected one suppressed close failure");
            }
        }

        check(reported.get() == 1, "Expected exactly one reported cleanup failure");
    }
    
    // Test 10: Both resource.close() and the error handler fail
    private static void testErrorHandlerFailure() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(
                error -> {
                    throw new IllegalArgumentException("Simulated error-handler failure");
                }); var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("close-failure", true)));

            var connections = scope.join();

            try {
                connections.close();
                throw new AssertionError("Expected cleanup failure");

            } catch (IllegalStateException e) {
                check(e.getSuppressed().length == 2, "Expected close failure and handler failure");

                boolean closeFailure = false;
                boolean handlerFailure = false;

                for (Throwable suppressed : e.getSuppressed()) {
                    closeFailure |= suppressed instanceof IOException;

                    handlerFailure |= suppressed instanceof IllegalArgumentException;
                }

                check(closeFailure, "Missing IOException");
                check(handlerFailure, "Missing handler failure");
            }
        }
    }
    
    // Test 11: Interrupt the scope owner while joining. All subtasks must terminate before scope closure completes.   
    private static void testOwnerInterruption() throws Exception {

        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch joining = new CountDownLatch(1);

        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicReference<Throwable> unexpected = new AtomicReference<>();

        Thread owner = Thread.ofVirtual().start(() -> {

            try (var joiner
                    = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); var scope = open(joiner)) {

                scope.fork(joiner.track(() -> {
                    started.countDown();
                    Thread.sleep(10_000);

                    return DbConnection.openConnection("interrupted-1", false);
                }));

                scope.fork(joiner.track(() -> {
                    started.countDown();
                    Thread.sleep(10_000);

                    return DbConnection.openConnection("interrupted-2", false);
                }));

                await(started);

                joining.countDown();

                scope.join();

                throw new AssertionError("Expected interruption");

            } catch (InterruptedException e) {
                interrupted.set(true);

            } catch (Throwable e) {
                unexpected.set(e);
            }
        });

        await(joining);

        owner.interrupt();
        owner.join();

        check(unexpected.get() == null, "Unexpected owner failure: " + unexpected.get());
        check(interrupted.get(), "Owner did not observe interruption");
    }

    // Test 12: Two subtasks return the same resource identity. The second registration must fail.
    private static void testDuplicateResourceIdentity() throws Exception {

        DbConnection shared = DbConnection.openConnection("shared-connection", false);

        CountDownLatch firstRegistered = new CountDownLatch(1);

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); var scope = open(joiner)) {

            scope.fork(joiner.track(() -> {
                return shared;
            }));

            // Wait until the first resource is registered by using
            // the first subtask's successful completion.
            //
            // A separate latch inside the acquisition callable would
            // not establish that registration has completed.
            //
            // Instead, use a second task that returns the same resource
            // only after the first subtask becomes successful.
            var first = scope.fork(joiner.track(() -> {
                return DbConnection.openConnection("independent", false);
            }));

            scope.fork(joiner.track(() -> {
                while (first.state()
                        == java.util.concurrent.StructuredTaskScope.Subtask.State.UNAVAILABLE) {
                    Thread.onSpinWait();
                }

                firstRegistered.countDown();

                return shared;
            }));

            try (var connections = scope.join()) {
                throw new AssertionError("Expected duplicate registration failure");
            }

        } catch (ExecutionException e) {
            check(e.getCause() instanceof IllegalStateException, "Expected duplicate identity failure");
        }
    }

    // Test 13: Empty scopes  
    private static void testEmptyScopes() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); var scope = open(joiner)) {

            try (var connections = scope.join()) {
                check(connections.resources().isEmpty(), "Expected an empty resource group");
            }
        }

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

            try (DbConnection winner = scope.join()) {
                throw new AssertionError("Expected no successful result");
            }

        } catch (ExecutionException e) {
            check(e.getCause() instanceof NoSuchElementException, "Expected NoSuchElementException");
        }
    }
    
    // Test 14: Repeated close() calls must not close resources twice
    private static void testIdempotentCleanup() throws Exception {

        DbConnection connection;

        var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable();

        try (joiner;
                var scope = open(joiner)) {

            scope.fork(joiner.track(()
                    -> DbConnection.openConnection("idempotent", false)));

            var connections = scope.join();

            connection = connections.resources().getFirst();

            connections.close();
            connections.close();
            connections.close();
        }

        joiner.close();
        joiner.close();

        check(connection.closeAttempts().get() == 1, "Resource was closed more than once");
    }
    
    // Test 15: Repeat concurrent winner selection    
    private static void testConcurrentWinnerRaces() throws Exception {

        final int iterations = 100;

        for (int iteration = 0; iteration < iterations; iteration++) {

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch release = new CountDownLatch(1);

            try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); var scope = open(joiner)) {

                scope.fork(joiner.track(() -> {
                    ready.countDown();
                    await(release);

                    return DbConnection.openConnection("race-A", false);
                }));

                scope.fork(joiner.track(() -> {
                    ready.countDown();
                    await(release);

                    return DbConnection.openConnection("race-B", false);
                }));

                await(ready);
                release.countDown();

                try (DbConnection winner = scope.join()) {
                    check(!winner.closed().get(), "Winning resource was closed prematurely");
                }
            }

            verifyNoLeaks();
        }

        logger.info(() -> "Completed " + iterations + " winner races.");
    }
   
    // Synchronization helpers.   
    private static void await(CountDownLatch latch)
            throws InterruptedException {

        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw new AssertionError("Timed out waiting for latch");
        }
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {

        boolean interrupted = false;

        while (true) {
            try {
                await(latch);
                break;

            } catch (InterruptedException e) {
                interrupted = true;
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
  
    private static void verifyNoLeaks() {

        int connections = OPEN_CONNECTIONS.get();

        if (connections != 0) {
            throw new AssertionError("Resource leak! Open connections: " + connections);
        }

        check(TOTAL_OPENED.get() == TOTAL_CLOSED.get(), "Opened and closed resource counts differ");
    }

    private static void verifyExactlyOnceClosed(int fromIndex) {

        synchronized (ALL_CONNECTIONS) {
            for (int i = fromIndex; i < ALL_CONNECTIONS.size(); i++) {

                DbConnection connection = ALL_CONNECTIONS.get(i);

                check(connection.closed().get(), "Resource was not closed: " + connection.replicaName());
                check(connection.closeAttempts().get() == 1,
                        "Resource was not closed exactly once: "
                        + connection.replicaName() + " (attempts="
                        + connection.closeAttempts().get() + ")");
            }
        }
    }
}
