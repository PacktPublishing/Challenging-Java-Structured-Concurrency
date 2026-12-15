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

    private static final int MAX_SHARD_SIZE_MB = 35;

    public record StorageShard(String node, int recoveredMb) {}

    private static class QuorumRecoveryPredicate implements Predicate<Subtask<StorageShard>> {

        private final int totalNodes;
        private final int requiredMb;
        private final AtomicInteger recoveredMb = new AtomicInteger();
        private final AtomicInteger respondedNodes = new AtomicInteger();

        private QuorumRecoveryPredicate(int totalNodes, int requiredMb) {
            this.totalNodes = totalNodes;
            this.requiredMb = requiredMb;
        }

        @Override
        public boolean test(Subtask<StorageShard> subtask) {
            int currentMb;

            if (subtask.state() == SUCCESS) {
                StorageShard shard = subtask.get();
                currentMb = recoveredMb.addAndGet(shard.recoveredMb());
            } else {
                // Storage node failed, so we check out exception() 
                logger.info(() -> "Node read failed (" + subtask.exception().getMessage() + ")");
                currentMb = recoveredMb.get();
            }

            // Happy-path early exit
            if (currentMb >= requiredMb) {
                return true;
            }

            // Impossible-quorum early bailout
            int remainingNodes = totalNodes - respondedNodes.incrementAndGet();
            int maxPossibleMb = currentMb + (remainingNodes * MAX_SHARD_SIZE_MB);

            return maxPossibleMb < requiredMb;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        
        List<String> storageNodes = List.of(
                "storage-eu-1", "storage-eu-2", "storage-eu-3",
                "storage-eu-4", "storage-eu-5", "storage-eu-6");
        int requiredMb = 100;

        List<StorageShard> shards = fetchObjectShards(storageNodes, requiredMb);
        int totalRecovered = shards.stream().mapToInt(StorageShard::recoveredMb).sum();

        logger.info(() -> "Recovered data (" + totalRecovered + " MB / " + requiredMb + " MB): " + shards);
        logger.info(() -> totalRecovered >= requiredMb
                ? "Object reconstructed and canceling slower storage nodes!"
                : "Quorum lost since there aren't sufficient shards to reconstruct object.");
    }

    public static List<StorageShard> fetchObjectShards(List<String> storageNodes, int requiredMb)
            throws InterruptedException {

        var predicate = new QuorumRecoveryPredicate(storageNodes.size(), requiredMb);

        try (var scope = open(Joiner.<StorageShard>allUntil(predicate))) {

            for (String node : storageNodes) {
                scope.fork(() -> readShardFromNode(node));
            }

            List<Subtask<StorageShard>> subtasks = scope.join();

            subtasks.forEach(s -> logger.info(() -> "Node subtask state: " + s.state()));

            return subtasks.stream()
                    .filter(s -> s.state() == SUCCESS)
                    .map(Subtask::get)
                    .toList();
        }
    }

    private static StorageShard readShardFromNode(String node) throws InterruptedException {
        
        // disk/network read latency across cluster nodes
        Thread.sleep(ThreadLocalRandom.current().nextLong(50, 1200));

        // transient disk I/O error or node rebalancing
        if (ThreadLocalRandom.current().nextDouble() < 0.35) {
            throw new RuntimeException(node + " I/O error: shard checksum mismatch");
        }

        int shardMb = ThreadLocalRandom.current().nextInt(25, MAX_SHARD_SIZE_MB + 1);
        return new StorageShard(node, shardMb);
    }
}
