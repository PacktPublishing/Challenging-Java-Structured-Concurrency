package challenge.concurrency;

public class UserSession {

    private static final ScopedValue<Cart> USER_CART = ScopedValue.newInstance();

    public static void runWithCart(Cart cart, Runnable task) {
        ScopedValue.where(USER_CART, cart).run(task);
    }

    public static Cart getUserCart() {
        
        // don't use USER_CART.orElse(null) because ScopedValue.orElse() rejects null arguments
        return USER_CART.isBound() ? USER_CART.get() : null;
    }

    public static boolean hasActiveCart() {
        return USER_CART.isBound();
    }
}
