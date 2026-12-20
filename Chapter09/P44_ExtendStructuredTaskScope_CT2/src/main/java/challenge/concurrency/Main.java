package challenge.concurrency;

import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static final int STATIONS = 10;

    private static double station(int station) throws InterruptedException {

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Thread.sleep(rnd.nextInt(3000)); // simulate network

        logger.info(() -> "Station: " + station + " - Thread: " + Thread.currentThread());

        return rnd.nextDouble(-50, 51);
    }

    public static void main(String[] args) throws InterruptedException {

        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        double avgTemperature = temperatureStation(STATIONS);
        logger.info(() -> "Avg temperature: " + avgTemperature);
    }

    public static double temperatureStation(int stations) throws InterruptedException {

        try (var scope = StructuredTaskScope.open(new WeatherTaskJoiner())) {

            for (int i = 0; i < stations; i++) {
                int index = i;
                scope.fork(() -> station(index));
            }

            return scope.join();
        }
    }
}
