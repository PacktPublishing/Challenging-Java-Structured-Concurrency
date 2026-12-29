package challenge.concurrency;

import java.io.IOException;
import java.lang.ScopedValue.CallableOp;
import java.lang.ScopedValue.Carrier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<Path> PATH = ScopedValue.newInstance();

    public static void main(String[] args) {

        logger.info("ScopedValue/CallableOp");
        logger.info("----------------------");

        Path mainFile = Path.of("src", "main", "java", "challenge", "concurrency", "Main.java");

        CallableOp<List<String>, IOException> readFileOp
                = () -> Files.readAllLines(mainFile);

        try {
            List<String> lines = readFileOp.call();
            logger.info(() -> "Lines count: " + lines.size());
        } catch (IOException ex) {
            logger.severe(ex.toString());
        }

        // Proper ScopedValue usage: read via PATH.get() and execute via Carrier.call()
        CallableOp<List<String>, IOException> readFileOpSV
                = () -> Files.readAllLines(PATH.get());

        Carrier pathCr = ScopedValue.where(PATH, mainFile);

        try {
            List<String> linesSv = pathCr.call(readFileOpSV);
            logger.info(() -> "Lines count: " + linesSv.size());
        } catch (IOException ex) {
            logger.severe(ex.toString());
        }
    }
}
