package challenge.concurrency;

import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;
import java.util.logging.Logger;

public class Main {

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws InterruptedException {

        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");

        Summary summary = processDocument();

        logger.info(summary.toString());
    }

    public static Summary processDocument() throws InterruptedException {

        // StructuredTaskScope<Object, Void, ServiceException>        
        try (var scope = StructuredTaskScope.open(
                Joiner.awaitAllSuccessfulOrThrow(cause -> {
                    logger.severe(cause.toString());
                    return new ServiceException("Sorry, we cannot process your document", cause);
                }))) {

            Subtask<Validator> vSubtask = scope.fork(() -> ValidatorService.validate());
            Subtask<Boolean> fSubtask = scope.fork(() -> FormatterService.format());
            Subtask<List<Spelling>> sSubtask = scope.fork(() -> SpellingService.spellingCheck());
            
            scope.join(); // Join subtasks, directly throwing ServiceException if any fails

            // All subtasks have succeeded, so compose their results
            Summary summary = new Summary(fSubtask.get(), sSubtask.get(), vSubtask.get());

            return summary;
        }
    }
}