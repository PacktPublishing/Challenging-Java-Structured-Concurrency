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

public final class CloseableJoiners {

    private CloseableJoiners() {}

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

        private final IdentityHashMap<T, Boolean> resources = new IdentityHashMap<>();
        private final Consumer<? super Exception> onCloseError;

        private boolean closed;

        private ResourceRegistry(Consumer<? super Exception> onCloseError) {
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        private void register(T resource) {
            Objects.requireNonNull(resource, "A successful subtask returned null");

            synchronized (this) {

                if (!closed) {
                    if (resources.containsKey(resource)) {
                        throw new IllegalStateException("Resource is already registered");
                    }

                    resources.put(resource, Boolean.TRUE);
                    return;
                }
            }

            // The registry is closed. The resource cannot escape without
            // being closed. Cleanup executes outside the registry lock.
            try {
                closeAll(List.of(resource), onCloseError);
            } catch (Throwable error) {
                IllegalStateException ex = new IllegalStateException("Resource registry already closed");

                ex.addSuppressed(error);
                throw ex;
            }

            throw new IllegalStateException("Resource registry already closed");
        }

        private synchronized void transfer(T resource) {
            
            if (!resources.containsKey(resource)) {
                throw new IllegalStateException("Resource is not registered");
            }

            resources.remove(resource);
        }

        private synchronized void transferAll(List<T> acquired) {

            // Verify every resource before modifying the registry.
            IdentityHashMap<T, Boolean> seen = new IdentityHashMap<>();

            for (T resource : acquired) {
                if (seen.put(resource, Boolean.TRUE) != null) {
                    throw new IllegalStateException("Duplicate resource identity");
                }

                if (!resources.containsKey(resource)) {
                    throw new IllegalStateException(   "Resource is not registered");
                }
            }

            // Transfer ownership atomically with respect to the registry.
            for (T resource : acquired) {
                resources.remove(resource);
            }
        }

        @Override
        public void close() {
            List<T> remaining;

            synchronized (this) {
                if (closed) {
                    return;
                }

                closed = true;
                remaining = new ArrayList<>(resources.keySet());
                resources.clear();
            }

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
                T resource = Objects.requireNonNull(task.call(), "A successful subtask returned null");

                registry.register(resource);
                return resource;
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

        private final ConcurrentLinkedQueue<Throwable> failures
                = new ConcurrentLinkedQueue<>();

        private FirstAutoCloseableJoiner(Consumer<? super Exception> onCloseError) {
            super(onCloseError);
        }

        @Override
        public boolean onComplete(Subtask<T> subtask) {
            
            switch (subtask.state()) {
                case SUCCESS -> {
                    T value = subtask.get();
                    return winner.compareAndSet(null, value);
                }
                case FAILED -> {
                    failures.add(subtask.exception());
                    return false;
                }
                case UNAVAILABLE -> {
                    return false;
                }
            }

            return false;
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

        private final ConcurrentLinkedQueue<Subtask<T>> subtasks
                = new ConcurrentLinkedQueue<>();

        private final AtomicReference<Throwable> firstFailure
                = new AtomicReference<>();

        private final Consumer<? super Exception> onCloseError;

        private AllAutoCloseableJoiner(
                Consumer<? super Exception> onCloseError) {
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
            
            switch (subtask.state()) {
                case SUCCESS -> {
                    return false;
                }
                case FAILED -> {
                    firstFailure.compareAndSet(null, subtask.exception());
                    return true;
                }
                case UNAVAILABLE -> {
                    return false;
                }
            }

            return false;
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
                    throw new ExecutionException(
                            new IllegalStateException("Not all subtasks completed successfully"));
                }

                results.add(subtask.get());
            }

            // Construct the group before transferring ownership.
            // If construction fails, the registry retains its resources.
            CloseableGroup<T> group = new CloseableGroup<>(results, onCloseError);

            // Validate and transfer every resource atomically.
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

        private CloseableGroup(List<T> resources, Consumer<? super Exception> onCloseError) {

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
