package challenge.concurrency.ticket;

import java.time.Instant;

public final class Ticket {

    public static final ScopedValue<String> BATCH_ID = ScopedValue.newInstance();
    public static final ScopedValue<RequestContext> REQUEST_CONTEXT = ScopedValue.newInstance();
    public static final ScopedValue<String> NODE_NAME = ScopedValue.newInstance();

    private Ticket() {}

    public enum UserTier {
        STANDARD(3500, 1000),
        VIP(5000, 3000);

        private final long slaMillis;
        private final long bulkheadWaitMillis;

        UserTier(long slaMillis, long bulkheadWaitMillis) {
            this.slaMillis = slaMillis;
            this.bulkheadWaitMillis = bulkheadWaitMillis;
        }

        public long slaMillis() {
            return slaMillis;
        }

        public long bulkheadWaitMillis() {
            return bulkheadWaitMillis;
        }
    }

    public record RequestContext(String ticketId, UserTier tier, Instant deadline) {

        public static RequestContext fallback() {
            return new RequestContext("UNKNOWN", UserTier.STANDARD, Instant.now().plusMillis(3500));
        }
    }
}
