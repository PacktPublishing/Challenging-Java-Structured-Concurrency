package challenge.concurrency;

import java.time.Duration;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final int TIMEOUT_MILLIS = 1_100;

    public static void main(String[] args) throws InterruptedException {

        Operator operator = call();
        logger.info(() -> "You're on the phone with " + operator);
    }

    public static Operator call() throws InterruptedException {

        try (var scope = StructuredTaskScope.open(new PhoneLineJoiner(),
                cf -> cf.withTimeout(Duration.ofMillis(TIMEOUT_MILLIS)))) {

            scope.fork(Main::phoneOperator1);
            scope.fork(Main::phoneOperator2);
            scope.fork(Main::phoneOperator3);

            return scope.join();
        }
    }

    private static PhoneOperator phoneOperator1() throws InterruptedException {

        Thread.sleep(ThreadLocalRandom.current().nextInt(5_000));

        return new PhoneOperator("PO1");
    }

    private static PhoneOperator phoneOperator2() throws InterruptedException {

        Thread.sleep(ThreadLocalRandom.current().nextInt(5_000));

        return new PhoneOperator("PO2");
    }

    private static PhoneOperator phoneOperator3() throws InterruptedException {

        Thread.sleep(ThreadLocalRandom.current().nextInt(5_000));

        return new PhoneOperator("PO3");
    }
}
