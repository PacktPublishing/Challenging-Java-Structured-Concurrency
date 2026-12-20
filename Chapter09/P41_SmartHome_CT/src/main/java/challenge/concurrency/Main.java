package challenge.concurrency;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import static java.util.concurrent.StructuredTaskScope.Subtask.State.SUCCESS;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    sealed interface DeviceAction permits BlindsState, ClimateState, LightsState {}
    record BlindsState(String status) implements DeviceAction {}
    record ClimateState(String status) implements DeviceAction {}
    record LightsState(String status) implements DeviceAction {}

    record RoomStatus(String room, String blinds, String climate, String lights) {}
    record MorningReport(List<RoomStatus> readyRooms, List<String> failedRooms) {}

    public static void main(String[] args) throws InterruptedException {

        List<String> rooms = List.of("Bedroom", "Kitchen", "Bathroom");

        MorningReport report = runMorningRoutine(rooms, Duration.ofMillis(400));

        logger.info("::: Smart home morning routine report :::");
        report.readyRooms().forEach(status -> logger.info(() ->
                status.room() + " -> READY [" + status.blinds()
                + ", " + status.climate() + ", " + status.lights() + "]"));

        if (!report.failedRooms().isEmpty()) {
            logger.warning(() -> "Rooms needing manual check: " + report.failedRooms());
        }
    }

    // Room preparation within a 400ms window (allUntil + withTimeout)
    private static MorningReport runMorningRoutine(List<String> rooms, Duration deadline)
            throws InterruptedException {

        try (var scope = open(
                Joiner.<RoomStatus>allUntil(_ -> false),
                cf -> cf.withName("morning-routine-scope")
                        .withThreadFactory(Thread.ofVirtual().name("room-worker-", 0).factory())
                        .withTimeout(deadline))) {

            for (String room : rooms) {
                scope.fork(() -> prepareRoom(room));
            }

            // Returns all subtasks in fork order once all finish or the deadline expires
            List<Subtask<RoomStatus>> tasks = scope.join();

            List<RoomStatus> ready = tasks.stream()
                    .filter(task -> task.state() == SUCCESS)
                    .map(Subtask::get)
                    .toList();

            List<String> failed = new ArrayList<>();
            for (int i = 0; i < rooms.size(); i++) {
                if (tasks.get(i).state() != SUCCESS) {
                    failed.add(rooms.get(i));
                }
            }

            return new MorningReport(ready, List.copyOf(failed));
        }
    }
    
    // All three devices must succeed together
    private static RoomStatus prepareRoom(String room) throws InterruptedException {

        try (var scope = open(
                Joiner.<DeviceAction>allSuccessfulOrThrow(),
                cf -> cf.withName("room-setup-" + room)
                        .withThreadFactory(Thread.ofVirtual()
                                .name(room + "-device-", 0).factory()))) {

            scope.fork(() -> openBlinds(room));
            scope.fork(() -> warmRoom(room));
            scope.fork(() -> turnOnLights(room));

            List<DeviceAction> actions = scope.join();

            String blinds = null;
            String climate = null;
            String lights = null;

            for (DeviceAction action : actions) {
                switch (action) {
                    case BlindsState b -> blinds = b.status();
                    case ClimateState c -> climate = c.status();
                    case LightsState l -> lights = l.status();
                }
            }

            return new RoomStatus(room, blinds, climate, lights);

        } catch (ExecutionException e) {
            logger.warning(() -> "Aborting " + room + " setup: " + e.getCause().getMessage()
                    + " [" + Thread.currentThread() + "]");
            throw new RuntimeException("Room setup failed for " + room, e.getCause());
        }
    }
    
    private static BlindsState openBlinds(String room) throws InterruptedException {
        Thread.sleep((long) (50 + Math.random() * 200));

        if (Math.random() < 0.25d) {
            throw new RuntimeException("Smart blinds jammed in " + room);
        }

        logger.info(() -> room + ": Blinds opened by " + Thread.currentThread());
        
        return new BlindsState("Blinds Open");
    }

    private static ClimateState warmRoom(String room) throws InterruptedException {
        Thread.sleep((long) (50 + Math.random() * 200));

        if (Math.random() < 0.25d) {
            throw new RuntimeException("Thermostat offline in " + room);
        }

        logger.info(() -> room + ": Heating set to 21C by " + Thread.currentThread());
        
        return new ClimateState("21C");
    }

    private static LightsState turnOnLights(String room) throws InterruptedException {
        Thread.sleep((long) (50 + Math.random() * 200));

        if (Math.random() < 0.25d) {
            throw new RuntimeException("Smart bulb unreachable in " + room);
        }

        logger.info(() -> room + ": Morning lights turned on by " + Thread.currentThread());
        
        return new LightsState("Warm Lights On");
    }
}
