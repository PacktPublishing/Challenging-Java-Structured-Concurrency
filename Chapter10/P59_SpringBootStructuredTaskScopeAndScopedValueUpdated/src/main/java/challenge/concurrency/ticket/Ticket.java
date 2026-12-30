package challenge.concurrency.ticket;

import java.time.Instant;

public final class Ticket {
    
    public static final ScopedValue<RequestContext> REQUEST_CONTEXT = ScopedValue.newInstance();
    public static final ScopedValue<String> NODE_NAME = ScopedValue.newInstance();

    private Ticket() {}

    public enum UserTier {
        STANDARD(3500),
        VIP(5000);

        private final long slaMillis;

        UserTier(long slaMillis) {
            this.slaMillis = slaMillis;
        }

        public long slaMillis() {
            return slaMillis;
        }
    }

    public record RequestContext(String ticketId, UserTier tier, Instant deadline) {
        
        public static RequestContext fallback() {
            return new RequestContext("UNKNOWN", UserTier.STANDARD, Instant.now().plusMillis(3500));
        }
    }    
}
