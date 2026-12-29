package challenge.concurrency;

import java.util.logging.Logger;

public class Payment implements Runnable {

    private static final Logger logger = Logger.getLogger(Payment.class.getName());

    @Override
    public void run() {
        logger.info(() -> "Payment operator " + Thread.currentThread()
                + " processes " + User.voucher.get()); // logs null because voucher is a non-inheritable ThreadLocal
    }
}
