package challenge.concurrency;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Semaphore;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

public abstract class BackpressureTaskJoiner<T, R>
        implements StructuredTaskScope.Joiner<T, R, RuntimeException> {

    private static final Logger logger = Logger.getLogger(BackpressureTaskJoiner.class.getName());

    private static final int DEFAULT_MAX_CONCURRENCY = 10;
    private static final int LOG_INTERVAL = 2_500;
    private static final long CANCELLATION_CHECK_MILLIS = 100;

    private final Semaphore permits;
    private final int maxConcurrency;
    private final String taskLabel;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final AtomicInteger pendingCompletions = new AtomicInteger(0);
    private final AtomicLong backpressureEvents = new AtomicLong(0);
    private final Object completionLock = new Object();

    private volatile StructuredTaskScope<T, ?, ?> scope;

    protected BackpressureTaskJoiner() {
        this("Task", DEFAULT_MAX_CONCURRENCY);
    }

    protected BackpressureTaskJoiner(int maxConcurrency) {
        this("Task", maxConcurrency);
    }

    protected BackpressureTaskJoiner(String taskLabel, int maxConcurrency) {
        if (maxConcurrency <= 0) {
            throw new IllegalArgumentException("maxConcurrency must be positive");
        }

        this.taskLabel = Objects.requireNonNull(taskLabel, "taskLabel");
        this.maxConcurrency = maxConcurrency;
        this.permits = new Semaphore(maxConcurrency);
    }

    public final synchronized void bindScope(StructuredTaskScope<T, ?, ?> scope) {
        Objects.requireNonNull(scope, "scope");

        if (this.scope != null) {
            throw new IllegalStateException("Joiner is already bound to a scope");
        }

        this.scope = scope;
    }

    public final StructuredTaskScope.Subtask<T> fork(Callable<T> task) {
        Objects.requireNonNull(task, "task");

        StructuredTaskScope<T, ?, ?> currentScope = this.scope;
        if (currentScope == null) {
            throw new IllegalStateException("Call bindScope() before forking subtasks");
        }

        return currentScope.fork(wrap(task));
    }

    private Callable<T> wrap(Callable<T> task) {
        return () -> {
            try {
                return task.call();
            } finally {
                permits.release();
            }
        };
    }

    protected final void cancelBackpressure() {
        cancelled.set(true);
    }

    private boolean shouldCancel(StructuredTaskScope<T, ?, ?> currentScope) {
        return cancelled.get()
                || currentScope.isCancelled()
                || Thread.currentThread().isInterrupted();
    }

    @Override
    public final boolean onFork(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        StructuredTaskScope<T, ?, ?> currentScope = this.scope;
        if (currentScope == null) {
            throw new IllegalStateException("Call bindScope() before forking subtasks");
        }

        if (shouldCancel(currentScope)) {
            return true;
        }

        boolean acquired = permits.tryAcquire();

        if (!acquired) {
            logBackpressure();

            while (!shouldCancel(currentScope)) {
                try {
                    if (permits.tryAcquire(CANCELLATION_CHECK_MILLIS, TimeUnit.MILLISECONDS)) {
                        acquired = true;
                        break;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    cancelBackpressure();
                    return true;
                }
            }
        }

        if (!acquired) {
            return true;
        }

        if (shouldCancel(currentScope)) {
            permits.release();
            return true;
        }

        pendingCompletions.incrementAndGet();
        return false;
    }

    @Override
    public final boolean onComplete(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        synchronized (completionLock) {
            if (pendingCompletions.get() <= 0) {
                throw new IllegalStateException("Invalid pending completion counter");
            }

            boolean cancel = false;

            try {
                cancel = handleCompletion(subtask);
                return cancel;
            } catch (RuntimeException | Error e) {
                cancelBackpressure();
                throw e;
            } finally {
                if (cancel) {
                    cancelBackpressure();
                }

                pendingCompletions.decrementAndGet();
            }
        }
    }

    @Override
    public R timeout() {
        cancelBackpressure();
        throw new RuntimeException(new StructuredTaskScope.CancelledByTimeoutException());
    }

    protected boolean handleCompletion(StructuredTaskScope.Subtask<T> subtask) {
        return false;
    }

    private void logBackpressure() {
        long events = backpressureEvents.incrementAndGet();

        if (events == 1) {
            logger.info(() -> String.format(
                    "[%s] Backpressure activated (max %d concurrent tasks)",
                    taskLabel, maxConcurrency));
        } else if (events % LOG_INTERVAL == 0) {
            logger.info(() -> String.format(
                    "[%s] Backpressure active: %,d capacity waits (max %d in-flight)",
                    taskLabel, events, maxConcurrency));
        }
    }

    public final long getBackpressureEvents() {
        return backpressureEvents.get();
    }

    public final boolean isCancellationRequested() {
        return cancelled.get();
    }

    public final int getAvailablePermits() {
        return permits.availablePermits();
    }

    public final int getPendingCompletions() {
        return pendingCompletions.get();
    }

    public final int getMaxConcurrency() {
        return maxConcurrency;
    }
}
