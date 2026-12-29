package challenge.concurrency;

import java.lang.ScopedValue.Carrier;
import java.util.logging.Logger;

public class Main {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static final ScopedValue<String> SV = ScopedValue.newInstance();
    public static final Carrier carrier = ScopedValue.where(SV, "Anonymous");

    public static void login() {
        logger.info(SV.get());
        carrier.where(SV, "user"); // tests immutability on 'carrier' (doesn't mutate or bind)
        logger.info(SV.get());

        try {            
            Thread.ofVirtual().start(() -> carrier.run(User::user)).join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static void logout() {
        try {           
            Thread.ofVirtual().start(() -> carrier.run(() -> logger.info(SV.get()))).join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        User.user();
    }

    public static void main(String[] args) throws InterruptedException {

        carrier.run(Main::login); // reuses 'carrier' consistently
        carrier.run(Main::logout);
        carrier.run(User::user);

        Thread.ofVirtual().start(() -> {
            carrier.run(Main::login);
            carrier.run(Main::logout);
            carrier.run(User::user);
        }).join();
    }
}
