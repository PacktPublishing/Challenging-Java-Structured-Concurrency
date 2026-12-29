package challenge.concurrency;

import java.util.List;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final String USER_1 = "Mike1989";
    private static final String USER_2 = "LionKing";

    public static void main(String[] args) throws InterruptedException {

        Thread user1thread = Thread.ofVirtual().start(() -> processUserCart(USER_1));
        Thread user2thread = Thread.ofVirtual().start(() -> processUserCart(USER_2));

        user1thread.join();
        user2thread.join();
    }

    private static void processUserCart(String user) {
        Cart initialCart = loadUserCartFromDatabase(user);

        // outer scope: initial cart
        UserSession.runWithCart(initialCart, () -> {
            printUserCart();

            // nested rebindings: each update creates an immutable Cart and opens a child scope
            addCartItem("item4", () ->
                addCartItem("item5", () ->
                    removeCartItem("item2", () -> {
                        printUserCart();
                        saveUserCartInDatabase();
                    })
                )
            );

            // back in the outer scope, initialCart was never mutated
            printUserCart();
        });

        // outside all scopes: unbound (prints null)
        printUserCart();
    }

    public static Cart loadUserCartFromDatabase(String user) {
        return new Cart(user, List.of(user + "_item1", user + "_item2", user + "_item3"));
    }

    public static void addCartItem(String item, Runnable nextAction) {
        Cart current = UserSession.getUserCart();
        Cart updated = current.withItem(current.user() + "_" + item);
        UserSession.runWithCart(updated, nextAction);
    }

    public static void removeCartItem(String item, Runnable nextAction) {
        Cart current = UserSession.getUserCart();
        Cart updated = current.withoutItem(current.user() + "_" + item);
        UserSession.runWithCart(updated, nextAction);
    }

    public static void saveUserCartInDatabase() {
        Cart userCart = UserSession.getUserCart();
        logger.info(() -> "Saving: " + userCart);
    }

    public static void printUserCart() {
        logger.info(() -> "User cart: " + UserSession.getUserCart());
    }
}
