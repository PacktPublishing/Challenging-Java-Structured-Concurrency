package challenge.concurrency;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Scope-owned resource joiners. Usage: try (var joiner = ...; var scope =
 * StructuredTaskScope.open(joiner)) { scope.fork(joiner.track(...)); ... }
 * Every successful acquisition MUST be returned through track(), and a
 * transferred result MUST be closed by its caller.
 * Requires JDK 27 preview structured-concurrency API.
 */
public final class CloseableJoiners {

    private CloseableJoiners() {
    }

    public static <T extends AutoCloseable> FirstAutoCloseableJoiner<T>
            anySuccessfulCloseable() {
        return anySuccessfulCloseable(Throwable::printStackTrace);
    }

    public static <T extends AutoCloseable> FirstAutoCloseableJoiner<T>
            anySuccessfulCloseable(Consumer<? super Exception> onCloseError) {
        return new FirstAutoCloseableJoiner<>(onCloseError);
    }

    public static <T extends AutoCloseable> AllAutoCloseableJoiner<T>
            allSuccessfulCloseable() {
        return allSuccessfulCloseable(Throwable::printStackTrace);
    }

    public static <T extends AutoCloseable> AllAutoCloseableJoiner<T>
            allSuccessfulCloseable(Consumer<? super Exception> onCloseError) {
        return new AllAutoCloseableJoiner<>(onCloseError);
    }

    private static final class ResourceRegistry<T extends AutoCloseable>
            implements AutoCloseable {

        // Keep all identities, including transferred ones. A late duplicate
        // must NEVER be mistaken for a newly acquired unowned resource.
        private enum Ownership { OWNED, TRANSFERRED, CLOSED }

        private final IdentityHashMap<T, Ownership> resources = new IdentityHashMap<>();
        private final Consumer<? super Exception> onCloseError;
        private boolean closed;

        private ResourceRegistry(Consumer<? super Exception> onCloseError) {
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        private synchronized void register(T resource) {
            Objects.requireNonNull(resource, "A successful subtask returned null");
            if (resources.containsKey(resource)) {
                throw new IllegalStateException(
                        "Resource identity was already registered or transferred");
            }
            if (closed) {
                throw new IllegalStateException("Resource registry already closed");
            }
            resources.put(resource, Ownership.OWNED);
        }

        // Failure handling is centralized in track(): register() never closes.
        // Inspect and decide under the same monitor as registration/transfer.
        private void cleanupFailedRegistration(T resource, Throwable original) {
            boolean unregistered;
            synchronized (this) {
                // If an independent subtask already registered this identity,
                // never close it here, even when the registry has closed.
                unregistered = !resources.containsKey(resource);
            }
            if (unregistered) {
                try {
                    closeAll(List.of(resource), onCloseError);
                } catch (Throwable closeFailure) {
                    if (closeFailure != original) {
                        try {
                            original.addSuppressed(closeFailure);
                        } catch (Throwable suppressionError) {
                            // Preserve the original failure if diagnostic
                            // attachment itself encounters a secondary failure.
                        }
                    }
                }
            }
        }

        private synchronized void transfer(T resource) {
            if (closed || resources.get(resource) != Ownership.OWNED) {
                throw new IllegalStateException("Resource is not owned by the registry");
            }
            resources.put(resource, Ownership.TRANSFERRED);
        }

        private synchronized void transferAll(List<T> acquired) {
            if (closed) {
                throw new IllegalStateException("Resource registry already closed");
            }
            IdentityHashMap<T, Boolean> seen = new IdentityHashMap<>();
            for (T resource : acquired) {
                if (seen.put(resource, Boolean.TRUE) != null) {
                    throw new IllegalStateException("Duplicate result resource identity");
                }
                if (resources.get(resource) != Ownership.OWNED) {
                    throw new IllegalStateException("Result resource is not owned by the registry");
                }
            }
            // Changing enum values of existing keys does not allocate new entries.
            for (T resource : acquired) {
                resources.put(resource, Ownership.TRANSFERRED);
            }
        }

        @Override
        public void close() {
            List<T> remaining = new ArrayList<>();
            synchronized (this) {
                if (closed) {
                    return;
                }
                // Prepare the snapshot BEFORE marking the registry closed.
                for (var entry : resources.entrySet()) {
                    if (entry.getValue() == Ownership.OWNED) {
                        remaining.add(entry.getKey());
                    }
                }
                closed = true;
                for (T resource : remaining) {
                    resources.put(resource, Ownership.CLOSED);
                }
            }
            // Do not hold registry monitor while running arbitrary close().
            closeAll(remaining, onCloseError);
        }
    }

    public abstract static class CloseableJoiner<T extends AutoCloseable, R>
            implements Joiner<T, R, ExecutionException>, AutoCloseable {

        private final ResourceRegistry<T> registry;

        private CloseableJoiner(Consumer<? super Exception> onCloseError) {
            registry = new ResourceRegistry<>(onCloseError);
        }

        public final Callable<T> track(Callable<T> task) {
            Objects.requireNonNull(task);
            return () -> {
                T acquired = Objects.requireNonNull(task.call(),
                        "A successful subtask returned null");
                // register() assumes custody or closes this uniquely acquired
                // resource on failure. It never closes a known shared identity.
                try {
                    registry.register(acquired);
                } catch (Throwable registrationFailure) {
                    // Also covers exceptions raised at monitor entry, before
                    // register() executes any Java statement.
                    try {
                        registry.cleanupFailedRegistration(acquired, registrationFailure);
                    } catch (Throwable cleanupFailure) {
                        if (cleanupFailure != registrationFailure) {
                            try {
                                registrationFailure.addSuppressed(cleanupFailure);
                            } catch (Throwable ignored) {
                                // Do not replace the original failure.
                            }
                        }
                    }
                    throw registrationFailure;
                }
                return acquired;
            };
        }

        protected final void transfer(T resource) {
            registry.transfer(resource);
        }

        protected final void transferAll(List<T> resources) {
            registry.transferAll(resources);
        }

        @Override
        public final void close() {
            registry.close();
        }
    }

    public static final class FirstAutoCloseableJoiner<T extends AutoCloseable>
            extends CloseableJoiner<T, T> {

        private final AtomicReference<T> winner = new AtomicReference<>();
        private final ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();

        private FirstAutoCloseableJoiner(Consumer<? super Exception> onCloseError) {
            super(onCloseError);
        }

        @Override
        public boolean onComplete(Subtask<T> subtask) {
            return switch (subtask.state()) {
                case SUCCESS -> winner.compareAndSet(null, subtask.get());
                case FAILED -> {
                    failures.add(subtask.exception());
                    yield false;
                }
                case UNAVAILABLE -> false;
            };
        }

        @Override
        public T result() throws ExecutionException {
            T value = winner.get();
            if (value != null) {
                transfer(value);
                return value;
            }
            Throwable first = failures.poll();
            if (first == null) {
                throw new ExecutionException(
                        new NoSuchElementException("No subtasks completed successfully"));
            }
            ExecutionException ex = new ExecutionException("All subtasks failed", first);
            Throwable next;
            while ((next = failures.poll()) != null) {
                if (next != first) {
                    ex.addSuppressed(next);
                }
            }
            throw ex;
        }

        @Override
        public T timeout() throws ExecutionException {
            T value = winner.get();
            if (value != null) {
                transfer(value);
                return value;
            }
            throw new ExecutionException(new CancelledByTimeoutException());
        }
    }

    public static final class AllAutoCloseableJoiner<T extends AutoCloseable>
            extends CloseableJoiner<T, CloseableGroup<T>> {

        // onFork runs on the owner thread, so insertion order is fork order.
        private final ConcurrentLinkedQueue<Subtask<T>> subtasks = new ConcurrentLinkedQueue<>();
        private final AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        private final Consumer<? super Exception> onCloseError;

        private AllAutoCloseableJoiner(Consumer<? super Exception> onCloseError) {
            super(onCloseError);
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        @Override
        public boolean onFork(Subtask<T> subtask) {
            subtasks.add(subtask);
            return false;
        }

        @Override
        public boolean onComplete(Subtask<T> subtask) {
            return switch (subtask.state()) {
                case SUCCESS -> false;
                case FAILED -> {
                    firstFailure.compareAndSet(null, subtask.exception());
                    yield true;
                }
                case UNAVAILABLE -> false;
            };
        }

        @Override
        public CloseableGroup<T> result() throws ExecutionException {
            Throwable failure = firstFailure.get();
            if (failure != null) {
                throw new ExecutionException(failure);
            }
            List<T> results = new ArrayList<>(subtasks.size());
            for (Subtask<T> subtask : subtasks) {
                if (subtask.state() != Subtask.State.SUCCESS) {
                    throw new ExecutionException(new IllegalStateException(
                            "Not all subtasks completed successfully"));
                }
                results.add(subtask.get());
            }
            CloseableGroup<T> group = new CloseableGroup<>(results, onCloseError);
            transferAll(results);
            return group;
        }

        @Override
        public CloseableGroup<T> timeout() throws ExecutionException {
            throw new ExecutionException(new CancelledByTimeoutException());
        }
    }

    public static final class CloseableGroup<T extends AutoCloseable>
            implements AutoCloseable {

        private final List<T> resources;
        private final Consumer<? super Exception> onCloseError;
        private boolean closed;

        private CloseableGroup(List<T> resources,
                Consumer<? super Exception> onCloseError) {
            this.resources = Collections.unmodifiableList(new ArrayList<>(resources));
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        public List<T> resources() {
            return resources;
        }

        @Override
        public void close() {
            synchronized (this) {
                if (closed) {
                    return;
                }
                closed = true;
            }
            closeAll(resources, onCloseError);
        }
    }

    private static void closeAll(List<? extends AutoCloseable> resources,
            Consumer<? super Exception> onCloseError) {
        IdentityHashMap<AutoCloseable, Boolean> seen = new IdentityHashMap<>();
        List<Throwable> failures = new ArrayList<>();
        int closeFailures = 0;
        int handlerFailures = 0;
        boolean interrupted = Thread.currentThread().isInterrupted();
        try {
            for (AutoCloseable resource : resources) {
                if (resource == null || seen.put(resource, Boolean.TRUE) != null) {
                    continue;
                }
                try {
                    resource.close();
                } catch (Throwable error) {
                    closeFailures++;
                    failures.add(error);
                    if (error instanceof InterruptedException) {
                        interrupted = true;
                    }
                    if (error instanceof Exception exception) {
                        try {
                            onCloseError.accept(exception);
                        } catch (Throwable handlerError) {
                            handlerFailures++;
                            failures.add(handlerError);
                            if (handlerError instanceof InterruptedException) {
                                interrupted = true;
                            }
                        }
                    }
                }
            }
            if (!failures.isEmpty()) {
                IllegalStateException ex = new IllegalStateException(
                        "Failed to close " + closeFailures + " resource(s); error handler failed "
                        + handlerFailures + " time(s)");
                for (Throwable failure : failures) {
                    ex.addSuppressed(failure);
                }
                throw ex;
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
