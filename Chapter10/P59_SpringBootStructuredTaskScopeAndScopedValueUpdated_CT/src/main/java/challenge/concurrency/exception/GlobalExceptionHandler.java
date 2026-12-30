package challenge.concurrency.exception;

import static challenge.concurrency.ticket.Ticket.REQUEST_CONTEXT;
import challenge.concurrency.ticket.Ticket.RequestContext;
import java.net.URI;
import java.time.Instant;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = Logger.getLogger(GlobalExceptionHandler.class.getName());
    
    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNotFound(NoResourceFoundException ex) {
        return buildProblemDetail(HttpStatus.NOT_FOUND, "Endpoint Not Found", ex.getMessage());
    }
    
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ProblemDetail handleBadRequest(Exception ex) {
        return buildProblemDetail(HttpStatus.BAD_REQUEST, "Invalid Request", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGenericException(Exception ex) {
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());
        logger.log(Level.SEVERE, "Unhandled error for ticket " + ctx.ticketId(), ex);

        return buildProblemDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error", "An unexpected error occurred. Reference ticket #" + ctx.ticketId()
        );
    }

    private ProblemDetail buildProblemDetail(HttpStatus status, String title, String detail) {
        
        RequestContext ctx = REQUEST_CONTEXT.orElse(RequestContext.fallback());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("https://example.com/" + status.value()));
        problem.setProperty("ticketId", ctx.ticketId());
        problem.setProperty("tier", ctx.tier().name());
        problem.setProperty("timestamp", Instant.now());

        return problem;
    }
}
