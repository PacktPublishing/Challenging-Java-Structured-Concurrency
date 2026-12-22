package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public final class SensorAggregatorTests {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(SensorAggregatorTests.class.getName());

    private static void check(boolean ok, String message) {
        
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) throws Exception {
        
        emptyWorkload();
        rejectedThreadCreation();
        throwingThreadFactory();
        preInterruptedOwner();
        ordinaryWorkload();
        
        logger.info(() -> "SensorAggregatorTests: all checks passed");
    }

    private static void emptyWorkload() throws Exception {
        
        var result = SensorAggregator.collectTemperatures(
                List.of(), 3, 2, Duration.ofSeconds(3));
        
        check(result.status() == SensorAggregator.CompletionStatus.COMPLETED,
                "empty status");
        
        check(result.readings().isEmpty() && result.totalSensors() == 0
                && result.failureCount() == 0 && !result.abortedEarly(), "empty result");
    }

    private static void rejectedThreadCreation() throws Exception {
        
        ThreadFactory rejects = work -> null;
        try {
            SensorAggregator.collectTemperatures(
                    List.of(1), 1, 2, Duration.ofSeconds(3), rejects);
            throw new AssertionError("expected RejectedExecutionException");
        } catch (RejectedExecutionException expected) {
            // Also verifies permit cleanup did not mask rejection
        }
    }

    private static void throwingThreadFactory() throws Exception {
        
        ThreadFactory throwsError = work -> {
            throw new IllegalStateException("deliberate thread-factory failure");
        };
        
        try {
            SensorAggregator.collectTemperatures(
                    List.of(1), 1, 2, Duration.ofSeconds(3), throwsError);
            throw new AssertionError("expected thread-factory exception");
        } catch (IllegalStateException expected) {
            check("deliberate thread-factory failure".equals(expected.getMessage()),
                    "primary failure was obscured");
        }
    }

    private static void preInterruptedOwner() {
        
        AtomicBoolean statusRestored = new AtomicBoolean();
        Thread t = Thread.ofPlatform().start(() -> {
            Thread.currentThread().interrupt();
            
            try {
                SensorAggregator.collectTemperatures(
                        List.of(1), 1, 2, Duration.ofSeconds(3));
                throw new AssertionError("expected interruption");
            } catch (InterruptedException expected) {
                statusRestored.set(Thread.currentThread().isInterrupted());
            }
        });
        
        try {
            t.join(3_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
        
        check(!t.isAlive() && statusRestored.get(), "interrupt status not restored");
    }

    private static void ordinaryWorkload() throws Exception {
        
        var result = SensorAggregator.collectTemperatures(
                List.of(1, 2, 3), 2, 4, Duration.ofSeconds(3));
        
        check(result.totalSensors() == 3, "wrong total");
        check(result.readings().size() + result.failureCount() == 3,
                "missing outcomes in non-cancelled small workload");
    }
}
