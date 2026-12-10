package challenge.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int PRODUCER_COUNT = 10;

    public static void main(String[] args) throws InterruptedException {
        
        SynchronousQueue<String> sq = new SynchronousQueue<>();
        List<Thread> virtualThreads = new ArrayList<>(PRODUCER_COUNT);

        logger.log(Level.INFO, "Starting {0} virtual thread (producers)...", PRODUCER_COUNT);

        // launch 10 virtual threads
        for (int i = 1; i <= PRODUCER_COUNT; i++) {
            final int workerId = i;

            Thread vt = Thread.ofVirtual()
                    .name("vt-producer-" + workerId)
                    .start(() -> {
                        try {
                            // simulate network/IO latency
                            int delay = ThreadLocalRandom.current().nextInt(100, 501);
                            Thread.sleep(Duration.ofMillis(delay));

                            // observe carrier thread before blocking on put()
                            String beforePut = Thread.currentThread().toString();
                            logger.info(() -> "[Worker " + workerId + "] Ready to put on: " + beforePut);

                            // handoff to the platform thread (unmounts while waiting)
                            sq.put("Payload #" + workerId + " (delayed " + delay + "ms)");

                            // observe carrier thread after unblocking from put()
                            String afterPut = Thread.currentThread().toString();
                            logger.info(() -> "[Worker " + workerId + "] Completed put on: " + afterPut);

                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            logger.log(Level.WARNING, "Worker {0} was interrupted.", workerId);
                        }
                    });

            virtualThreads.add(vt);
        }

        // consume items sequentially on the "main" platform thread
        logger.info(() -> "Consumer running on: " + Thread.currentThread().toString());

        for (int i = 1; i <= PRODUCER_COUNT; i++) {
            
            // wait up to 2 seconds per handoff 
            String payload = sq.poll(2, TimeUnit.SECONDS);

            if (payload != null) {
                final int count = i;
                logger.info(() -> "Platform thread received (" + count + "/" + PRODUCER_COUNT + "): " + payload);
            } else {
                logger.severe("Timed out waiting for producer handoff!");
                break;
            }
        }

        // wait for all virtual threads to finish
        for (Thread vt : virtualThreads) {
            vt.join();
        }

        logger.info("All handoffs complete...");
    }
}
