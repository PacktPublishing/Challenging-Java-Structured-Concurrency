package challenge.concurrency;

import java.util.logging.Logger;

public class Main {
   
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    private static final ScopedValue<String> SV = ScopedValue.newInstance();

    public static void main(String[] args) throws InterruptedException {
        
        Runnable runnableTask3 = () -> {
            logger.info(() -> "RT3: " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
        };
        
        Runnable runnableTask2 = () -> {
            logger.info(() -> "RT2: " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
            
            ScopedValue.where(SV, "Bumfuzzle-3").run(runnableTask3); // rebind again
            
            logger.info(() -> "RT2: " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
        };
        
        Runnable runnableTask1 = () -> {
            logger.info(() -> "RT1: " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
            
            ScopedValue.where(SV, "Bumfuzzle-2").run(runnableTask2); // rebind
            
            logger.info(() -> "RT1: " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
        };               
                              
        Thread vt = Thread.ofVirtual().start(() -> {                 
            ScopedValue.where(SV, "Bumfuzzle-1").run(runnableTask1);
            
            // Optional: proves the final bullet point from the book
            // (SV is unbound again after RT1 completes)
            logger.info(() -> "VT : " + Thread.currentThread()
                    + " | " + SV.orElse("Not bound"));
        });                 
         
        vt.join();        
    }  
}
