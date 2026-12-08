package challenge.concurrency;

import java.time.Duration;
import java.util.logging.Logger;

public class WaitPlatformThread {    

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(TerminatedPlatformThread.class.getName());

    public void waitingPlatformThread() {

        Thread.ofPlatform().start(()-> {
            Thread pt1 = Thread.currentThread();
            Thread pt2 = Thread.ofPlatform().start(() -> {
                try {
                    Thread.sleep(Duration.ofSeconds(3));
                    logger.info(() -> "Waiting Platform Thread: " + pt1.getState());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();                  
                }
            });
            
            try { pt2.join(); } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();              
            }
        });       
    }
}