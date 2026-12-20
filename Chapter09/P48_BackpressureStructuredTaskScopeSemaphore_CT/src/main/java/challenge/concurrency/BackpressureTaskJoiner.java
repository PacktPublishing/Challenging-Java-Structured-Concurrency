package challenge.concurrency;

import java.util.IdentityHashMap;
import java.util.Map;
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

    private enum SubtaskPhase {
        PERMIT_ACQUIRED,
        RELEASED,
        COMPLETED_AFTER_RELEASE
    }

    private final Semaphore permits;
    private final int maxConcurrency;
    private final String taskLabel;

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final AtomicInteger activePermits = new AtomicInteger(0);
    private final AtomicInteger waitingCount = new AtomicInteger(0);
    private final AtomicLong acceptedTasks = new AtomicLong(0);
    private final AtomicLong completedCallbacks = new AtomicLong(0);
    private final AtomicLong backpressureEvents = new AtomicLong(0);

    private final Object stateLock = new Object();
    private final Map<StructuredTaskScope.Subtask<T>, SubtaskPhase> subtasks = new IdentityHashMap<>();
    private final ThreadLocal<PermitTicket> currentTicket = new ThreadLocal<>();

    private volatile StructuredTaskScope<T, ?, ?> scope;

    private static final class PermitTicket {

        final AtomicBoolean permitAcquired = new AtomicBoolean(false);
        final AtomicBoolean permitReleased = new AtomicBoolean(false);
        StructuredTaskScope.Subtask<?> subtask;
    }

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

        PermitTicket ticket = new PermitTicket();
        currentTicket.set(ticket);
        try {
            return currentScope.fork(wrap(task, ticket));
        } catch (Throwable forkError) {
            // Roll back permit if onFork() acquired one before thread creation/startup failed.
            if (ticket.permitAcquired.get()) {
                releasePermitForTicket(ticket);
            }
            cancelBackpressure();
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

    protected final void cancelBackpressure() {
        if (cancelled.compareAndSet(false, true)) {
            // Unpark every thread currently blocked in permits.tryAcquire(...)
            // cleanly via Semaphore permits, without synthetic thread interrupts.
            int waiters = waitingCount.get();
            if (waiters > 0) {
                permits.release(waiters);
            }
        }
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

        PermitTicket ticket = currentTicket.get();
        if (ticket == null) {
            throw new IllegalStateException(
                    "Subtasks must be forked via BackpressureTaskJoiner.fork(), not scope.fork()");
        }

        if (shouldCancel(currentScope)) {
            return true;
        }

        boolean acquired = permits.tryAcquire();

        if (!acquired) {
            logBackpressure();
            waitingCount.incrementAndGet();
            try {
                // Re-check cancellation after registering as a waiter so we never
                // miss a concurrent cancelBackpressure() permit release.
                if (cancelled.get()) {
                    permits.release();
                }

                while (!shouldCancel(currentScope)) {
                    try {
                        if (permits.tryAcquire(CANCELLATION_CHECK_MILLIS, TimeUnit.MILLISECONDS)) {
                            acquired = true;
                            break;
                        }
                    } catch (InterruptedException e) {
                        // 100% guaranteed to be a genuine external interruption.
                        Thread.currentThread().interrupt();
                        cancelBackpressure();
                        return true;
                    }
                }
            } finally {
                waitingCount.decrementAndGet();
            }
        }

        if (!acquired) {
            return true;
        }

        if (shouldCancel(currentScope)) {
            if (!cancelled.get()) {
                permits.release();
            }
            return true;
        }

        if (!ticket.permitAcquired.compareAndSet(false, true)) {
            permits.release();
            throw new IllegalStateException("Duplicate onFork invocation for the same ticket");
        }

        ticket.subtask = subtask;
        activePermits.incrementAndGet();
        synchronized (stateLock) {
            subtasks.put(subtask, SubtaskPhase.PERMIT_ACQUIRED);
        }
        acceptedTasks.incrementAndGet();

        return false;
    }

    @Override
    public final boolean onComplete(StructuredTaskScope.Subtask<T> subtask) {
        Objects.requireNonNull(subtask, "subtask");

        synchronized (stateLock) {
            SubtaskPhase phase = subtasks.get(subtask);
            if (phase == null) {
                throw new IllegalStateException("onComplete called for an untracked subtask");
            }
            if (phase == SubtaskPhase.COMPLETED_AFTER_RELEASE) {
                throw new IllegalStateException("Duplicate onComplete invocation");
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
                completedCallbacks.incrementAndGet();
                if (phase == SubtaskPhase.RELEASED) {
                    subtasks.put(subtask, SubtaskPhase.COMPLETED_AFTER_RELEASE);
                }
            }
        }
    }

    @Override
    public R timeout() {
        cancelBackpressure();
        throw new RuntimeException(new StructuredTaskScope.CancelledByTimeoutException());
    }

    @SuppressWarnings("unchecked")
    private void releasePermitForTicket(PermitTicket ticket) {
        if (!ticket.permitReleased.compareAndSet(false, true)) {
            return;
        }

        activePermits.decrementAndGet();
        if (!cancelled.get()) {
            permits.release();
        }

        if (ticket.subtask != null) {
            synchronized (stateLock) {
                StructuredTaskScope.Subtask<T> typedSubtask
                        = (StructuredTaskScope.Subtask<T>) ticket.subtask;
                SubtaskPhase current = subtasks.get(typedSubtask);
                if (current == SubtaskPhase.PERMIT_ACQUIRED) {
                    subtasks.put(typedSubtask, SubtaskPhase.RELEASED);
                }
            }
        }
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
        return cancelled.get() ? 0 : Math.max(0, maxConcurrency - activePermits.get());
    }

    public final int getActivePermits() {
        return activePermits.get();
    }

    public final long getAcceptedTasks() {
        return acceptedTasks.get();
    }

    public final long getCompletedCallbacks() {
        return completedCallbacks.get();
    }

    public final int getUncompletedAcceptedTasks() {
        return Math.toIntExact(acceptedTasks.get() - completedCallbacks.get());
    }

    public final int getMaxConcurrency() {
        return maxConcurrency;
    }
}
