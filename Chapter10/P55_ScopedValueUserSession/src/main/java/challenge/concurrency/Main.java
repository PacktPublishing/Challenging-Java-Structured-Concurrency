package challenge.concurrency;

import java.util.ArrayList;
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
        
        // we load the cart before we open the scope (this is one-way top-down flow)
        Cart cart = loadUserCartFromDatabase(user);

        // bind the cart for this dynamic scope
        UserSession.runWithCart(cart, () -> {
            printUserCart();

            // get the user cart, add two items and remove one
            addCartItem("item4");
            addCartItem("item5");
            removeCartItem("item2");

            printUserCart();

            saveUserCartInDatabase();
        });

        // unbound here, notice that no try-finally or clearUserCart() is needed
        printUserCart(); // null
    }

    public static Cart loadUserCartFromDatabase(String user) {
        Cart cart = new Cart(user);
        cart.setItems(new ArrayList<>(List.of(user + "_item1", user + "_item2", user + "_item3")));
        return cart;
    }

    public static void addCartItem(String item) {
        Cart userCart = UserSession.getUserCart();
        userCart.addItem(userCart.getUser() + "_" + item);
    }

    public static void removeCartItem(String item) {
        Cart userCart = UserSession.getUserCart();
        userCart.removeItem(userCart.getUser() + "_" + item);
    }

    public static void saveUserCartInDatabase() {
        Cart userCart = UserSession.getUserCart();
        logger.info(() -> "Saving: " + userCart);
        // saving code
    }

    public static void printUserCart() {
        logger.info(() -> "User cart: " + UserSession.getUserCart());
    }
}
