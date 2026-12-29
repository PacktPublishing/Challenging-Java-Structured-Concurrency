package challenge.concurrency;

import java.util.Locale;
import java.util.logging.Logger;

public class Main {

    static {
         System.setProperty("java.util.logging.SimpleFormatter.format",
                "[%1$tT] [%4$-7s] %5$s %n");
    }
    
    private static final Logger logger = Logger.getLogger(Main.class.getName());

    private static final ScopedValue<String> USER_ID = ScopedValue.newInstance();
    private static final ScopedValue<String> TRACE_ID = ScopedValue.newInstance();
    private static final ScopedValue<Locale> LOCALE = ScopedValue.newInstance();

    public static void main(String[] args) {
        
        // full request context
        ScopedValue.where(USER_ID, "usr-42")
            .where(TRACE_ID, "tx-9876")
            .where(LOCALE, Locale.forLanguageTag("ro-RO"))
            .run(() -> processOrder("ORD-1001"));

        // partial request context
        ScopedValue.where(USER_ID, "system-batch")
            .run(() -> processOrder("ORD-1002"));
    }

    public static void processOrder(String orderId) {
        
        // business logic runs without passing USER_ID, TRACE_ID, or LOCALE
        auditLog("Processed order " + orderId);
    }

    public static void auditLog(String action) {
        String user = USER_ID.orElseThrow(IllegalStateException::new); // mandatory context
        String trace = TRACE_ID.orElse("no-trace");                    // optional with fallback
        Locale locale = LOCALE.orElse(Locale.US);                      // optional with fallback

        logger.info(() -> "[%s] User=%s | Action=%s | Locale=%s"
            .formatted(trace, user, action, locale));
    }
}
