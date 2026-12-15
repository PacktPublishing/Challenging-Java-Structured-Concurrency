package challenge.concurrency;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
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
        
        logger.info("--- Call for valid chunks ---");
        List<String> validChunks = List.of(
                "cdn://edge-1/file.part0", "cdn://edge-2/file.part1",
                "cdn://edge-3/file.part2", "cdn://edge-4/file.part3"
        );

        try {
            byte[] fileData = downloadAndAssemble(validChunks);
            logger.info(() -> "Assembled file (" + fileData.length + " bytes): "
                    + new String(fileData, StandardCharsets.UTF_8));
        } catch (FileAssemblyException e) {
            logger.severe(() -> "Assembly failed: " + e.getMessage());
        }
       
        logger.info("\n\n--- Call for invalid chunks ---");
        List<String> corruptedChunks = List.of(
                "cdn://edge-1/file.part0", "cdn://edge-2/file.corrupted", "cdn://edge-3/file.part2"
        );

        try {
            downloadAndAssemble(corruptedChunks);
        } catch (FileAssemblyException e) {
            logger.severe(() -> "Handled domain error -> " + e.getMessage() 
                    + " | Root cause: " + e.getCause());
        }
    }
     
    public static byte[] downloadAndAssemble(List<String> chunkUrls)
            throws InterruptedException, FileAssemblyException {

        // StructuredTaskScope<byte[], List<byte[]>, FileAssemblyException>
        try (var scope = StructuredTaskScope.open(
                Joiner.<byte[], FileAssemblyException>allSuccessfulOrThrow(cause -> {
                    logger.severe(() -> "Chunk download aborted: " + cause.getMessage());

                    return switch (cause) {
                        case CorruptedChunkException e ->
                                new FileAssemblyException("Checksum mismatch for chunk: " + e.chunkUrl(), e);
                        case NodeUnreachableException e ->
                                new FileAssemblyException("Edge node unreachable: " + e.chunkUrl(), e);
                        default ->
                                new FileAssemblyException("Unexpected error during file assembly", cause);
                    };
                }))) {
            
            for (String url : chunkUrls) {
                scope.fork(() -> StorageNode.downloadChunk(url));
            }
            
            List<byte[]> orderedChunks = scope.join();
            
            ByteArrayOutputStream assembled = new ByteArrayOutputStream();
            for (byte[] chunk : orderedChunks) {
                assembled.writeBytes(chunk);
            }

            return assembled.toByteArray();
        }
    }   

    public static class FileAssemblyException extends Exception {
        public FileAssemblyException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class CorruptedChunkException extends IOException {
        private final String chunkUrl;

        public CorruptedChunkException(String chunkUrl) {
            super("SHA-256 verification failed for " + chunkUrl);
            this.chunkUrl = chunkUrl;
        }

        public String chunkUrl() {
            return chunkUrl;
        }
    }

    public static class NodeUnreachableException extends IOException {
        private final String chunkUrl;

        public NodeUnreachableException(String chunkUrl) {
            super("HTTP 503 from edge node for " + chunkUrl);
            this.chunkUrl = chunkUrl;
        }

        public String chunkUrl() {
            return chunkUrl;
        }
    }  

    static class StorageNode {

        private static final Map<String, String> CHUNK_DATA = Map.of(
                "cdn://edge-1/file.part0", "[HEADER:v1.0] ",
                "cdn://edge-2/file.part1", "Structured ",
                "cdn://edge-3/file.part2", "Concurrency ",
                "cdn://edge-4/file.part3", "Rocks! [EOF]"
        );

        static byte[] downloadChunk(String url)
                throws InterruptedException, CorruptedChunkException, NodeUnreachableException {

            // latency
            int delayMs = ThreadLocalRandom.current().nextInt(50, 250);
            Thread.sleep(Duration.ofMillis(delayMs));

            if (url.contains("corrupted")) {
                throw new CorruptedChunkException(url);
            }

            String payload = CHUNK_DATA.get(url);
            if (payload == null) {
                throw new NodeUnreachableException(url);
            }

            logger.info(() -> "Downloaded " + url + " (" + delayMs + "ms)");
            
            return payload.getBytes(StandardCharsets.UTF_8);
        }
    }
}
