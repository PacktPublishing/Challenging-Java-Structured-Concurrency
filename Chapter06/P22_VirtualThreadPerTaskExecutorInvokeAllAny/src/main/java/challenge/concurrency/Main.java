package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static int checkGate(int gateId) throws InterruptedException {
        Thread.sleep(Duration.ofMillis(ThreadLocalRandom.current().nextInt(100, 500)));
        return gateId;
    }

    public static void main(String[] args) throws InterruptedException, ExecutionException {

        // invokeAny(): returns the result of the first gate to open and cancels the rest
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            int gate = executor.invokeAny(
                    List.of(() -> checkGate(1), () -> checkGate(2), () -> checkGate(3))
            );

            logger.info(() -> "Open gate number: " + gate);
        }

        // invokeAll(): waits for all tasks to finish and returns their Futures
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {

            List<Future<Integer>> gates = executor.invokeAll(
                    List.of(() -> checkGate(1), () -> checkGate(2), () -> checkGate(3))
            );

            gates.forEach(g -> logger.info(() -> "Gate state: " + g.state() + " | Result: " + g.resultNow()));
        }
    }
}
