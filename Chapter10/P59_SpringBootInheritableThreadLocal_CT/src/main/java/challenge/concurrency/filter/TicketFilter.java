package challenge.concurrency.filter;

import challenge.concurrency.ticket.Ticket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
        Ticket.TICKET_ID.set(ticketId);

        logger.info(() -> "Generated ticket id: " + ticketId);
        response.setHeader("Ticket-id", ticketId);

        try {
            chain.doFilter(request, response);
        } finally {
            Ticket.TICKET_ID.remove();
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/healthcheck/");
    }
}
