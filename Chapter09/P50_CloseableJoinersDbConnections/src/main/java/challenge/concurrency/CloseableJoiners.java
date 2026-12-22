package challenge.concurrency;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class CloseableJoiners {

    private static final int MAX_SUPPRESSED_FAILURES = 16;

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

        private static final class WeakIdentityKey<T> extends WeakReference<T> {
            private final int hash;

            private WeakIdentityKey(T referent, ReferenceQueue<T> queue) {
                super(referent, queue);
                this.hash = System.identityHashCode(referent);
            }

            @Override
            public int hashCode() {
                return hash;
            }

            @Override
            public boolean equals(Object obj) {
                
                if (this == obj) {
                    return true;
                }
                
                if (!(obj instanceof WeakIdentityKey<?> other)) {
                    return false;
                }
                
                T current = get();
                return current != null && current == other.get();
            }
        }

        private final IdentityHashMap<T, Boolean> owned = new IdentityHashMap<>();
        private final Map<WeakIdentityKey<T>, Boolean> transferred = new HashMap<>();
        private final ReferenceQueue<T> refQueue = new ReferenceQueue<>();
        private final Consumer<? super Exception> onCloseError;
        private boolean closed;

        private ResourceRegistry(Consumer<? super Exception> onCloseError) {
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        private void expungeStaleEntries() {
            
            Reference<? extends T> ref;
            while ((ref = refQueue.poll()) != null) {
                transferred.remove(ref);
            }
        }

        private boolean isTracked(T resource) {
            
            if (owned.containsKey(resource)) {
                return true;
            }
            
            expungeStaleEntries();
            
            return transferred.containsKey(new WeakIdentityKey<>(resource, null));
        }

        private synchronized void register(T resource) {
            
            Objects.requireNonNull(resource, "A successful subtask returned null");
            
            if (closed) {
                throw new IllegalStateException("Resource registry already closed");
            }
            
            if (isTracked(resource)) {
                throw new IllegalStateException("Resource identity was already registered or transferred");
            }
            
            owned.put(resource, Boolean.TRUE);
        }

        private void cleanupFailedRegistration(T resource, Throwable original) {
            
            boolean unregistered;
            
            synchronized (this) {
                unregistered = !isTracked(resource);
            }
            
            if (unregistered) {
                try {
                    closeAll(List.of(resource), onCloseError);
                } catch (Throwable closeFailure) {
                    if (closeFailure != original) {
                        try {
                            original.addSuppressed(closeFailure);
                        } catch (Throwable suppressionError) {}
                    }
                }
            }
        }

        private synchronized void transfer(T resource) {
            
            if (closed || owned.remove(resource) == null) {
                throw new IllegalStateException("Resource is not owned by the registry");
            }
            
            expungeStaleEntries();
            
            transferred.put(new WeakIdentityKey<>(resource, refQueue), Boolean.TRUE);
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
                
                if (!owned.containsKey(resource)) {
                    throw new IllegalStateException("Result resource is not owned by the registry");
                }
            }
            
            expungeStaleEntries();
            
            for (T resource : acquired) {
                owned.remove(resource);
                transferred.put(new WeakIdentityKey<>(resource, refQueue), Boolean.TRUE);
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
                
                remaining = new ArrayList<>(owned.keySet());
                
                owned.clear();
                transferred.clear();
                
                while (refQueue.poll() != null) {
                   // Drain queue so GC can do its job
                }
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
                
                T acquired = Objects.requireNonNull(task.call(), "A successful subtask returned null");
                
                try {
                    registry.register(acquired);
                } catch (Throwable registrationFailure) {
                    
                    try {
                        registry.cleanupFailedRegistration(acquired, registrationFailure);
                    } catch (Throwable cleanupFailure) {
                        
                        if (cleanupFailure != registrationFailure) {
                            try {
                                registrationFailure.addSuppressed(cleanupFailure);
                            } catch (Throwable ignored) {}
                        }
                    }
                    
                    throw registrationFailure;
                }
                
                return acquired;
            };
        }

        public final Subtask<T> forkTracked(StructuredTaskScope<? super T, ?, ?> scope, Callable<T> task) {
            
            Objects.requireNonNull(scope);
            
            return scope.fork(track(task));
        }

        protected final void transfer(T resource) {
            registry.transfer(resource);
        }

        protected final void transferAll(List<T> resources) {
            registry.transferAll(resources);
        }

        protected void onJoinerClose() {}

        @Override
        public final void close() {
            
            try {
                onJoinerClose();
            } finally {
                registry.close();
            }
        }
    }

    public static final class FirstAutoCloseableJoiner<T extends AutoCloseable>
            extends CloseableJoiner<T, T> {

        private final AtomicReference<T> winner = new AtomicReference<>();
        private final AtomicBoolean winnerObserved = new AtomicBoolean();
        private final AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        private final ConcurrentLinkedQueue<Throwable> suppressedFailures =
                new ConcurrentLinkedQueue<>();
        private final AtomicInteger failureCount = new AtomicInteger();

        private FirstAutoCloseableJoiner(Consumer<? super Exception> onCloseError) {
            super(onCloseError);
        }

        @Override
        public boolean onComplete(Subtask<T> subtask) {
            
            return switch (subtask.state()) {
                
                case SUCCESS -> {
                    if (winnerObserved.compareAndSet(false, true)) {
                        winner.set(subtask.get());
                        clearFailures();
                        
                        yield true;
                    }
                    
                    yield false;
                }
                case FAILED -> {
                    if (!winnerObserved.get()) {
                        
                        Throwable ex = subtask.exception();
                        
                        if (!firstFailure.compareAndSet(null, ex)
                                && failureCount.incrementAndGet() <= MAX_SUPPRESSED_FAILURES) {
                            suppressedFailures.add(ex);
                        }
                    }
                    
                    yield false;
                }
                case UNAVAILABLE -> false;
            };
        }

        @Override
        public T result() throws ExecutionException {
            
            T value = winner.getAndSet(null);
            
            if (value != null) {
                clearFailures();
                transfer(value);
                return value;
            }
            
            if (winnerObserved.get()) {
                throw new IllegalStateException("Resource is not owned by the registry");
            }
            
            Throwable first = firstFailure.getAndSet(null);
            
            if (first == null) {
                
                clearFailures();
                throw new ExecutionException(
                        new NoSuchElementException("No subtasks completed successfully"));
            }
            
            ExecutionException ex = new ExecutionException("All subtasks failed", first);
            
            Throwable next;
            
            while ((next = suppressedFailures.poll()) != null) {
            
                if (next != first) {
                    ex.addSuppressed(next);
                }
            }
            
            int dropped = failureCount.getAndSet(0) - MAX_SUPPRESSED_FAILURES;
            if (dropped > 0) {
                ex.addSuppressed(new IllegalStateException(dropped + " additional subtask failure(s) omitted"));
            }
            
            throw ex;
        }

        @Override
        public T timeout() throws ExecutionException {
            
            clearFailures();
            
            T value = winner.getAndSet(null);
            
            if (value != null) {
                transfer(value);
                return value;
            }
            
            if (winnerObserved.get()) {
                throw new IllegalStateException("Resource is not owned by the registry");
            }
            
            throw new ExecutionException(new CancelledByTimeoutException());
        }

        @Override
        protected void onJoinerClose() {
            
            winner.set(null);
            
            clearFailures();
        }

        private void clearFailures() {
            
            firstFailure.set(null);
            suppressedFailures.clear();
            failureCount.set(0);
        }
    }

    public static final class AllAutoCloseableJoiner<T extends AutoCloseable>
            extends CloseableJoiner<T, CloseableGroup<T>> {

        private final ConcurrentLinkedQueue<Subtask<T>> subtasks = new ConcurrentLinkedQueue<>();
        private final AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        private final Consumer<? super Exception> onCloseError;

        private AllAutoCloseableJoiner(Consumer<? super Exception> onCloseError) {
            
            super(onCloseError);
            this.onCloseError = Objects.requireNonNull(onCloseError);
        }

        @Override
        public boolean onFork(Subtask<T> subtask) {
            
            if (firstFailure.get() == null) {
                subtasks.add(subtask);
            }
            
            return false;
        }

        @Override
        public boolean onComplete(Subtask<T> subtask) {
            
            return switch (subtask.state()) {
                
                case SUCCESS -> false;
                case FAILED -> {
                    firstFailure.compareAndSet(null, subtask.exception());
                    subtasks.clear();
                    
                    yield true;
                }                
                case UNAVAILABLE -> false;
            };
        }

        @Override
        public CloseableGroup<T> result() throws ExecutionException {
            
            try {
                Throwable failure = firstFailure.getAndSet(null);
                
                if (failure != null) {
                    throw new ExecutionException(failure);
                }
                
                List<T> results = new ArrayList<>(subtasks.size());
                for (Subtask<T> subtask : subtasks) {
                    if (subtask.state() != Subtask.State.SUCCESS) {
                        throw new ExecutionException(new IllegalStateException("Not all subtasks completed successfully"));
                    }
                    
                    results.add(subtask.get());
                }
                
                CloseableGroup<T> group = new CloseableGroup<>(results, onCloseError);
                transferAll(results);
                
                return group;
            } finally {
                subtasks.clear();
            }
        }

        @Override
        public CloseableGroup<T> timeout() throws ExecutionException {
            
            subtasks.clear();
            firstFailure.set(null);
            throw new ExecutionException(new CancelledByTimeoutException());
        }

        @Override
        protected void onJoinerClose() {
            
            subtasks.clear();
            firstFailure.set(null);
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
            
            closeAll(resources.reversed(), onCloseError);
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
