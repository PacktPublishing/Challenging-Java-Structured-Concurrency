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

    public static class FrequencyException extends RuntimeException {
        public FrequencyException(String message) {
            super(message);
        }
    }

    private static class SatelliteTuningFailures<T>
            implements Predicate<Subtask<T>> {

        private final AtomicInteger frequencyFailedCount = new AtomicInteger();

        @Override
        public boolean test(Subtask<T> subtask) {
          
            return subtask.state() == Subtask.State.FAILED
                    && frequencyFailedCount.incrementAndGet() > 2;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        List<String> frequencies = satelliteTuning();
        logger.info(frequencies::toString);
    }

    public static List<String> satelliteTuning() throws InterruptedException {

        try (var scope = open(Joiner.<String>allUntil(new SatelliteTuningFailures<>()))) {

            scope.fork(Main::satelliteFrequency12GHz);
            scope.fork(Main::satelliteFrequency24GHz);
            scope.fork(Main::satelliteFrequency48GHz);
            scope.fork(Main::satelliteFrequency1218GHz);
            scope.fork(Main::satelliteFrequency2432GHz);

            List<Subtask<String>> results = scope.join(); // Join subtasks, no exceptions are propagated

            results.forEach(r -> logger.info(() -> r.state().toString()));

            return results.stream()
                    .filter(r -> r.state() == SUCCESS)
                    .map(Subtask::get)
                    .toList();
        }
    }

    public static String satelliteFrequency12GHz() throws InterruptedException {
        
        if (Math.random() < 0.3d) {
            throw new FrequencyException("Frequency 1-2 GHz unavailable");
        }
        
        Thread.sleep((long) (Math.random() * 2000));
        
        return ThreadLocalRandom.current().nextInt(1, 3) + "GHz";
    }

    public static String satelliteFrequency24GHz() throws InterruptedException {
        
        if (Math.random() < 0.3d) {
            throw new FrequencyException("Frequency 2-4 GHz unavailable");
        }
        
        Thread.sleep((long) (Math.random() * 2000));
        
        return ThreadLocalRandom.current().nextInt(2, 5) + "GHz";
    }

    public static String satelliteFrequency48GHz() throws InterruptedException {
        
        if (Math.random() < 0.3d) {
            throw new FrequencyException("Frequency 4-8 GHz unavailable");
        }
        
        Thread.sleep((long) (Math.random() * 2000));
        
        return ThreadLocalRandom.current().nextInt(4, 9) + "GHz";
    }

    public static String satelliteFrequency1218GHz() throws InterruptedException {
        
        if (Math.random() < 0.3d) {
            throw new FrequencyException("Frequency 12-18 GHz unavailable");
        }
        
        Thread.sleep((long) (Math.random() * 2000));
        
        return ThreadLocalRandom.current().nextInt(12, 19) + "GHz";
    }

    public static String satelliteFrequency2432GHz() throws InterruptedException {
        
        if (Math.random() < 0.3d) {
            throw new FrequencyException("Frequency 24-32 GHz unavailable");
        }
        
        Thread.sleep((long) (Math.random() * 2000));
        
        return ThreadLocalRandom.current().nextInt(24, 33) + "GHz";
    }
}
