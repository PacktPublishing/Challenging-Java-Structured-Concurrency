package challenge.concurrency;

import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty(
                "java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s%6$s%n"
        );
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {
        
        TripRequest trip = new TripRequest("USR-881", "OTP-FCO", "FCO-OTP", "HTL-ROME-04");

        try {
            VacationConfirmation confirmation = bookVacation(trip);
            logger.info(() -> "Vacation booked: " + confirmation);
        } catch (BookingException e) {
            logger.severe(() -> "Booking failed: " + e.getMessage() + " | Root cause: " + e.getCause());
        }
    }

    public static VacationConfirmation bookVacation(TripRequest request)
            throws InterruptedException, BookingException {

        // StructuredTaskScope<Object, Void, BookingException>
        try (var scope = StructuredTaskScope.open(
                Joiner.awaitAllSuccessfulOrThrow(cause -> {
                    logger.severe(() -> "Booking aborted for user " + request.userId() 
                            + ": " + cause.getMessage());

                    return switch (cause) {
                        case SeatUnavailableException e ->
                                new BookingException("Flight unavailable: " + e.getMessage(), e);
                        case RoomSoldOutException e ->
                                new BookingException("Hotel sold out: " + e.getMessage(), e);
                        case InsuranceRejectedException e ->
                                new BookingException("Insurance check failed: " + e.getMessage(), e);
                        default ->
                                new BookingException("Unexpected error during package booking", cause);
                    };
                }))) {
        
            Subtask<FlightBooking> flightTask = scope.fork(() ->
                    FlightService.reserveFlights(request.outboundFlight(), request.returnFlight()));
            Subtask<HotelVoucher> hotelTask = scope.fork(() ->
                    HotelService.bookRoom(request.hotelId()));
            Subtask<Boolean> insuranceTask = scope.fork(() ->
                    InsuranceService.verifyEligibility(request.userId()));
            scope.fork(() ->
                    AuditService.logAttempt(request.userId())); // Runnable (void)
            
            scope.join();
            
            return new VacationConfirmation(
                    request.userId(), flightTask.get(), hotelTask.get(), insuranceTask.get(), true);
        }
    }
  
    public record TripRequest(String userId, String outboundFlight, String returnFlight, String hotelId) {}

    public record FlightBooking(String outboundFlight, String returnFlight, String bookingRef) {}

    public record HotelVoucher(String hotelId, String confirmationCode) {}

    public record VacationConfirmation(
            String userId, FlightBooking flights, HotelVoucher hotel, boolean insured, boolean audited) {}   

    public static class BookingException extends Exception {
        public BookingException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class SeatUnavailableException extends Exception {
        public SeatUnavailableException(String message) {
            super(message);
        }
    }

    public static class RoomSoldOutException extends Exception {
        public RoomSoldOutException(String message) {
            super(message);
        }
    }

    public static class InsuranceRejectedException extends Exception {
        public InsuranceRejectedException(String message) {
            super(message);
        }
    }

    static class FlightService {
        static FlightBooking reserveFlights(String outboundCode, String returnCode)
                throws InterruptedException, SeatUnavailableException {
            
            Thread.sleep(ThreadLocalRandom.current().nextInt(60, 180));
            
            // Uncomment to test SeatUnavailableException 
            // throw new SeatUnavailableException("No seats left on " + returnCode);
            
            logger.info(() -> "(Flights) Reserved round-trip: " + outboundCode + " and " + returnCode);
            
            return new FlightBooking(outboundCode, returnCode, "FLT-4410");
        }
    }

    static class HotelService {
        static HotelVoucher bookRoom(String hotelId)
                throws InterruptedException, RoomSoldOutException {
            
            Thread.sleep(ThreadLocalRandom.current().nextInt(80, 200));
            
            // Uncomment to test RoomSoldOutException
            // throw new RoomSoldOutException("No rooms available at " + hotelId);
            
            logger.info(() -> "(Hotel) Room confirmed at " + hotelId);
            
            return new HotelVoucher(hotelId, "VCH-9921");
        }
    }

    static class InsuranceService {
        static boolean verifyEligibility(String userId)
                throws InterruptedException, InsuranceRejectedException {
            
            Thread.sleep(ThreadLocalRandom.current().nextInt(50, 150));
            
            // Uncomment to test InsuranceRejectedException
            // throw new InsuranceRejectedException("Coverage declined for user " + userId);
            
            logger.info(() -> "(Insurance) Travel policy approved for " + userId);
            
            return true;
        }
    }

    static class AuditService {
        static void logAttempt(String userId) {
            
            try {
                Thread.sleep(ThreadLocalRandom.current().nextInt(40, 120));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            
            logger.info(() -> "(Audit) Booking attempt recorded for " + userId);
        }
    }
}