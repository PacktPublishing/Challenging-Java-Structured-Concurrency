package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    record SecurityContext(String caseId, String accessToken) {}
    private static final ScopedValue<SecurityContext> SECURITY_CONTEXT = ScopedValue.newInstance();
    
    record IntrusionSighting(String clipId, String storageNode, String detectionSummary, long fetchMs) {}

    public static void main(String[] args) {
        var caseCtx = new SecurityContext("MUSEUM-CASE-2027-09", "VAULT-MASTER-TOKEN-99");

        // chronologically ordered overnight CCTV clips
        List<String> overnightClips = List.of(
                "east-wing-00h00", // empty room
                "east-wing-01h00", // sighting #1
                "east-wing-02h00", // empty room
                "east-wing-03h00", // sighting #2
                "east-wing-04h00", // sighting #3 -> triggers lockdown and short-circuit!
                "east-wing-05h00", // pre-fetched in flight, so cancelled
                "east-wing-06h00", // pre-fetched in flight, so cancelled
                "east-wing-07h00"  // not pulled from upstream
        );

        // trigger lockdown alert at 3 chronological sightings
        int confirmedSightingsThreshold = 3;

        List<IntrusionSighting> sightings = detectFirstChronologicalSightings(
                overnightClips, caseCtx, confirmedSightingsThreshold);

        logger.info("");
        logger.info(() -> "Confirmed " + sightings.size() + " chronological intruder sightings");
        sightings.forEach(s -> logger.info(() -> "  -> " + s));
    }

    private static List<IntrusionSighting> detectFirstChronologicalSightings(
            List<String> clips, SecurityContext caseCtx, int maxSightings) {

        return clips.stream()
                .gather(mapConcurrent(3, clipId ->                        
                        ScopedValue.where(SECURITY_CONTEXT, caseCtx)
                                .call(() -> analyzeFastestClipCopy(clipId))))
                .flatMap(Optional::stream) // skip empty-room clips (Optional.empty())
                .limit(maxSightings)       // short-circuit at 3 chronological sightings
                .toList();
    }
    
    private static Optional<IntrusionSighting> analyzeFastestClipCopy(String clipId) {
        
        SecurityContext parentCtx = SECURITY_CONTEXT.get();
        logger.info(() -> String.format("[%s] Racing storage nodes for %s on %s",
                parentCtx.caseId(), clipId, Thread.currentThread()));

        try (var scope = StructuredTaskScope.open(Joiner.<Optional<IntrusionSighting>>anySuccessfulOrThrow())) {

            // Subtask 1, on-premise Vault NVR (inherits VAULT-MASTER-TOKEN-99)
            scope.fork(() -> fetchAndScanClip(clipId, "Vault-Local-NVR", 250, 900));

            // Subtask 2, off-site EU cloud archive (rebinds SECURITY_CONTEXT)
            scope.fork(() -> {
                var restricted = new SecurityContext(parentCtx.caseId(), "CLOUD-READONLY-TOKEN");
                return ScopedValue.where(SECURITY_CONTEXT, restricted)
                        .call(() -> fetchAndScanClip(clipId, "Cloud-Archive-EU", 200, 850));
            });

            // Subtask 3, off-site US cloud archive (rebinds SECURITY_CONTEXT)
            scope.fork(() -> {
                var restricted = new SecurityContext(parentCtx.caseId(), "CLOUD-READONLY-TOKEN");
                return ScopedValue.where(SECURITY_CONTEXT, restricted)
                        .call(() -> fetchAndScanClip(clipId, "Cloud-Archive-US", 300, 950));
            });
            
            Optional<IntrusionSighting> winner = scope.join();

            winner.ifPresentOrElse(
                    sighting -> logger.info(() -> String.format("[%s] Sighting confirmed in %s via %s (%dms)",
                            parentCtx.caseId(), clipId, sighting.storageNode(), sighting.fetchMs())),
                    () -> logger.info(() -> String.format("[%s] Clip %s clear (no motion detected)",
                            parentCtx.caseId(), clipId))
            );

            return winner;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warning(() -> String.format("[%s] Aborted scan for %s due to stream short-circuit",
                    parentCtx.caseId(), clipId));
            throw new IllegalStateException("Interrupted while analyzing " + clipId, e);
        } catch (ExecutionException e) {
            throw new RuntimeException("All storage nodes failed for " + clipId, e.getCause());
        }
    }
  
    private static Optional<IntrusionSighting> fetchAndScanClip(
            String clipId, String storageNode, int minLatencyMs, int maxLatencyMs) throws InterruptedException {

        SecurityContext ctx = SECURITY_CONTEXT.get();

        // ensure that master vault credentials doesn't leak to off-site cloud archives
        if (!storageNode.startsWith("Vault") && ctx.accessToken().startsWith("VAULT-MASTER")) {
            throw new SecurityException("Credential leak prevented on " + storageNode);
        }

        long fetchMs = ThreadLocalRandom.current().nextLong(minLatencyMs, maxLatencyMs);
        
        try {
            Thread.sleep(Duration.ofMillis(fetchMs));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.fine(() -> String.format("[%s] Cancelled slower storage node %s for %s",
                    ctx.caseId(), storageNode, clipId));
            throw e;
        }

        logger.info(() -> String.format("[%s] %s analyzed %s [token=%s] in %dms",
                ctx.caseId(), storageNode, clipId, ctx.accessToken(), fetchMs));
        
        boolean motionDetected = !clipId.endsWith("00h00") && !clipId.endsWith("02h00");
                                   
        return motionDetected
                ? Optional.of(new IntrusionSighting(clipId, storageNode, "Unauthorized motion near West Pedestal", fetchMs))
                : Optional.empty();
    }
}
