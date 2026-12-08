package challenge.concurrency;

import java.time.Duration;
import java.util.logging.Logger;

public class TimedWaitingPlatformThread {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(TerminatedPlatformThread.class.getName());
    
    public void timedWaitingPlatformThread() {
        
        Thread pt = Thread.ofPlatform().start(()-> {
            try {
                Thread.sleep(Duration.ofSeconds(2));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();             
            }
        });      

        try {
            Thread.sleep(Duration.ofMillis(500));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
     
        logger.info(() -> "Timed Waiting Platform Thread: " + pt.getState());       
    }    
}