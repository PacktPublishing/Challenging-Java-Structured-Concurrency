package challenge.concurrency;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());
    private static final int LINE_NR = 500_000;

    private static class LinesFileWriter implements Runnable {

        @Override
        public void run() {
            Path filePath = Path.of("lines.txt");

            try (BufferedWriter bw = new BufferedWriter(new FileWriter(filePath.toFile()))) {

                for (int i = 0; i < LINE_NR; i++) {

                    if (Thread.currentThread().isInterrupted()) {
                        logger.log(Level.WARNING, "File writing interrupted at line {0}. Closing file...", i);
                        throw new InterruptedException("File writing interrupted");
                    }

                    bw.write("Line number " + i + "\n");
                }
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt(); // Restore interrupted status
                }
                logger.severe(() -> "Exception: " + e);

                try {
                    // Clean up resources (delete the incomplete file)
                    logger.info("Deleting the corrupted (incomplete) file ...");
                    Files.deleteIfExists(filePath);
                    logger.info("Deletion done.");
                } catch (IOException ex) {
                    logger.severe(() -> "Failed to delete file: " + ex);
                }
            }
        }
    }

    public static void main(String[] args) throws InterruptedException {

        Thread thread = Thread.ofVirtual().name("vt").start(new LinesFileWriter());

        Thread.sleep(Duration.ofMillis(5));    // Write for a while
        thread.interrupt();                    // Interrupt the file writing operation

        thread.join();
    }
}
