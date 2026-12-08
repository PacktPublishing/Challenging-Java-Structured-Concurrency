package challenge.concurrency;

import java.time.Duration;

public class Main {
   
    public static void main(String[] args) throws InterruptedException {

        NewPlatformThread npt = new NewPlatformThread();
        npt.newPlatformThread();

        Thread.sleep(Duration.ofSeconds(2));
        
        RunnablePlatformThread pvt = new RunnablePlatformThread();
        pvt.runnablePlatformThread();
                
        Thread.sleep(Duration.ofSeconds(2));
        
        WaitPlatformThread wpt = new WaitPlatformThread();
        wpt.waitingPlatformThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        TimedWaitingPlatformThread twpt = new TimedWaitingPlatformThread();
        twpt.timedWaitingPlatformThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        TerminatedPlatformThread tpt = new TerminatedPlatformThread();
        tpt.terminatedPlatformThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        BlockedPlatformThread bpt = new BlockedPlatformThread();
        bpt.blockedPlatformThread();
    }
}