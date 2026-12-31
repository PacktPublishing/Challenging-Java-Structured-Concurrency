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

    public static final ScopedValue<String> USERNAME = ScopedValue.newInstance();
    public static final ScopedValue<String> CLIENT_LOCATION = ScopedValue.newInstance();
    public static final ScopedValue<Boolean> PUBLIC_HIGHWAY_ECS_COUPON = ScopedValue.newInstance();
    public static final ScopedValue<Boolean> PUBLIC_DRIVEIN_ECS_COUPON = ScopedValue.newInstance();
    public static final ScopedValue<Double> CE_PRIVATE_ECS_DISCOUNT = ScopedValue.newInstance();
    public static final ScopedValue<Integer> CLIENT_PRIVATE_ECS_TICKET_ID = ScopedValue.newInstance();

    // Data collected from user interface (from user request)
    private static final String username = Math.random() < 0.5 ? "fabio88" : "anonymous";             // login user
    private static final String clientLocation = Math.random() < 0.5 ? "123 East 55th Street" : null; // location shared by the client
    private static final double cePrivateEcsDiscount = Math.random() * 2;                             // CarElectric private ECS discount
    private static final int clientPrivateEcsTicketId = (int) (Math.random() * 1000);                 // client private ECS ticket
    private static final boolean validPublicHighwayEcsCoupon = Math.random() < 0.5;                   // public highway ECS coupon
    private static final boolean validPublicDriveinEcsCoupon = Math.random() < 0.5;

    public static void main(String[] args) throws InterruptedException {        

        logger.info("--------------------------------------");
        logger.info(() -> "Collected username: " + username);
        logger.info(() -> "Collected client location: " + clientLocation);
        logger.info(() -> "Collected CarElectric private ECS discount: %.2f".formatted(cePrivateEcsDiscount));
        logger.info(() -> "Collected client private ECS ticket: #" + clientPrivateEcsTicketId);
        logger.info(() -> "Collected valid public highway ECS coupon: " + validPublicHighwayEcsCoupon);
        logger.info(() -> "Collected valid public drive-in ECS coupon: " + validPublicDriveinEcsCoupon);
        logger.info("--------------------------------------");

        try {
            Charger ecsCharger = ScopedValue.where(USERNAME, username)
                    .where(CLIENT_LOCATION, clientLocation)
                    .call(() -> findECS());
            logger.info(ecsCharger.toString());
        } catch (ECSException e) {
            logger.severe(e.toString());
            logger.severe(Arrays.toString(e.getSuppressed()));

            for (Throwable suppressed : e.getSuppressed()) {
                logger.severe(Arrays.toString(suppressed.getSuppressed()));
            }
        }
    }

    public static Charger findECS()
            throws InterruptedException, ECSException {

        if (CLIENT_LOCATION.get() != null) {
            try (var scope = StructuredTaskScope.open(new ChargeFinderJoiner())) {

                if (!USERNAME.get().equals("anonymous")) {
                    scope.fork(() -> ScopedValue.where(CLIENT_PRIVATE_ECS_TICKET_ID, clientPrivateEcsTicketId)
                            .call(() -> findPrivateECS()));
                } else {
                    logger.warning("ECSFinder: Private ECS service can be accessed only by members");
                }
                scope.fork(() -> findPublicECS());

                return scope.join();
            }
        } else {
            throw new ECSException("ECSFinder: You must share your location");
        }
    }

    public static PrivateECS findPrivateECS()
            throws InterruptedException, PrivateECSException {

        logger.info(() -> "PrivateECS: Processing request of " + USERNAME.get());

        try (var scope = StructuredTaskScope.open(Joiner.<PrivateECS>allUntil(_ -> false))) {

            scope.fork(() -> PrivateECSLocator.greenEnergyLocator());
            scope.fork(() -> ScopedValue.where(CE_PRIVATE_ECS_DISCOUNT, cePrivateEcsDiscount)
                    .call(() -> PrivateECSLocator.carElectricLocator()));
            scope.fork(() -> PrivateECSLocator.electricChargeLocator());

            List<Subtask<PrivateECS>> subtasks = scope.join();

            // handle exceptions such as NoSuchElementException
            for (Subtask<PrivateECS> subtask : subtasks) {
                
                if (subtask.state() == FAILED
                        && !(subtask.exception() instanceof PrivateECSException)) {
                    
                    Throwable bug = subtask.exception();
                    logger.severe(() -> "PrivateECS: Unexpected failure in locator subtask -> " + bug);
                    
                    if (bug instanceof RuntimeException re) {
                        throw re;
                    }
                    
                    throw new IllegalStateException("Unexpected locator failure", bug);
                }
            }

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

    private static PublicECS findPublicECS()
            throws InterruptedException, PublicECSException {

        try (var scope = StructuredTaskScope.open(new PublicChargeFinderJoiner())) {

            scope.fork(() -> PublicECSLocator.ecsMotelsLocator());
            scope.fork(() -> ScopedValue.where(PUBLIC_HIGHWAY_ECS_COUPON, validPublicHighwayEcsCoupon)
                    .call(() -> PublicECSLocator.ecsHighwayLocator()));
            scope.fork(() -> PublicECSLocator.ecsMallParkingLocator());
            scope.fork(() -> ScopedValue.where(PUBLIC_DRIVEIN_ECS_COUPON, validPublicDriveinEcsCoupon)
                    .call(() -> PublicECSLocator.ecsDriveInLocator()));

            return scope.join();
        }
    }
}
