package challenge.concurrency;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

public class Main {

    private static final Map<Integer, String> INTERNAL_STATES = Map.ofEntries(
            Map.entry(0, "NEW"), Map.entry(1, "STARTED"), Map.entry(2, "RUNNING"),
            Map.entry(3, "PARKING"), Map.entry(4, "PARKED"), Map.entry(5, "PINNED"),
            Map.entry(6, "TIMED_PARKING"), Map.entry(7, "TIMED_PARKED"), Map.entry(8, "TIMED_PINNED"),
            Map.entry(9, "UNPARKED"), Map.entry(10, "YIELDING"), Map.entry(11, "YIELDED"),
            Map.entry(12, "BLOCKING"), Map.entry(13, "BLOCKED"), Map.entry(14, "UNBLOCKED"),
            Map.entry(15, "WAITING"), Map.entry(16, "WAIT"), Map.entry(17, "TIMED_WAITING"),
            Map.entry(18, "TIMED_WAIT"), Map.entry(99, "TERMINATED")
    );

    private static final Set<String> MOUNTED_STATES = Set.of("RUNNING", "PINNED", "TIMED_PINNED");
    private static final Object MONITOR_LOCK = new Object();

    private static final CountDownLatch sleepEntered = new CountDownLatch(1);
    private static final CountDownLatch blockerHoldingLock = new CountDownLatch(1);
    private static final CountDownLatch beforeMonitorEnter = new CountDownLatch(1);
    private static final CountDownLatch blockedSnapshotDone = new CountDownLatch(1);
    private static final CountDownLatch waitEntered = new CountDownLatch(1);
    private static final CountDownLatch timedWaitEntered = new CountDownLatch(1);
    private static final CountDownLatch nativeSleepEntered = new CountDownLatch(1);

    private static final Field STATE_FIELD;

    static {
        try {
            Class<?> vtClass = Class.forName("java.lang.VirtualThread");
            STATE_FIELD = vtClass.getDeclaredField("state");
            STATE_FIELD.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static void main(String[] args) throws Throwable {
        
        System.out.printf("%-22s | %-13s | %-14s | %-7s | %s%n",
                "Phase", "Thread.State", "Internal State", "Mounted", "Thread Info");
        System.out.println("-".repeat(100));

        // Holding MONITOR_LOCK until the BLOCKED snapshot is taken
        Thread blocker = Thread.ofPlatform().name("monitor-holder").start(() -> {
            synchronized (MONITOR_LOCK) {
                blockerHoldingLock.countDown();
                try {
                    blockedSnapshotDone.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        blockerHoldingLock.await();

        Thread vthread = Thread.ofVirtual().name("vt").unstarted(() -> {
            
            String startCarrier = extractCarrier(Thread.currentThread());
            Thread.yield();

            // Timed sleep -> unmounts (TIMED_PARKED)
            sleepEntered.countDown();
            sleepy(300);

            // Contended monitor enter -> unmounts (BLOCKED), then wait() -> WAIT/TIMED_WAIT
            beforeMonitorEnter.countDown();
            synchronized (MONITOR_LOCK) {
                try {
                    waitEntered.countDown();
                    MONITOR_LOCK.wait();

                    timedWaitEntered.countDown();
                    MONITOR_LOCK.wait(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            // Timed sleep inside a native FFM upcall -> pinned (TIMED_PINNED)
            String beforeNativeCarrier = extractCarrier(Thread.currentThread());
            runWithNativeFrame(() -> {
                nativeSleepEntered.countDown();
                sleepy(300);
            });
            String afterNativeCarrier = extractCarrier(Thread.currentThread());

            System.out.println("\n--- Carrier Comparison ---");
            System.out.println("Initial carrier           : " + startCarrier);
            System.out.println("Before native upcall sleep: " + beforeNativeCarrier);
            System.out.println("After native upcall sleep : " + afterNativeCarrier + " (must match!)");
        });

        // NEW
        printSnapshot("1. Before start()", vthread);

        vthread.start();

        // TIMED_PARKED
        sleepEntered.await();
        sleepy(80);
        printSnapshot("2. During sleep(300ms)", vthread);

        // BLOCKED (captured while blocker holds MONITOR_LOCK)
        beforeMonitorEnter.await();
        while (vthread.getState() != Thread.State.BLOCKED) {
            Thread.onSpinWait();
        }
        printSnapshot("3. Blocked on monitor", vthread);
        blockedSnapshotDone.countDown();

        // WAIT (indefinite Object.wait())
        waitEntered.await();
        sleepy(80);
        printSnapshot("4. Object.wait()", vthread);

        // Wake the virtual thread so it can go into Object.wait(300)
        synchronized (MONITOR_LOCK) {
            MONITOR_LOCK.notify();
        }

        // TIMED_WAIT (timed Object.wait(300))
        timedWaitEntered.await();
        sleepy(80);
        printSnapshot("5. Object.wait(300ms)", vthread);

        // TIMED_PINNED (sleep inside native FFM upcall)
        nativeSleepEntered.await();
        sleepy(80);
        printSnapshot("6. Native upcall sleep", vthread);

        vthread.join();
        blocker.join();

        // TERMINATED
        printSnapshot("7. After completion", vthread);
    }

    // FFM upcall: sorts a 2-element array via C's qsort() so the comparator
    // runs once with a native frame on the call stack
    private static void runWithNativeFrame(Runnable task) {
        
        try (Arena arena = Arena.ofConfined()) {
            
            Linker linker = Linker.nativeLinker();
            MethodHandle qsort = linker.downcallHandle(
                    linker.defaultLookup().find("qsort").orElseThrow(),
                    FunctionDescriptor.ofVoid(
                            ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, 
                            ValueLayout.JAVA_LONG, ValueLayout.ADDRESS)
            );

            MethodHandle comparator = MethodHandles.lookup()
                    .findStatic(Main.class, "onNativeCallback",
                            MethodType.methodType(int.class, Runnable.class, 
                                    MemorySegment.class, MemorySegment.class))
                    .bindTo(task);
            
            MemorySegment stub = linker.upcallStub(
                    comparator,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, 
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    arena
            );
            
            MemorySegment twoInts = arena.allocateFrom(ValueLayout.JAVA_INT, 2, 1);
            
            qsort.invokeExact(twoInts, 2L, (long) ValueLayout.JAVA_INT.byteSize(), stub);
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings("unused")
    private static int onNativeCallback(Runnable task, MemorySegment a, MemorySegment b) {
        task.run();
        return 0;
    }

    private static void printSnapshot(String phase, Thread vthread) {
        
        Thread.State publicState = vthread.getState();
        String internalState = inspectInternalState(vthread);
        boolean mounted = MOUNTED_STATES.contains(internalState);
        
        System.out.printf("%-22s | %-13s | %-14s | %-7s | %s%n",
                phase, publicState, internalState, mounted ? "YES" : "NO", vthread.toString());
    }

    private static String inspectInternalState(Thread vthread) {
        
        try {
            int rawState = STATE_FIELD.getInt(vthread);
            return INTERNAL_STATES.getOrDefault(rawState, "UNKNOWN(" + rawState + ")");
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private static String extractCarrier(Thread thread) {
        
        String s = thread.toString();
        int at = s.indexOf('@');
        return at >= 0 ? s.substring(at + 1) : "unmounted";
    }

    private static void sleepy(long millis) {
        
        try {
            Thread.sleep(Duration.ofMillis(millis));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}