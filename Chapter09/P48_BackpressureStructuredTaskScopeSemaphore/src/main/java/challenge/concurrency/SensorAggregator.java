package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class SensorAggregator {

    private SensorAggregator() {}

    public record SensorReading(int sensorId, double celsius) {}

    public enum CompletionStatus {
        COMPLETED, FAILURE_THRESHOLD, TIMED_OUT
    }

    public record AggregationResult(List<SensorReading> readings,
            int totalSensors, int failureCount, CompletionStatus status) {

        public AggregationResult {
            readings = List.copyOf(readings);
            Objects.requireNonNull(status, "status");
        }

        public boolean abortedEarly() {
            return status != CompletionStatus.COMPLETED;
        }
    }
  
    public static final class SensorJoiner
            implements Joiner<SensorReading, AggregationResult, RuntimeException> {

        private final int totalSensors;
        private final int maxFailures;
        private final AtomicInteger failureCount = new AtomicInteger();
        private final Queue<SensorReading> successfulReadings = new ConcurrentLinkedQueue<>();
        private final AtomicBoolean cancellationRequested = new AtomicBoolean();
        private final AtomicReference<Throwable> callbackFailure = new AtomicReference<>();
        
        private boolean submitting;

        public SensorJoiner(int totalSensors, int maxFailures) {
            
            if (totalSensors < 0 || maxFailures <= 0) {
                throw new IllegalArgumentException("Invalid totalSensors or maxFailures");
            }
            
            this.totalSensors = totalSensors;
            this.maxFailures = maxFailures;
        }

        private void beginFork() {
            submitting = true;
        }

        private void endFork() {
            submitting = false;
        }

        private boolean isStopping() {
            return cancellationRequested.get();
        }

        @Override
        public boolean onFork(Subtask<SensorReading> subtask) {
            
            Objects.requireNonNull(subtask, "subtask");
            
            if (!submitting) {
                throw new IllegalStateException("Use the bounded-forking wrapper");
            }
            
            return cancellationRequested.get();
        }

        @Override
        public boolean onComplete(Subtask<SensorReading> subtask) {
            
            Objects.requireNonNull(subtask, "subtask");
            
            try {
                return switch (subtask.state()) {
                    case SUCCESS -> {
                        successfulReadings.add(Objects.requireNonNull(subtask.get(), "reading"));
                        
                        yield false;
                    }
                    case FAILED -> {
                        int failures = failureCount.incrementAndGet();
                        if (failures >= maxFailures) {
                            cancellationRequested.set(true);
                            
                            yield true;
                        }
                        
                        yield false;
                    }
                    case UNAVAILABLE ->
                        throw new IllegalStateException("Unexpected onComplete state");
                };
                
            } catch (RuntimeException | Error e) {
                callbackFailure.compareAndSet(null, e);
                cancellationRequested.set(true);
                
                return true;
            }
        }

        private void throwIfCallbackFailed() {
            
            Throwable failure = callbackFailure.get();
            
            if (failure instanceof RuntimeException e) {
                throw e;
            }
            
            if (failure instanceof Error e) {
                throw e;
            }
        }

        @Override
        public AggregationResult result() {
            
            throwIfCallbackFailed();
            
            CompletionStatus status = failureCount.get() >= maxFailures
                    ? CompletionStatus.FAILURE_THRESHOLD : CompletionStatus.COMPLETED;
            
            return snapshot(status);
        }

        @Override
        public AggregationResult timeout() {
            
            cancellationRequested.set(true);            
            throwIfCallbackFailed();
            
            return snapshot(CompletionStatus.TIMED_OUT);
        }

        private AggregationResult snapshot(CompletionStatus status) {
            
            return new AggregationResult(
                    List.copyOf(successfulReadings), totalSensors,
                    failureCount.get(), status);
        }
    }

    private static final class PermitLease {

        private final Semaphore permits;
        private final Set<PermitLease> outstanding;
        private final AtomicBoolean released = new AtomicBoolean();

        PermitLease(Semaphore permits, Set<PermitLease> outstanding) {
            this.permits = permits;
            this.outstanding = outstanding;
            outstanding.add(this);
        }

        void release() {
            if (released.compareAndSet(false, true)) {
                outstanding.remove(this);
                permits.release();
            }
        }
    }

    private static final class LeaseCleanup implements AutoCloseable {

        private final Set<PermitLease> outstanding;
        private final Semaphore permits;
        private final int maximum;

        LeaseCleanup(Set<PermitLease> outstanding, Semaphore permits, int maximum) {
            this.outstanding = outstanding;
            this.permits = permits;
            this.maximum = maximum;
        }

        @Override
        public void close() {
            
            for (PermitLease lease : outstanding) {
                lease.release();
            }
            
            if (!outstanding.isEmpty() || permits.availablePermits() != maximum) {
                throw new IllegalStateException("Permit accounting invariant corrupted");
            }
        }
    }

    public static AggregationResult collectTemperatures(
            List<Integer> sensorIds, int maxConcurrentRequests, int failureThreshold,
            Duration overallTimeout) throws InterruptedException {

        Objects.requireNonNull(sensorIds, "sensorIds");
        Objects.requireNonNull(overallTimeout, "overallTimeout");
        
        if (maxConcurrentRequests <= 0 || failureThreshold <= 0
                || overallTimeout.isZero() || overallTimeout.isNegative()) {
            throw new IllegalArgumentException("Positive limits and timeout required");
        }

        return collectTemperatures(sensorIds, maxConcurrentRequests,
                failureThreshold, overallTimeout,
                Thread.ofVirtual().name("sensor-poller-", 0).factory());
    }
   
    static AggregationResult collectTemperatures(
            List<Integer> sensorIds, int maxConcurrentRequests,
            int failureThreshold, Duration overallTimeout,
            ThreadFactory threads) throws InterruptedException {
        
        Objects.requireNonNull(sensorIds, "sensorIds");
        Objects.requireNonNull(overallTimeout, "overallTimeout");
        Objects.requireNonNull(threads, "threads");
        
        if (maxConcurrentRequests <= 0 || failureThreshold <= 0
                || overallTimeout.isNegative() || overallTimeout.isZero()) {
            throw new IllegalArgumentException("Positive limits and timeout required");
        }
        
        var joiner = new SensorJoiner(sensorIds.size(), failureThreshold);
        var semaphore = new Semaphore(maxConcurrentRequests);
        Set<PermitLease> outstanding = ConcurrentHashMap.newKeySet();
                
        boolean restoreInterrupt = false;
        try {
            try (var cleanup = new LeaseCleanup(outstanding, semaphore, maxConcurrentRequests); 
                    var scope = StructuredTaskScope.open(joiner,
                    cf -> cf.withThreadFactory(threads)
                            .withName("SensorPollingScope")
                            .withTimeout(overallTimeout))) {

                Throwable submissionProblem = null;
                try {
                    for (Integer value : sensorIds) {
                        
                        int sensorId = Objects.requireNonNull(value, "sensorId");
                        
                        if (scope.isCancelled() || joiner.isStopping()) {
                            break;
                        }
                        
                        if (!acquire(semaphore, scope, joiner)) {
                            break;
                        }

                        var lease = new PermitLease(semaphore, outstanding);
                        if (scope.isCancelled() || joiner.isStopping()) {
                            lease.release();
                            break;
                        }
                        
                        joiner.beginFork();
                        
                        try {
                            scope.fork(() -> {
                                try {
                                    return fetchFromExternalService(sensorId);
                                } finally {
                                    lease.release();
                                }
                            });
                        } finally {
                            joiner.endFork();
                        }                       
                    }
                    
                } catch (InterruptedException | RuntimeException | Error e) {
                    submissionProblem = e;
                }

                if (submissionProblem != null) {
           
                    boolean realInterrupt = submissionProblem instanceof InterruptedException
                            || Thread.currentThread().isInterrupted();
                    Thread.currentThread().interrupt();
                    
                    try {
                        scope.join();
                    } catch (InterruptedException ignored) {                       
                    } catch (RuntimeException | Error secondary) {
                        if (secondary != submissionProblem) {
                            submissionProblem.addSuppressed(secondary);
                        }
                    } finally {                        
                        Thread.interrupted();
                    }
                    
                    restoreInterrupt = realInterrupt;
                    
                    if (submissionProblem instanceof InterruptedException e) {
                        throw e;
                    }
                    
                    if (submissionProblem instanceof RuntimeException e) {
                        throw e;
                    }
                    
                    if (submissionProblem instanceof Error e) {
                        throw e;
                    }
                    
                    throw new AssertionError(submissionProblem);
                }
                return scope.join();
            }
            
        } catch (InterruptedException e) {
            restoreInterrupt = true;
            throw e;
        } finally {
            if (restoreInterrupt) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static boolean acquire(Semaphore permits,
            StructuredTaskScope<SensorReading, AggregationResult, RuntimeException> scope,
            SensorJoiner joiner) throws InterruptedException {

        if (Thread.interrupted()) {
            throw new InterruptedException("Interrupted before semaphore acquisition");
        }
        
        while (!scope.isCancelled() && !joiner.isStopping()) {
            
            if (permits.tryAcquire(25, TimeUnit.MILLISECONDS)) {
                
                if (scope.isCancelled() || joiner.isStopping()) {
                    permits.release();
                    return false;
                }
                
                return true;
            }
        }
        
        return false;
    }

    private static SensorReading fetchFromExternalService(int sensorId)
            throws InterruptedException {
        
        ThreadLocalRandom random = ThreadLocalRandom.current();
        
        Thread.sleep(Duration.ofMillis(random.nextInt(5, 25)));
        
        if (random.nextInt(700) == 0) {
            throw new IllegalStateException("Sensor " + sensorId + " unavailable");
        }
        
        return new SensorReading(sensorId, 18.0 + random.nextDouble(10.0));
    }
}
