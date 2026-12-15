package challenge.concurrency;

import java.util.List;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public record WarehouseStock(String warehouse, int availableUnits) {}

    private static class StockTargetReached implements Predicate<Subtask<WarehouseStock>> {

        private final int targetQuantity;
        private final AtomicInteger accumulatedUnits = new AtomicInteger();

        private StockTargetReached(int targetQuantity) {
            this.targetQuantity = targetQuantity;
        }

        @Override
        public boolean test(Subtask<WarehouseStock> subtask) {
            if (subtask.state() != SUCCESS) {
                return false; // Avoid calling get() on a FAILED subtask
            }

            WarehouseStock stock = subtask.get();
            int currentTotal = accumulatedUnits.addAndGet(stock.availableUnits());
            return currentTotal >= targetQuantity;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        
        List<String> warehouses = List.of("Amsterdam", "Frankfurt", "Milan", "Madrid", "Warsaw");
        int targetQuantity = 100;

        List<WarehouseStock> allocations = gatherStockUntilTarget(warehouses, targetQuantity);
        int totalGathered = allocations.stream().mapToInt(WarehouseStock::availableUnits).sum();

        logger.info(() -> "Total stock gathered: " + totalGathered + " / " + targetQuantity);
        logger.info(() -> "Participating warehouses: " + allocations);
    }

    public static List<WarehouseStock> gatherStockUntilTarget(List<String> warehouses, int targetQuantity)
            throws InterruptedException {

        try (var scope = open(Joiner.<WarehouseStock>allUntil(new StockTargetReached(targetQuantity)))) {

            for (String warehouse : warehouses) {
                scope.fork(() -> queryWarehouse(warehouse));
            }

            List<Subtask<WarehouseStock>> subtasks = scope.join();

            subtasks.forEach(s -> logger.info(() -> "Subtask state: " + s.state()));

            return subtasks.stream()
                    .filter(s -> s.state() == SUCCESS)
                    .map(Subtask::get)
                    .toList();
        }
    }

    private static WarehouseStock queryWarehouse(String warehouse) throws InterruptedException {
        
        Thread.sleep(ThreadLocalRandom.current().nextLong(200, 1500));

        if (ThreadLocalRandom.current().nextDouble() < 0.25) {
            throw new RuntimeException(warehouse + " inventory service timed out");
        }

        int stock = ThreadLocalRandom.current().nextInt(25, 65);
        
        return new WarehouseStock(warehouse, stock);
    }
}
