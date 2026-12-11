package challenge.concurrency;

import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;

public class VirtualExecutor implements Executor {

    private final Semaphore semaphore = new Semaphore(1);

    @Override
    public void execute(Runnable command) {
        Thread.startVirtualThread(() -> {
            try {
                semaphore.acquire();
                command.run();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                semaphore.release();
            }
        });
    }
}
