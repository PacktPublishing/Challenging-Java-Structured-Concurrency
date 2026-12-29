package challenge.concurrency;

public final class RequestContextHolder {
    
    private static final InheritableThreadLocal<RequestContext> CONTEXT = new InheritableThreadLocal<>();

    private RequestContextHolder() {
        throw new AssertionError("Cannot be instantiated");
    }

    public static void set(RequestContext context) {
        CONTEXT.set(context);
    }

    public static RequestContext get() {
        
        RequestContext ctx = CONTEXT.get();
        
        if (ctx == null) {
            throw new IllegalStateException("No RequestContext bound to current thread");
        }
        
        return ctx;
    }

    public static void clear() {
        CONTEXT.remove();
    }
}

