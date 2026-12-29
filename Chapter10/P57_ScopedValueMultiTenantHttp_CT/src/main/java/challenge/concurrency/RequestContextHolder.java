package challenge.concurrency;

import java.util.concurrent.Callable;

public final class RequestContextHolder {

    private static final ScopedValue<RequestContext> CONTEXT = ScopedValue.newInstance();

    private RequestContextHolder() {
        throw new AssertionError("Cannot be instantiated");
    }

    public static <T, X extends Throwable> T callWithContext(
            RequestContext context, ScopedValue.CallableOp<T, X> task) throws X {
        return ScopedValue.where(CONTEXT, context).call(task);
    }

    public static void runWithContext(RequestContext context, Runnable task) {
        ScopedValue.where(CONTEXT, context).run(task);
    }

    // propagate the caller's bound RequestContext into an unstructured ExecutorService task
    public static <T> Callable<T> wrap(Callable<T> task) {
        
        RequestContext captured = get();
        
        return () -> ScopedValue.where(CONTEXT, captured).call(task::call);
    }

    public static RequestContext get() {
        
        if (!CONTEXT.isBound()) {
            throw new IllegalStateException("No RequestContext bound to current scope");
        }
        
        return CONTEXT.get();
    }
}
