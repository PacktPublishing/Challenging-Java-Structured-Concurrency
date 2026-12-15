package challenge.concurrency;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final List<URI> mirrors = List.of(
            URI.create("https://foo-mirror.com"),
            URI.create("https://buzz-mirror.com"),
            URI.create("https://bizz-mirror.com"));

    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {

        File file = new File("kaboom.js");
        download(file, mirrors);

        logger.info(() -> "File was downloaded: " + file.getAbsolutePath());
    }

    private static File download(File file, List<URI> mirrors)
            throws IOException, InterruptedException, ExecutionException {

        try (var scope = StructuredTaskScope.open(
                Joiner.<byte[]>anySuccessfulOrThrow())) {

            for (URI mirror : mirrors) {
                scope.fork(() -> fileFromMirror(mirror));
            }

            byte[] content = scope.join();
            Files.write(file.toPath(), content);

            return file;
        }
    }

    private static byte[] fileFromMirror(URI uri) throws InterruptedException {

        Thread.sleep((long) (Math.random() * 5000));
        String fileContent = "kaboom.js / " + uri;

        return fileContent.getBytes(StandardCharsets.UTF_8);
    }
}
