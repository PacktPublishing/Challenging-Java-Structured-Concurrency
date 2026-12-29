package challenge.concurrency;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.FAILED;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import java.util.logging.Logger;

public class Main {
    
    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {        

        String clientLocation = "123 East 55th Street"; // shared by the client

        try {
            PrivateECS privateEcs = findPrivateECS(clientLocation);
            logger.info(privateEcs.toString());
        } catch (PrivateECSException e) {
            logger.severe(() -> e.getMessage() + " -> " + Arrays.toString(e.getSuppressed()));
        }

        try {
            PublicECS publicEcs = findPublicECS(clientLocation);
            logger.info(publicEcs.toString());
        } catch (PublicECSException e) {
            logger.severe(() -> e.getMessage() + " -> " + Arrays.toString(e.getSuppressed()));
        }
    }

    public static PrivateECS findPrivateECS(String currentLocation)
            throws InterruptedException, PrivateECSException {

        try (var scope = StructuredTaskScope.open(Joiner.<PrivateECS>allUntil(_ -> false))) {

            scope.fork(() -> PrivateECSLocator.greenEnergyLocator(currentLocation));
            scope.fork(() -> PrivateECSLocator.carElectricLocator(currentLocation));
            scope.fork(() -> PrivateECSLocator.electricChargeLocator(currentLocation));

            List<Subtask<PrivateECS>> subtasks = scope.join();

            return subtasks.stream()
                    .filter(t -> t.state() == SUCCESS)
                    .map(Subtask::get)
                    .min(Comparator.comparingDouble(PrivateECS::pricePerMin))
                    .orElseThrow(() -> {
                        var exceptionWrapper = new PrivateECSException("Private ECS exception");
                        subtasks.stream()
                                .filter(t -> t.state() == FAILED)
                                .map(Subtask::exception)
                                .forEach(exceptionWrapper::addSuppressed);
                        return exceptionWrapper;
                    });
        }
    }

    public static PublicECS findPublicECS(String currentLocation)
            throws InterruptedException, PublicECSException {

        try (var scope = StructuredTaskScope.open(new PublicChargeFinderJoiner())) {

            scope.fork(() -> PublicECSLocator.ecsMotelsLocator(currentLocation));
            scope.fork(() -> PublicECSLocator.ecsHighwayLocator(currentLocation));
            scope.fork(() -> PublicECSLocator.ecsMallParkingLocator(currentLocation));
            scope.fork(() -> PublicECSLocator.ecsDriveInLocator(currentLocation));

            return scope.join();
        }
    }
}
