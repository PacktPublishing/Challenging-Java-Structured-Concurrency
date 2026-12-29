package challenge.concurrency;

import java.util.logging.Logger;

public class User {

    private static final Logger logger = Logger.getLogger(User.class.getName());

    public static void user() {
        Main.carrier.where(Main.SV, "user"); // returns a new Carrier without mutating Main.carrier
        logger.info(Main.SV.get());
    }
}
