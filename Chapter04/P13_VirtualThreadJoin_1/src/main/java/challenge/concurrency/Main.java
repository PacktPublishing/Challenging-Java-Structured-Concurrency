package challenge.concurrency;

import java.util.logging.Logger;

public class Main {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {        

        // This is the task (job) executed by the virtual thread
        Runnable voidTask = () -> logger.info(
                () -> "I'm the thread:" + Thread.currentThread().toString());
                
        Thread virtualThread = Thread.ofVirtual().unstarted(voidTask);
                   
        virtualThread.start();        
        virtualThread.join();        
    }
}