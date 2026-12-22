package challenge.concurrency;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.StructuredTaskScope.Subtask.State;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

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

    // JDBC connection with acquisition and cleanup   
    record DbConnection(String replicaName, int connectionId, AtomicBoolean closed,
            AtomicInteger closeAttempts, boolean failOnClose) implements AutoCloseable {

        static DbConnection connect(String replicaName, long latencyMs, boolean fail)
                throws InterruptedException, IOException {

            try {
                Thread.sleep(latencyMs);
            } catch (InterruptedException e) {
                logger.info(() -> "[" + replicaName + "] Handshake interrupted before the connection was opened");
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

            logger.info(() -> "Opened: " + conn.replicaName() + " #" + conn.connectionId()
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
        run("16. All-successful timeout rollback", Main::testAllTimeoutRollback);
        run("17. Late acquisition following peer failure", Main::testLateAcquisitionAfterFailure);
        run("18. Duplicate identity after transfer", Main::testDuplicateAfterTransfer);
        run("19. All-success results preserve fork order", Main::testForkOrder);
        run("20. Late registration cleanup handler failure", Main::testLateRegistrationCleanupFailure);
        run("21. Null acquisition", Main::testNullAcquisition);
        run("22. High-concurrency randomized stress", Main::testHighConcurrencyStress);
        run("23. First-success timeout boundary with winner", Main::testFirstWinnerAtTimeoutBoundary);
        run("24. Transferred resource GC reclamation", Main::testTransferredResourceGarbageCollected);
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

            try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                    var scope = open(joiner)) {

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

    // Test 12: Shared identity is never closed by the duplicate registration.
    private static void testDuplicateResourceIdentity() throws Exception {
        
        DbConnection shared = DbConnection.openConnection("shared-connection", false);
        
        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                var scope = open(joiner)) {
            
            var first = scope.fork(joiner.track(() -> shared));
            
            scope.fork(joiner.track(() -> {
                
                while (first.state() == State.UNAVAILABLE) {
                    Thread.sleep(1);
                }
                
                check(first.state() == State.SUCCESS, "First registration failed unexpectedly");
                
                return shared;
            }));
            
            try (var connections = scope.join()) {
                throw new AssertionError("Expected duplicate registration failure");
            }
            
        } catch (ExecutionException e) {
            check(e.getCause() instanceof IllegalStateException, "Expected duplicate identity failure: " + e);
        }
        check(shared.closeAttempts().get() == 1, "Duplicate identity must not close the same handle twice");
    }

    // Test 13: Empty scopes  
    private static void testEmptyScopes() throws Exception {

        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                var scope = open(joiner)) {

            try (var connections = scope.join()) {
                check(connections.resources().isEmpty(), "Expected an empty resource group");
            }
        }

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); 
                var scope = open(joiner)) {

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

            connection = connections.resources().get(0);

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

            try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); 
                    var scope = open(joiner)) {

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

    // Test 16: The all-success policy must roll back on timeout.
    private static void testAllTimeoutRollback() throws Exception {
        
        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                var scope = open(joiner, cf -> cf.withTimeout(Duration.ofMillis(150)))) {
            
            scope.fork(joiner.track(() -> DbConnection.openConnection("all-fast", false)));
            scope.fork(joiner.track(() -> {
                Thread.sleep(10_000);
                return DbConnection.openConnection("all-slow", false);
            }));
            
            try (var result = scope.join()) {
                throw new AssertionError("Expected all-resource timeout");
            }
            
        } catch (ExecutionException e) {
            check(e.getCause() instanceof CancelledByTimeoutException, "Expected timeout for all-success policy");
        }
    }

    // Test 17: Even after a peer fails and cancellation begins, a stubborn
    // acquisition that finishes before close() must be rolled back.
    private static void testLateAcquisitionAfterFailure() throws Exception {
        
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch continueAcquisition = new CountDownLatch(1);
        AtomicReference<DbConnection> late = new AtomicReference<>();
        
        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                var scope = open(joiner)) {
            
            scope.fork(joiner.track(() -> {
                started.countDown();
                awaitUninterruptibly(continueAcquisition);
                DbConnection connection = DbConnection.openConnection("late-after-failure", false);
                late.set(connection);
                
                return connection;
            }));
            
            await(started);
            
            scope.fork(joiner.track(() -> {
                throw new IOException("Expected peer failure");
            }));
            
            try {
                scope.join();
                
                throw new AssertionError("Expected peer failure");
            } catch (ExecutionException expected) {
                check(expected.getCause() instanceof IOException, "Wrong peer failure: " + expected);
            } finally {
                continueAcquisition.countDown();
            }
        }
        check(late.get() != null && late.get().closed().get(), "Late result after failure was not cleaned up");
    }

    // Test 18: Registry must remember a transferred identity. A later duplicate
    // must fail WITHOUT closing the resource now owned by the caller.
    private static void testDuplicateAfterTransfer() throws Exception {
        
        var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable();        
        DbConnection connection = DbConnection.openConnection("transferred-handle", false);
        
        try (joiner; var scope = open(joiner)) {
            
            scope.fork(joiner.track(() -> connection));
            DbConnection winner = scope.join();
            check(winner == connection, "Wrong transferred resource");
            
            try {
                joiner.track(() -> connection).call();
                throw new AssertionError("Expected duplicate after transfer");
            } catch (IllegalStateException expected) {
                check(!connection.closed().get(), "Duplicate registration closed caller-owned winner");
            }
            winner.close();
        }
        check(connection.closeAttempts().get() == 1, "Transferred handle must be closed exactly once");
    }

    // Test 19: Result order is fork order, not subtask completion order
    private static void testForkOrder() throws Exception {
        
        try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(); 
                var scope = open(joiner)) {
            
            scope.fork(joiner.track(() -> DbConnection.connect("first", 90, false)));
            scope.fork(joiner.track(() -> DbConnection.connect("second", 10, false)));
            scope.fork(joiner.track(() -> DbConnection.connect("third", 40, false)));
            
            try (var connections = scope.join()) {
                
                List<DbConnection> results = connections.resources();
                
                check(results.size() == 3, "Wrong result count");
                check(results.get(0).replicaName().equals("first"), "First result reordered");
                check(results.get(1).replicaName().equals("second"), "Second result reordered");
                check(results.get(2).replicaName().equals("third"), "Third result reordered");
            }
        }
    }

    // Test 20: Failure in cleanup/error handler must not hide registration
    // failure, and every attempted connection must be accounted for
    private static void testLateRegistrationCleanupFailure() throws Exception {
        
        AtomicInteger reported = new AtomicInteger();
        
        var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(error -> {
            
            reported.incrementAndGet();
            throw new IllegalArgumentException("Expected handler failure");
        });
        
        joiner.close();
        
        try {
            joiner.track(() -> DbConnection.openConnection("register-after-close", true)).call();
            
            throw new AssertionError("Expected closed-registry rejection");
        } catch (IllegalStateException error) {
            check(error.getSuppressed().length >= 1, "Cleanup details were not preserved on registration failure");
            check(reported.get() == 1, "Close failure handler not called once");
        } finally {
            joiner.close();
        }
    }

    // Test 21: Null acquisitions must be rejected without affecting ownership
    private static void testNullAcquisition() throws Exception {
        
        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); 
                var scope = open(joiner)) {
            
            scope.fork(joiner.track(() -> null));
            
            try (DbConnection winner = scope.join()) {
                throw new AssertionError("Expected null acquisition failure");
            }
            
        } catch (ExecutionException e) {
            check(e.getCause() instanceof NullPointerException, "Expected NullPointerException for null resource");
        }
    }

    // Test 22: High-concurrency virtual threads with randomized policies,
    // latencies, failures, close errors, and timeouts
    private static void testHighConcurrencyStress() throws Exception {
        
        final int workerThreads = 50;
        final int iterationsPerWorker = 20;

        CountDownLatch startGate = new CountDownLatch(1);
        AtomicReference<Throwable> unexpectedFailure = new AtomicReference<>();
        AtomicInteger completedScopes = new AtomicInteger();

        List<Thread> workers = new ArrayList<>(workerThreads);

        for (int w = 0; w < workerThreads; w++) {
            
            final int workerId = w;
            
            workers.add(Thread.ofVirtual().start(() -> {
                
                try {
                    await(startGate);
                    ThreadLocalRandom rng = ThreadLocalRandom.current();

                    for (int iter = 0; iter < iterationsPerWorker; iter++) {
                        
                        if (unexpectedFailure.get() != null) {
                            return;
                        }

                        boolean useAllPolicy = rng.nextBoolean();
                        int subtaskCount = rng.nextInt(1, 9);
                        int timeoutMs = rng.nextInt(10, 45);

                        Consumer<Exception> onCloseError = error -> {
                            
                            if (rng.nextInt(10) == 0) {
                                throw new IllegalArgumentException("Stress handler failure");
                            }
                        };

                        if (useAllPolicy) {
                            try (var joiner = CloseableJoiners.<DbConnection>allSuccessfulCloseable(onCloseError); var scope = open(joiner, cf -> cf.withTimeout(Duration.ofMillis(timeoutMs)))) {

                                for (int s = 0; s < subtaskCount; s++) {
                                    
                                    final String name = "stress-all-w" + workerId + "-i" + iter + "-s" + s;
                                    final int delayMs = rng.nextInt(0, 60);
                                    final boolean failConnect = rng.nextInt(5) == 0;
                                    final boolean failClose = rng.nextInt(6) == 0;
                                    final boolean stubborn = rng.nextInt(8) == 0;

                                    scope.fork(joiner.track(() -> acquireStressConnection(
                                            name, delayMs, failConnect, failClose, stubborn)));
                                }

                                try (var group = scope.join()) {
                                    
                                    for (DbConnection conn : group.resources()) {
                                        check(!conn.closed().get(), "Transferred connection closed early");
                                    }
                                }
                            } catch (ExecutionException expected) {
                                // Expected on subtask failure or SLA timeout
                            } catch (IllegalStateException expected) {
                                // Expected when one or more resources fail during closeAll()
                            }
                        } else {
                            try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(onCloseError); 
                                    var scope = open(joiner, cf -> cf.withTimeout(Duration.ofMillis(timeoutMs)))) {

                                for (int s = 0; s < subtaskCount; s++) {
                                    
                                    final String name = "stress-any-w" + workerId + "-i" + iter + "-s" + s;
                                    final int delayMs = rng.nextInt(0, 60);
                                    final boolean failConnect = rng.nextInt(3) == 0;
                                    final boolean failClose = rng.nextInt(6) == 0;
                                    final boolean stubborn = rng.nextInt(8) == 0;

                                    scope.fork(joiner.track(() -> acquireStressConnection(
                                            name, delayMs, failConnect, failClose, stubborn)));
                                }

                                try (DbConnection winner = scope.join()) {
                                    check(!winner.closed().get(), "Winning connection closed early");
                                }
                            } catch (ExecutionException expected) {
                                // Expected when all subtasks fail or SLA timeout expires
                            } catch (IOException | IllegalStateException expected) {
                                // IOException: winning connection had failClose = true
                                // IllegalStateException: loser cleanup failed during joiner.close()
                            }
                        }

                        completedScopes.incrementAndGet();
                    }
                } catch (Throwable t) {
                    unexpectedFailure.compareAndSet(null, t);
                }
            }));
        }

        startGate.countDown();

        for (Thread worker : workers) {
            worker.join();
        }

        if (unexpectedFailure.get() != null) {
            throw new AssertionError("Stress test failed unexpectedly", unexpectedFailure.get());
        }

        int expectedScopes = workerThreads * iterationsPerWorker;
        check(completedScopes.get() == expectedScopes,
                "Expected " + expectedScopes + " completed scopes, got " + completedScopes.get());

        logger.info(() -> "Completed " + completedScopes.get() + " concurrent randomized scopes.");
    }

    // Test 23: If a winner is already present when timeout() is invoked at the
    // exact SLA boundary, timeout() must safely transfer ownership to the caller
    private static void testFirstWinnerAtTimeoutBoundary() throws Exception {
        
        CountDownLatch acquired = new CountDownLatch(1);
        AtomicReference<DbConnection> created = new AtomicReference<>();

        try (var joiner = CloseableJoiners.<DbConnection>anySuccessfulCloseable(); 
                var scope = open(joiner, cf -> cf.withTimeout(Duration.ofSeconds(5)))) {

            var subtask = scope.fork(joiner.track(() -> {
                
                DbConnection conn = DbConnection.openConnection("boundary-winner", false);
                created.set(conn);
                acquired.countDown();
                
                return conn;
            }));

            // Wait until the subtask finishes and onComplete() records the winner
            await(acquired);
            
            while (subtask.state() == Subtask.State.UNAVAILABLE) {
                Thread.sleep(1);
            }

            // Simulate the scope firing timeout() at the exact boundary after winner is set
            try (DbConnection winner = joiner.timeout()) {
                check(winner == created.get(), "Expected timeout() to transfer the recorded winner");
                check(!winner.closed().get(), "Transferred boundary winner must remain open until caller closes it");
            }

            check(created.get().closed().get(), "Caller closing transferred winner must close it");
            
            try {
                scope.join();
                throw new AssertionError("Expected IllegalStateException on duplicate transfer");
            } catch (IllegalStateException expected) {
                // Expected: winner was already transferred by timeout()
            }
        }
    }

    // Test 24: A transferred resource that is closed and dereferenced by the caller
    // must be eligible for garbage collection even while the joiner remains open
    private static void testTransferredResourceGarbageCollected() throws Exception {
        
        try (var joiner = CloseableJoiners.<AutoCloseable>anySuccessfulCloseable()) {
            
            WeakReference<AutoCloseable> weakTransferred = acquireCloseAndRelease(joiner);

            for (int attempt = 0; attempt < 50 && weakTransferred.get() != null; attempt++) {
                System.gc();
                Thread.sleep(10);
            }

            check(weakTransferred.get() == null,
                    "Transferred resource was retained strongly by open joiner after caller released it");
        }
    }

    // Separate frame ensures all local variables (winner, scope, currentWinner)
    // go out of scope completely on the JVM stack before GC runs.
    private static WeakReference<AutoCloseable> acquireCloseAndRelease(
            CloseableJoiners.FirstAutoCloseableJoiner<AutoCloseable> joiner) throws Exception {
        
        AtomicBoolean localClosed = new AtomicBoolean();
        AutoCloseable resource = () -> localClosed.set(true);
        WeakReference<AutoCloseable> weakRef = new WeakReference<>(resource);

        try (var scope = open(joiner)) {
            
            scope.fork(joiner.track(() -> resource));
            
            AutoCloseable winner = scope.join();
            
            check(winner == resource, "Unexpected transferred resource");
            
            try {
                joiner.track(() -> winner).call();
                throw new AssertionError("Expected duplicate registration rejection while reachable");
            } catch (IllegalStateException expected) {
                check(!localClosed.get(), "Duplicate rejection must not close caller-owned resource");
            }

            winner.close();
            check(localClosed.get(), "Transferred resource was not closed by caller");
        }

        return weakRef;
    }

    private static DbConnection acquireStressConnection(
            String name, int delayMs, boolean failConnect, boolean failClose, boolean stubborn)
            throws InterruptedException, IOException {

        if (delayMs > 0) {
            if (stubborn) {
                
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs);
                boolean interrupted = false;
                
                while (true) {
                    long remainingNanos = deadline - System.nanoTime();
                    
                    if (remainingNanos <= 0) {
                        break;
                    }
                    
                    try {
                        TimeUnit.NANOSECONDS.sleep(remainingNanos);
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
                
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
                
            } else {
                Thread.sleep(delayMs);
            }
        }

        if (failConnect) {
            throw new IOException("Simulated stress failure: " + name);
        }

        return DbConnection.openConnection(name, failClose);
    }

    // helpers   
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