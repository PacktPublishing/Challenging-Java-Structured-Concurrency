package challenge.concurrency.filter;

import challenge.concurrency.ticket.Ticket.RequestContext;
import challenge.concurrency.ticket.Ticket.UserTier;
import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.logging.Logger;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TicketFilter extends OncePerRequestFilter {

    private static final Logger logger = Logger.getLogger(TicketFilter.class.getName());

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {

        String ticketId = UUID.randomUUID().toString();
        UserTier tier = parseTier(request.getParameter("tier"));
        RequestContext context = new RequestContext(ticketId, tier, Instant.now().plusMillis(tier.slaMillis()));

        logger.info(() -> "Generated ticket id: " + ticketId + " | tier: " + tier);
        
        response.setHeader("Ticket-id", ticketId);
        response.setHeader("User-tier", tier.name());

        ScopedValue.where(REQUEST_CONTEXT, context).run(() -> {
            try {
                chain.doFilter(request, response);
            } catch (IOException | ServletException ex) {
                throw new UncheckedFilterException(ex);
            }
        });
    }

    private UserTier parseTier(String rawTier) {
        
        if (rawTier == null || rawTier.isBlank()) {
            return UserTier.STANDARD;
        }
        
        try {
            return UserTier.valueOf(rawTier.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid tier '" + rawTier + "'. Allowed: STANDARD, VIP");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/healthcheck/");
    }

    private static final class UncheckedFilterException extends RuntimeException {
        UncheckedFilterException(Exception cause) {
            super(cause);
        }
    }
}
