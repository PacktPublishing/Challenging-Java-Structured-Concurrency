package challenge.concurrency;

import java.time.Duration;

public class Main {
   
    public static void main(String[] args) throws InterruptedException {

        NewVirtualThread nvt = new NewVirtualThread();
        nvt.newVirtualThread();

        Thread.sleep(Duration.ofSeconds(2));
        
        RunnableVirtualThread rvt = new RunnableVirtualThread();
        rvt.runnableVirtualThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        WaitVirtualThread wvt = new WaitVirtualThread();
        wvt.waitingVirtualThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        TimedWaitingVirtualThread twvt = new TimedWaitingVirtualThread();
        twvt.timedWaitingVirtualThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
        TerminatedVirtualThread tvt = new TerminatedVirtualThread();
        tvt.terminatedVirtualThread();
        
        Thread.sleep(Duration.ofSeconds(2));
        
       BlockedVirtualThread bvt = new BlockedVirtualThread();
       bvt.blockedVirtualThread();
    }
}