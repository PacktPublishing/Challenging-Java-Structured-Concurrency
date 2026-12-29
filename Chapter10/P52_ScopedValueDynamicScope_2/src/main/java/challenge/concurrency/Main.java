package challenge.concurrency;

import java.lang.ScopedValue.CallableOp;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    private static final ScopedValue<String> SV = ScopedValue.newInstance();

    public static void main(String[] args) throws InterruptedException {

        CallableOp<Void, InterruptedException> callableTask = () -> {
            
            logger.info(() -> Thread.currentThread().toString() 
                     + " | " + (SV.isBound() ? SV.get() : "Not bound"));
            
            Thread child = Thread.ofVirtual().start(() -> { // spawn another thread
                logger.info(() -> Thread.currentThread().toString() 
                        + " | " + (SV.isBound() ? SV.get() : "Not bound"));
            });            
                        
            child.join(); // wait for the spawned child thread to finish before exiting the scope
            
            logger.info(() -> Thread.currentThread().toString() 
                    + " | " + (SV.isBound() ? SV.get() : "Not bound"));

            return null;
        };               
               
        Thread vt = Thread.ofVirtual().start(() -> {
            try {
                ScopedValue.where(SV, "Bumfuzzle").call(callableTask);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });              
         
        vt.join();
    }  
}
