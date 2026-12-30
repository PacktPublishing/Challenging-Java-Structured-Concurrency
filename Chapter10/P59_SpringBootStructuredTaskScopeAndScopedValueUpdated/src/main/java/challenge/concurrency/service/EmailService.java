package challenge.concurrency.service;

import challenge.concurrency.service.BestEffortReportJoiner.DiagnosticReport;
import challenge.concurrency.service.UserService.User;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger logger = Logger.getLogger(EmailService.class.getName());

    public void sendConsolidatedReport(User user, DiagnosticReport report) {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        String summaryLines = report.outcomes().stream()
                .map(o -> String.format("  - [%s] %s: %s", o.success() 
                        ? "PASS" : "FAIL", o.checkName(), o.details()))
                .collect(Collectors.joining("\n"));

        String statusHeader = report.timedOut()
                ? "PARTIAL REPORT (SLA TIMEOUT EXCEEDED)"
                : String.format("COMPLETE (%d passed, %d failed)", report.passedCount(), report.failedCount());

        logger.info(() -> String.format("""
                
                ================ CONSOLIDATED EMAIL ================
                TO: %s@gmail.com
                SUBJECT: Service Diagnostics [%s] (Ticket #%s | Tier: %s)
                BODY:
                %s
                ====================================================
                """,
                user.name(), statusHeader, ctx.ticketId(), ctx.tier(), summaryLines));
    }
}
