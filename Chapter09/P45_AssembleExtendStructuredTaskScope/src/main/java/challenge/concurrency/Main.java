package challenge.concurrency;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import static java.util.Objects.nonNull;
import static java.util.Objects.requireNonNullElse;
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
            Charger ecsCharger = findECS(clientLocation);
            logger.info(ecsCharger.toString());
        } catch (ECSException e) {
            logger.severe(e.toString());

            for (Throwable suppressed : e.getSuppressed()) {
                logger.severe(() -> suppressed + " -> " + Arrays.toString(suppressed.getSuppressed()));
            }
        }
    }

    public static Charger findECS(String currentLocation)
            throws InterruptedException, ECSException {

        // StructuredTaskScope<Charger, List<Subtask<Charger>>, RuntimeException>
        try (var scope = StructuredTaskScope.open(Joiner.<Charger>allUntil(_ -> false))) {

            Subtask<PrivateECS> privateECSSubtask
                    = scope.fork(() -> findPrivateECS(currentLocation));
            Subtask<PublicECS> publicECSSubtask
                    = scope.fork(() -> findPublicECS(currentLocation));

            scope.join();

            PrivateECS privateECS = privateECSSubtask.state() == SUCCESS ? privateECSSubtask.get() : null;
            PublicECS publicECS = publicECSSubtask.state() == SUCCESS ? publicECSSubtask.get() : null;

            if (nonNull(privateECS) && nonNull(publicECS)) {
                return new ECS(privateECS, publicECS);
            }

            try {
                return requireNonNullElse(privateECS, publicECS);
            } catch (NullPointerException e) {
                ECSException ecsException = new ECSException("No ECS found");
                if (privateECSSubtask.state() == FAILED) {
                    ecsException.addSuppressed(privateECSSubtask.exception());
                }
                if (publicECSSubtask.state() == FAILED) {
                    ecsException.addSuppressed(publicECSSubtask.exception());
                }

                throw ecsException;
            }
        }
    }

    private static PrivateECS findPrivateECS(String currentLocation)
            throws InterruptedException, PrivateECSException {

        try (var scope = StructuredTaskScope.open(Joiner.<PrivateECS>allUntil(_ -> false))) {

            Subtask<PrivateECS> greenEnergySubtask = scope.fork(()
                    -> PrivateECSLocator.greenEnergyLocator(currentLocation));
            Subtask<PrivateECS> carElectricSubtask = scope.fork(()
                    -> PrivateECSLocator.carElectricLocator(currentLocation));
            Subtask<PrivateECS> electricChargeSubtask = scope.fork(()
                    -> PrivateECSLocator.electricChargeLocator(currentLocation));

            scope.join();

            List<Subtask<PrivateECS>> subtasks = List.of(
                    greenEnergySubtask, carElectricSubtask, electricChargeSubtask);

            return subtasks.stream()
                    .filter(t -> t.state() == SUCCESS)
                    .map(Subtask::get)
                    .min(Comparator.comparingDouble(PrivateECS::pricePerMin)
                            .thenComparingInt(PrivateECS::distanceKm))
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

    private static PublicECS findPublicECS(String currentLocation)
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
