package challenge.concurrency;

import java.time.Duration;

public class Main {

    static class SlowInitializer {
        static {
            try {
                // block inside <clinit> (this run under native JVM frames)
                Thread.sleep(Duration.ofMillis(100));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        static void init() {
            // trigger class initialization on first access
        }
    }

    public static void main(String[] args) throws InterruptedException {
        Thread vThread = Thread.ofVirtual()
                .name("clinit-pinning-vt")
                .start(SlowInitializer::init);

        vThread.join();
    }
}
