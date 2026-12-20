package challenge.concurrency;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.StructuredTaskScope;
import java.util.logging.Logger;

public abstract class BackpressureTaskJoiner<T, R>
        implements StructuredTaskScope.Joiner<T, R, RuntimeException> {

    private static final Logger logger = Logger.getLogger(BackpressureTaskJoiner.class.getName());

    private static final int DEFAULT_MAX_CONCURRENCY = 10;
    private static final int LOG_INTERVAL = 2_500;
    private static final long CANCELLATION_CHECK_MILLIS = 100;

    private final Object lock = new Object();
    private final String taskLabel;
    private final int maxConcurrency;

    private StructuredTaskScope<T, ?, ?> scope;

    private int activePermits;
    private int pendingCompletions;
    private long backpressureEvents;
    private boolean cancellationRequested;

    protected BackpressureTaskJoiner() {
        this("Task", DEFAULT_MAX_CONCURRENCY);
    }

    protected BackpressureTaskJoiner(String taskLabel, int maxConcurrency) {
        if (maxConcurrency <= 0) {
            throw new IllegalArgumentException("maxConcurrency must be positive");
        }
        this.taskLabel = Objects.requireNonNull(taskLabel, "taskLabel");
        this.maxConcurrency = maxConcurrency;
    }

    public final void bindScope(StructuredTaskScope<T, ?, ?> scope) {
        
        Objects.requireNonNull(scope, "scope");
        
        synchronized (lock) {
            if (this.scope != null) {
                throw new IllegalStateException("Joiner is already bound to a scope");
            }
            this.scope = scope;
        }        
    }
  
    public final StructuredTaskScope.Subtask<T> fork(Callable<T> task) {
        
        Objects.requireNonNull(task, "task");
        StructuredTaskScope<T, ?, ?> currentScope;
        
        synchronized (lock) {
            currentScope = this.scope;
        }
        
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
                releasePermit();
            }
        };
    }

    @Override
    public final boolean onFork(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        synchronized (lock) {
            StructuredTaskScope<T, ?, ?> currentScope = scope;
            if (currentScope == null) {
                throw new IllegalStateException("Call bindScope() before forking subtasks");
            }

            if (shouldCancel(currentScope)) {
                return true;
            }

            if (activePermits >= maxConcurrency) {
                logBackpressure();
            }

            while (activePermits >= maxConcurrency) {
                if (shouldCancel(currentScope)) {
                    return true;
                }

                try {
                    lock.wait(CANCELLATION_CHECK_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    markCancelled();
                    return true;
                }
            }

            if (shouldCancel(currentScope)) {
                return true;
            }

            activePermits++;
            pendingCompletions++;
            return false;
        }
    }

    @Override
    public final boolean onComplete(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        synchronized (lock) {
            if (pendingCompletions <= 0) {
                throw new IllegalStateException("Invalid pending completion counter");
            }

            boolean cancel = false;
            try {
                cancel = handleCompletion(subtask);
                return cancel;
            } finally {
                if (cancel) {
                    markCancelled();
                }
                pendingCompletions--;
            }
        }
    }

    @Override
    public R timeout() {
        markCancelled();
        throw new RuntimeException(new StructuredTaskScope.CancelledByTimeoutException());
    }

    protected final void markCancelled() {
        synchronized (lock) {
            cancellationRequested = true;
            lock.notifyAll();
        }
    }

    private void releasePermit() {
        synchronized (lock) {
            if (activePermits <= 0) {
                throw new IllegalStateException("Permit released without matching acquisition");
            }
            activePermits--;
            lock.notifyAll();
        }
    }

    protected boolean handleCompletion(StructuredTaskScope.Subtask<T> subtask) {
        return false;
    }

    private boolean shouldCancel(StructuredTaskScope<?, ?, ?> currentScope) {
        return cancellationRequested
                || currentScope.isCancelled()
                || Thread.currentThread().isInterrupted();
    }

    private void logBackpressure() {
        backpressureEvents++;

        if (backpressureEvents == 1) {
            logger.info(() -> String.format(
                    "[%s] Backpressure activated (max %d concurrent tasks)",
                    taskLabel, maxConcurrency));
        } else if (backpressureEvents % LOG_INTERVAL == 0) {
            long events = backpressureEvents;
            logger.info(() -> String.format(
                    "[%s] Backpressure active: %,d capacity waits (max %d in-flight)",
                    taskLabel, events, maxConcurrency));
        }
    }

    public final long getBackpressureEvents() {
        synchronized (lock) {
            return backpressureEvents;
        }
    }

    public final int getActivePermits() {
        synchronized (lock) {
            return activePermits;
        }
    }

    public final int getPendingCompletions() {
        synchronized (lock) {
            return pendingCompletions;
        }
    }

    public final int getMaxConcurrency() {
        synchronized (lock) {
            return maxConcurrency;
        }
    }

    public final boolean isCancellationRequested() {
        synchronized (lock) {
            return cancellationRequested;
        }
    }
}
