package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    private static final int NUMBER_OF_PROCESSORS
            = Runtime.getRuntime().availableProcessors();
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(Main.class.getName());

    // volatile sink prevents JIT dead-code elimination without adding synchronization locks
    private static volatile double blackhole;

    public static void main(String[] args) throws InterruptedException {

        AtomicBoolean running = new AtomicBoolean(true);

        Thread backgroundIndexer = Thread.ofPlatform()
                .name("background-indexer")
                .priority(Thread.MIN_PRIORITY) // 1
                .unstarted(() -> {
                    long indexedFiles = 0;
                    double acc = 0;
                    while (running.get()) {
                        acc += Math.sin(indexedFiles++);
                    }
                    blackhole = acc; // force JIT to compute every iteration
                    logger.log(Level.INFO, "Background indexed files: {0}", indexedFiles);
                });

        Thread uiRenderer = Thread.ofPlatform()
                .name("ui-renderer")
                .priority(Thread.MAX_PRIORITY) // 10
                .unstarted(() -> {
                    long renderedFrames = 0;
                    double acc = 0;
                    while (running.get()) {
                        acc += Math.cos(renderedFrames++);
                    }
                    blackhole = acc; // force JIT to compute every iteration
                    logger.log(Level.INFO, "UI rendered frames:       {0}", renderedFrames);
                });

        // use (cores * 2) so threads must compete for CPU time        
        Thread[] noiseWorkers = new Thread[NUMBER_OF_PROCESSORS * 2];
        for (int i = 0; i < noiseWorkers.length; i++) {
            noiseWorkers[i] = Thread.ofPlatform()
                    .priority(Thread.MIN_PRIORITY)
                    .start(() -> {
                        double acc = 0;
                        long iStep = 0;
                        while (running.get()) {
                            acc += Math.tan(iStep++);
                        }
                        blackhole = acc;
                    });
        }

        backgroundIndexer.start();
        uiRenderer.start();

        Thread.sleep(Duration.ofSeconds(2));
        running.set(false);

        backgroundIndexer.join();
        uiRenderer.join();
        for (Thread worker : noiseWorkers) {
            worker.join();
        }
    }
}
