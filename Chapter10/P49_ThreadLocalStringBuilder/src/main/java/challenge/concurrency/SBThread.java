package challenge.concurrency;

import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class SBThread implements Runnable {

    private static final Logger logger = Logger.getLogger(SBThread.class.getName());

    private static final ThreadLocal<StringBuilder> tlv
            = ThreadLocal.withInitial(StringBuilder::new);

    @Override
    public void run() {
        try {
            tlv.get().append(Thread.currentThread());

            logger.info(() -> "Before sleep: " + Thread.currentThread() + " [" + tlv.get() + "]");

            try {
                Thread.sleep(ThreadLocalRandom.current().nextLong(3000));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }

            logger.info(() -> "After sleep: " + Thread.currentThread() + " [" + tlv.get() + "]");

            try {
                Thread.sleep(ThreadLocalRandom.current().nextLong(3000));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        } finally {
            tlv.remove();
        }

        logger.info(() -> "After remove: " + Thread.currentThread() + " [" + tlv.get() + "]");
    }
}
