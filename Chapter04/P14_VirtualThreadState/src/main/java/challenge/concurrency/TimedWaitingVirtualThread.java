package challenge.concurrency;

import java.time.Duration;
import java.util.logging.Logger;

public class TimedWaitingVirtualThread {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(TimedWaitingVirtualThread.class.getName());    

    public void timedWaitingVirtualThread() {

        Thread vt = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(Duration.ofSeconds(2));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            Thread.sleep(Duration.ofMillis(500));
            logger.info(() -> "Timed Waiting Virtual Thread: " + vt.getState());
            vt.join();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
