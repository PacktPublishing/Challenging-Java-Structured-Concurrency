package challenge.concurrency;

import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static java.util.stream.Collectors.collectingAndThen;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Gatherers.mapConcurrent;

public class Main {

    static {
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }

    private static final Logger logger = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {

        ServiceStack ss = Stream.of(
                        Map.entry("MsgService", ServiceType.AMQP),
                        Map.entry("CrossService", ServiceType.XMPP),
                        Map.entry("IotService", ServiceType.MQTT))
                .gather(mapConcurrent(3, e -> {
                    logger.info(() -> Thread.currentThread().toString());
                    return new Service(e.getKey()).start(e.getValue());
                }))
                .collect(collectingAndThen(toList(), services -> new ServiceStack(
                        (Amqp) services.get(0),
                        (Xmpp) services.get(1),
                        (Mqtt) services.get(2))));

        logger.info(ss::toString);
    }
}
