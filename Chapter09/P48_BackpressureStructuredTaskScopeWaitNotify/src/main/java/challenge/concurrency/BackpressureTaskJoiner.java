package challenge.concurrency;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

public abstract class BackpressureTaskJoiner<T, R>
        implements StructuredTaskScope.Joiner<T, R, RuntimeException> {

    private static final Logger logger = Logger.getLogger(BackpressureTaskJoiner.class.getName());

    private static final int DEFAULT_MAX_CONCURRENCY = 10;
    private static final int LOG_INTERVAL = 2_500;
    private static final long CANCELLATION_CHECK_MILLIS = 100;

    private enum SubtaskPhase {
        PERMIT_ACQUIRED, RELEASED, COMPLETED_AFTER_RELEASE
    }

    private final Object lock = new Object();
    private final String taskLabel;
    private final int maxConcurrency;
    
    private final Map<StructuredTaskScope.Subtask<T>, SubtaskPhase> subtasks = new IdentityHashMap<>();
    private final ThreadLocal<PermitTicket> currentTicket = new ThreadLocal<>();

    private StructuredTaskScope<T, ?, ?> scope;

    private int activePermits;
    private long acceptedTasks;
    private long completedCallbacks;
    private long backpressureEvents;
    private boolean cancellationRequested;

    private static final class PermitTicket {
        final AtomicBoolean permitAcquired = new AtomicBoolean(false);
        final AtomicBoolean permitReleased = new AtomicBoolean(false);
        StructuredTaskScope.Subtask<?> subtask;
    }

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

        PermitTicket ticket = new PermitTicket();
        currentTicket.set(ticket);
        try {
            return currentScope.fork(wrap(task, ticket));
        } catch (Throwable forkError) {
            // If onFork() acquired a permit before thread creation/startup failed,
            // release it immediately so capacity is never leaked.
            if (ticket.permitAcquired.get()) {
                releasePermitForTicket(ticket);
            }
            markCancelled();
            throw forkError;
        } finally {
            currentTicket.remove();
        }
    }

    private Callable<T> wrap(Callable<T> task, PermitTicket ticket) {
        return () -> {
            try {
                return task.call();
            } finally {
                releasePermitForTicket(ticket);
            }
        };
    }

    @Override
    public final boolean onFork(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        PermitTicket ticket = currentTicket.get();
        if (ticket == null) {
            throw new IllegalStateException(
                    "Subtasks must be forked via BackpressureTaskJoiner.fork(), not scope.fork()");
        }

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

            if (!ticket.permitAcquired.compareAndSet(false, true)) {
                throw new IllegalStateException("Duplicate onFork invocation for the same ticket");
            }

            ticket.subtask = subtask;
            activePermits++;
            acceptedTasks++;
            subtasks.put(subtask, SubtaskPhase.PERMIT_ACQUIRED);
            return false;
        }
    }

    @Override
    public final boolean onComplete(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        synchronized (lock) {
            SubtaskPhase phase = subtasks.get(subtask);
            if (phase == null) {
                throw new IllegalStateException("onComplete called for an untracked subtask");
            }
            if (phase == SubtaskPhase.COMPLETED_AFTER_RELEASE) {
                throw new IllegalStateException("Duplicate onComplete invocation");
            }

            boolean cancel = false;
            boolean threw = false;
            try {
                cancel = handleCompletion(subtask);
                return cancel;
            } catch (Throwable error) {
                threw = true;
                throw error;
            } finally {
                if (cancel || threw) {
                    markCancelled();
                }
                completedCallbacks++;
                if (phase == SubtaskPhase.RELEASED) {
                    subtasks.put(subtask, SubtaskPhase.COMPLETED_AFTER_RELEASE);
                }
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

    @SuppressWarnings("unchecked")
    private void releasePermitForTicket(PermitTicket ticket) {
        if (!ticket.permitReleased.compareAndSet(false, true)) {
            return;
        }

        synchronized (lock) {
            if (activePermits <= 0) {
                throw new IllegalStateException("Permit released without matching acquisition");
            }
            activePermits--;

            if (ticket.subtask != null) {
                StructuredTaskScope.Subtask<T> typedSubtask =
                        (StructuredTaskScope.Subtask<T>) ticket.subtask;
                SubtaskPhase current = subtasks.get(typedSubtask);
                if (current == SubtaskPhase.PERMIT_ACQUIRED) {
                    subtasks.put(typedSubtask, SubtaskPhase.RELEASED);
                }
            }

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

    public final long getAcceptedTasks() {
        synchronized (lock) {
            return acceptedTasks;
        }
    }

    public final long getCompletedCallbacks() {
        synchronized (lock) {
            return completedCallbacks;
        }
    }

    public final int getUncompletedAcceptedTasks() {
        synchronized (lock) {
            return Math.toIntExact(acceptedTasks - completedCallbacks);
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
