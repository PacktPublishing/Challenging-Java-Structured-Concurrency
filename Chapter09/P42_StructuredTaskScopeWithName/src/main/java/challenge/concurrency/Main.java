package challenge.concurrency;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope.Joiner;
import static java.util.concurrent.StructuredTaskScope.open;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException, ExecutionException {

        try (var outerScope = open(Joiner.<Void>allSuccessfulOrThrow(),
                cf -> cf.withName("outerScope"))) {

            outerScope.fork(() -> {
                try (var innerScope = open(Joiner.<Void>anySuccessfulOrThrow(),
                        cf -> cf.withName("innerScope"))) {

                    // inner scope subtasks

                    logger.info(() -> "Scope " + innerScope
                            + " is cancelled? " + innerScope.isCancelled());
                }
                return null;
            });

            outerScope.join();

            logger.info(() -> "Scope " + outerScope
                    + " is cancelled? " + outerScope.isCancelled());
        }
    }
}
