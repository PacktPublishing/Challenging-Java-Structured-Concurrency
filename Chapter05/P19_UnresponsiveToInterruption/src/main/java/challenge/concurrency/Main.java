package challenge.concurrency;

import java.time.Duration;
import java.util.logging.Logger;

public class Main {

    static {
          System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(Main.class.getName());

    // simulating CPU intensive task  
    private static String genPIDigits(int nrDigits) {

        StringBuilder sbpi = new StringBuilder();

        int[] arrDigits = new int[nrDigits + 1];
        int carryOn = 0;

        for (int i = 0; i <= nrDigits; ++i) {
            arrDigits[i] = 2000;
        }

        for (int i = nrDigits; i > 0; i -= 14) {
            int sum = 0;
            for (int j = i; j > 0; --j) {
                sum = sum * j + 10000 * arrDigits[j];
                arrDigits[j] = sum % (j * 2 - 1);
                sum /= j * 2 - 1;
            }

            sbpi.append(String.format("%04d", carryOn + sum / 10000));
            carryOn = sum % 10000;
        }
        
        return sbpi.toString();
    }
    
    public static void task() {
        logger.info("Thread started executing the task");
        logger.info(() -> "Result: " + genPIDigits(300000).substring(0, 10) + " ...");
        logger.info("Thread finished executing the task");
    }
    
    public static void main(String[] args) throws InterruptedException {
      
        Thread thread = Thread.ofVirtual().name("vt").start(() -> task());        

        Thread.sleep(Duration.ofSeconds(2));                        // Main thread sleeps for 2 seconds       
        logger.info("Attempt to interrupt the thread ... ... ..."); // The virtual thread will ignore the interrupt
        thread.interrupt();                                         // Send interrupt signal to the thread
        thread.join();
    }
}
