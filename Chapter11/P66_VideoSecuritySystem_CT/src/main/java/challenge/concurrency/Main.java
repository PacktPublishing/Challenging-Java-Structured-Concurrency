package challenge.concurrency;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.CancelledByTimeoutException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    
    record SecurityContext(String caseId, String accessToken, String maxResolution) {}
    private static final ScopedValue<SecurityContext> SECURITY_CONTEXT = ScopedValue.newInstance();

    record IntrusionSighting(String clipId, String storageNode, String resolution, String summary, long fetchMs) {}
    record CameraSnapshot(String cameraName, boolean suspectVisible) {}
    record EnrichedIncidentReport(IntrusionSighting primarySighting, CameraSnapshot northCorridor, CameraSnapshot mainLobby) {}

    public static void main(String[] args) {
        var defaultCaseCtx = new SecurityContext("MUSEUM-CASE-2027-09", "VAULT-MASTER-TOKEN-99", "4K");

        List<String> securityClips = List.of(
                "east-wing-06h00", // empty room (4K)
                "east-wing-07h00", // sighting #1 (4K overnight)
                "east-wing-08h00", // simulated network stall, times out at 650ms and recovers
                "east-wing-09h00", // sighting #2 (rebound to 720p daytime mode)
                "east-wing-10h00", // sighting #3 (rebound to 720p daytime mode), triggers short-circuit
                "east-wing-11h00", // pre-fetched in flight, cancelled
                "east-wing-12h00", // pre-fetched in flight, cancelled
                "east-wing-13h00"  // not pulled from upstream
        );

        int confirmedSightingsThreshold = 3;

        List<EnrichedIncidentReport> verifiedReports = investigateSecurityBreach(
                securityClips, defaultCaseCtx, confirmedSightingsThreshold);

        logger.info("");
        logger.info(() -> "Verified " + verifiedReports.size() + " enriched chronological incident reports");
        verifiedReports.forEach(report -> logger.info(() -> "  -> " + report));
    }

    // Two-step concurrent stream pipeline:
    // Step 1, scan clips in chronological order (max 3 concurrent), skip empty/timed-out clips, stop at 3 sightings
    // Step 2, enrich the 3 confirmed sightings with adjacent camera cross-checks (max 2 concurrent)
    private static List<EnrichedIncidentReport> investigateSecurityBreach(
            List<String> clips, SecurityContext baseCtx, int maxSightings) {

        return clips.stream()
                .gather(mapConcurrent(3, clipId -> {
                    
                    // rebind maxResolution to "720p" during daytime visiting hours (08h00-18h00)
                    SecurityContext clipCtx = isDaytimeVisitingHours(clipId)
                            ? new SecurityContext(baseCtx.caseId(), baseCtx.accessToken(), "720p")
                            : baseCtx;

                    return ScopedValue.where(SECURITY_CONTEXT, clipCtx)
                            .call(() -> analyzeFastestClipCopy(clipId));
                }))
                .flatMap(Optional::stream) // skip empty rooms and timed-out clips
                .limit(maxSightings)       // short-circuit
                .gather(mapConcurrent(2, sighting ->
                        // bind ScopedValue for step 2 (multi-camera enrichment)
                        ScopedValue.where(SECURITY_CONTEXT, baseCtx)
                                .call(() -> enrichWithAdjacentCameras(sighting))))
                .toList();
    }

    // per-clip timeout withTimeout()
    private static Optional<IntrusionSighting> analyzeFastestClipCopy(String clipId) {
        
        SecurityContext parentCtx = SECURITY_CONTEXT.get();
        logger.info(() -> String.format("[%s] Racing storage nodes for %s [res=%s] on %s",
                parentCtx.caseId(), clipId, parentCtx.maxResolution(), Thread.currentThread()));

        // 650 ms per-clip timeout
        try (var scope = StructuredTaskScope.open(
                Joiner.<Optional<IntrusionSighting>>anySuccessfulOrThrow(),
                cf -> cf.withTimeout(Duration.ofMillis(650)))) {

            // Subtask 1, On-premise Vault NVR (inherits VAULT-MASTER-TOKEN-99 and current maxResolution)
            scope.fork(() -> fetchAndScanClip(clipId, "Vault-Local-NVR", 200, 600));

            // Subtask 2, off-site EU cloud archive (rebinds token while preserving maxResolution)
            scope.fork(() -> {
                var restricted = new SecurityContext(
                        parentCtx.caseId(), "CLOUD-READONLY-TOKEN", parentCtx.maxResolution());
                return ScopedValue.where(SECURITY_CONTEXT, restricted)
                        .call(() -> fetchAndScanClip(clipId, "Cloud-Archive-EU", 180, 580));
            });

            // Subtask 3, off-site US cloud archive (rebinds token while preserving maxResolution)
            scope.fork(() -> {
                var restricted = new SecurityContext(
                        parentCtx.caseId(), "CLOUD-READONLY-TOKEN", parentCtx.maxResolution());
                return ScopedValue.where(SECURITY_CONTEXT, restricted)
                        .call(() -> fetchAndScanClip(clipId, "Cloud-Archive-US", 220, 620));
            });

            Optional<IntrusionSighting> winner = scope.join();

            winner.ifPresentOrElse(
                    sighting -> logger.info(() -> String.format("[%s] Sighting confirmed in %s via %s [%s, %dms]",
                            parentCtx.caseId(), clipId, sighting.storageNode(), sighting.resolution(), sighting.fetchMs())),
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
            // recover if the clip stalled past the 650 ms timeout
            if (e.getCause() instanceof CancelledByTimeoutException) {
                logger.warning(() -> String.format("[%s] Storage timeout (>650ms) for %s, skipping stalled clip",
                        parentCtx.caseId(), clipId));
                return Optional.empty();
            }
            throw new RuntimeException("All storage nodes failed for " + clipId, e.getCause());
        }
    }

    private static EnrichedIncidentReport enrichWithAdjacentCameras(IntrusionSighting sighting) {
        
        SecurityContext ctx = SECURITY_CONTEXT.get();
        logger.info(() -> String.format("[%s] Cross-checking adjacent cameras for %s on %s",
                ctx.caseId(), sighting.clipId(), Thread.currentThread()));

        try (var scope = StructuredTaskScope.open(Joiner.allSuccessfulOrThrow())) {
            Subtask<CameraSnapshot> northTask = scope.fork(() -> checkAdjacentCamera("North-Corridor", sighting.clipId()));
            Subtask<CameraSnapshot> lobbyTask = scope.fork(() -> checkAdjacentCamera("Main-Lobby", sighting.clipId()));

            scope.join();

            return new EnrichedIncidentReport(sighting, northTask.get(), lobbyTask.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during camera enrichment for " + sighting.clipId(), e);
        } catch (ExecutionException e) {
            throw new RuntimeException("Camera enrichment failed for " + sighting.clipId(), e.getCause());
        }
    }

    private static Optional<IntrusionSighting> fetchAndScanClip(
            String clipId, String storageNode, int minLatencyMs, int maxLatencyMs) throws InterruptedException {

        SecurityContext ctx = SECURITY_CONTEXT.get();

        // ensure master vault credentials doesn't leak to off-site cloud archives
        if (!storageNode.startsWith("Vault") && ctx.accessToken().startsWith("VAULT-MASTER")) {
            throw new SecurityException("Credential leak prevented on " + storageNode);
        }

        // simulate a storage stall on 08h00 (> 650ms timeout) so all 3 replicas time out together
        long fetchMs = clipId.endsWith("08h00")
                ? 1_500L
                : ThreadLocalRandom.current().nextLong(minLatencyMs, maxLatencyMs);

        try {
            Thread.sleep(Duration.ofMillis(fetchMs));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.fine(() -> String.format("[%s] Cancelled storage node %s for %s",
                    ctx.caseId(), storageNode, clipId));
            throw e;
        }

        logger.info(() -> String.format("[%s] %s analyzed %s [token=%s, res=%s] in %dms",
                ctx.caseId(), storageNode, clipId, ctx.accessToken(), ctx.maxResolution(), fetchMs));

        boolean motionDetected = !clipId.endsWith("06h00");

        return motionDetected
                ? Optional.of(new IntrusionSighting(
                        clipId, storageNode, ctx.maxResolution(), "Unauthorized motion near West Pedestal", fetchMs))
                : Optional.empty();
    }

    private static CameraSnapshot checkAdjacentCamera(String cameraName, String clipId) throws InterruptedException {
        
        SecurityContext ctx = SECURITY_CONTEXT.get();
        Thread.sleep(Duration.ofMillis(ThreadLocalRandom.current().nextLong(150, 350)));
        
        logger.info(() -> String.format("[%s]   -> Cross-checked %s for %s",
                ctx.caseId(), cameraName, clipId));
        
        return new CameraSnapshot(cameraName, true);
    }

    private static boolean isDaytimeVisitingHours(String clipId) {
        
        // clips 08h00 - 18h00 fall inside museum visiting hours
        int hour = Integer.parseInt(clipId.substring(clipId.length() - 5, clipId.length() - 3));
        return hour >= 8 && hour <= 18;
    }
}
