package challenge.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int TOTAL_TRANSACTIONS = 10;

    private static class BatchPaymentWorker implements Runnable {

        private final Lock ledgerLock = new ReentrantLock();
        private final List<String> processedLedger = new ArrayList<>();
        private final AtomicReference<String> summaryReport;

        public BatchPaymentWorker(AtomicReference<String> summaryReport) {
            this.summaryReport = summaryReport;
        }

        @Override
        public void run() {
            int completed = 0;

            for (int txId = 1; txId <= TOTAL_TRANSACTIONS; txId++) {
                
                // Cooperative check before starting the next transaction
                if (Thread.currentThread().isInterrupted()) {
                    logger.log(Level.WARNING, "Cancellation detected before transaction #{0}", txId);
                    break;
                }

                final int currentTx = txId;
                ledgerLock.lock(); // Acquire the lock
                try {
                    logger.info(() -> "Processing transaction #" + currentTx + "...");
                    
                    Thread.sleep(Duration.ofMillis(400)); // Simulate I/O
                    
                    processedLedger.add("TX-" + currentTx + ":OK");
                    completed++;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); // Restore interrupted status
                    logger.severe(() -> "Interrupted during transaction #" + currentTx + ". Rolling back...");
                    break;
                } finally {
                    ledgerLock.unlock(); // Always release the lock
                    logger.info(() -> "Ledger lock released after transaction #" + currentTx);
                }
            }

            // Prepare final or partial report for the parent thread
            if (Thread.currentThread().isInterrupted()) {
                summaryReport.set("Partial report: Completed " + completed
                        + "/" + TOTAL_TRANSACTIONS + " transactions -> " + processedLedger);
            } else {
                summaryReport.set("Full report: Completed all " + completed + " transactions.");
            }
        }
    }

    public static void main(String[] args) throws InterruptedException {

        AtomicReference<String> report = new AtomicReference<>("No report generated");

        Thread worker = Thread.ofVirtual()
                .name("payment-vt")
                .start(new BatchPaymentWorker(report));

        Thread.sleep(Duration.ofMillis(1500)); // Let a few transactions succeed
        logger.info("Main thread requesting batch cancellation...");
        worker.interrupt();

        worker.join(); // Wait for cleanup and partial report generation
        logger.info(() -> "Main thread received: " + report.get());
    }
}
