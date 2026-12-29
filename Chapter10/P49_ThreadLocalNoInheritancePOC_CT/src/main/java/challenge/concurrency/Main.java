package challenge.concurrency;

import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ThreadLocal<String> tl = new ThreadLocal<>();
    private static final InheritableThreadLocal<String> itl = new InheritableThreadLocal<>();

    public static void main(String[] args) throws InterruptedException {

        Thread.ofVirtual().name("Parent-Thread").start(() -> {
            try {
                tl.set(Thread.currentThread().getName());
                itl.set(Thread.currentThread().getName());

                logger.info(() -> Thread.currentThread() + " (tl): " + tl.get());
                logger.info(() -> Thread.currentThread() + " (itl): " + itl.get());

                try {
                    Thread.ofVirtual().name("Child-Thread").start(() -> {
                        try {
                            logger.info(() -> Thread.currentThread() + " (tl): " + tl.get());
                            logger.info(() -> Thread.currentThread() + " (itl): " + itl.get());

                            tl.set(Thread.currentThread().getName());
                            itl.set(Thread.currentThread().getName());

                            logger.info(() -> Thread.currentThread() + " (tl): " + tl.get());
                            logger.info(() -> Thread.currentThread() + " (itl): " + itl.get());
                        } finally {
                            tl.remove();
                            itl.remove();
                        }
                    }).join();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }

                logger.info(() -> Thread.currentThread() + " (tl): " + tl.get());
                logger.info(() -> Thread.currentThread() + " (itl): " + itl.get());
            } finally {
                tl.remove();
                itl.remove();
            }
        }).join();
    }
}
