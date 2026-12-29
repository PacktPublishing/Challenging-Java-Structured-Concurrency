package challenge.concurrency;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class User implements Runnable {

    private static final Logger logger = Logger.getLogger(User.class.getName());

    private static final AtomicInteger voucherId = new AtomicInteger(0);

    public static final ThreadLocal<String> voucher = new ThreadLocal<>();

    @Override
    public void run() {
        try {
            voucher.set("Voucher#" + voucherId.incrementAndGet());

            logger.info(() -> "User " + Thread.currentThread()
                    + " will pay with " + voucher.get());

            Thread paymentThread = Thread.ofVirtual().start(new Payment()); // or Thread.ofPlatform().start(new Payment())

            try {
                paymentThread.join();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        } finally {
            voucher.remove();
        }
    }
}
