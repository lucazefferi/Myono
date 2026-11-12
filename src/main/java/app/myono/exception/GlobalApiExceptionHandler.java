package app.myono.exception;



import app.myono.config.CorrelationIdFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;


/**
 * Error handling for the JSON endpoints under {@code /api/**} (spec §11.3).
 *
 * <p>Responses follow RFC 9457 ({@link ProblemDetail}) with a neutral message plus the request's
 * correlation id. Support can map that id back to the full stack trace in the logs without the
 * response ever revealing internals to the caller.
 *
 * <p>The {@code annotations} restriction is the important part. A bare {@code @RestControllerAdvice}
 * applies to <em>every</em> controller in the application, including the Thymeleaf ones and Spring's
 * own static-resource handler. That was actually happening: a browser asking for a favicon we did
 * not have raised {@code NoResourceFoundException}, this class caught it as "unhandled", logged a
 * stack trace and answered 500 — turning a routine 404 into an error, on every page load, for every
 * visitor. Scoped to {@code @RestController}, it sees only the JSON endpoints it was written for.
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalApiExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        return problem(HttpStatus.BAD_REQUEST, "Bad Request", "The submitted data is not valid.");
    }

    @ExceptionHandler(NotFoundException.class)
    public ProblemDetail handleNotFound(NotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Not Found", "Resource not found.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", "Access denied.");
    }

    /**
     * The request itself was unreadable: a body that is not JSON, a parameter that is missing.
     *
     * <p>Scan S-016. These fell to the handler below and came out as 500 with an ERROR and a stack
     * trace - on the public Strava webhook too, while it existed - so anybody could fill the log and raise the 5xx
     * rate, which is the number that says whether the application is well. The sender's mistake,
     * reported as one: 400, logged at info with the kind and nothing from the body.
     *
     * <p>{@link TypeMismatchException} is an id in the path that is not a UUID
     * ({@code /api/activities/zzz/telemetry}): it was still a 500 with the trace (scan S-258). The page
     * handler calls the same thing a 404; here it is 400, because an API caller wants to know the
     * request was malformed rather than that a row is missing.
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            ServletRequestBindingException.class,
            TypeMismatchException.class})
    public ProblemDetail handleUnreadable(Exception ex) {
        log.info("Unreadable API request: {}", ex.getClass().getSimpleName());
        return problem(HttpStatus.BAD_REQUEST, "Bad Request", "The request could not be read.");
    }

    /** A body in a format the endpoint does not read. The same reasoning, and its own status. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ProblemDetail handleMediaType(HttpMediaTypeNotSupportedException ex) {
        log.info("Unsupported content type on an API request");
        return problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type",
                "The request format is not supported.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneric(Exception ex) {
        log.error("Unhandled exception on an API endpoint", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", "Something went wrong.");
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("correlationId", correlationId());
        return pd;
    }

    private String correlationId() {
        String id = MDC.get(CorrelationIdFilter.MDC_CORRELATION_ID);
        return id != null ? id : "n/a";
    }
}
