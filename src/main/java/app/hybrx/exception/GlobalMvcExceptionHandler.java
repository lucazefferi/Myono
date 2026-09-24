package app.hybrx.exception;



import app.hybrx.config.CorrelationIdFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;


/**
 * Error handling for the Thymeleaf (MVC) controllers.
 *
 * <p>Users get a clean page with no stack trace, framework version or other implementation detail
 * (spec §7.13). The diagnostic detail lives only in the server logs, findable through the
 * correlation id added by {@link CorrelationIdFilter}.
 */
@ControllerAdvice
public class GlobalMvcExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalMvcExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ModelAndView handleNotFound(NotFoundException ex) {
        log.warn("Resource missing or not owned by the current user: {}", ex.getMessage());
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(HttpStatus.NOT_FOUND);
        return mav;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ModelAndView handleAccessDenied(AccessDeniedException ex) {
        ModelAndView mav = new ModelAndView("error/403");
        mav.setStatus(HttpStatus.FORBIDDEN);
        return mav;
    }

    /**
     * The client asked for something that is not here.
     *
     * <p>Measured before this existed: a signed-in athlete visiting a mistyped URL got <b>500</b>,
     * and so did {@code /activities/not-a-uuid}, and so did a GET on a POST-only path. Three things
     * were wrong with that. The 404 page below was unreachable, so the athlete read "something went
     * wrong" for a typo. Every one of them logged an ERROR with a full stack trace, which means
     * anyone could fill the log by requesting nonsense, and a real fault would be buried in it. And
     * the 500 rate is the number you alert on — if a bad link raises it, the alert means nothing.
     *
     * <p>Four exceptions, one page, honest statuses. A malformed identifier is reported as 404
     * rather than 400 on purpose: from the browser's side that URL simply is not a page, and saying
     * "your id did not parse" describes our internals rather than their problem.
     */
    @ExceptionHandler({
            NoResourceFoundException.class,
            NoHandlerFoundException.class,
            TypeMismatchException.class,
            HttpRequestMethodNotSupportedException.class})
    public ModelAndView handleClientError(Exception ex) {
        // info, not error, and no stack trace: this is a client mistake, not a fault of ours.
        log.info("Nothing to serve for this request: {}", ex.getClass().getSimpleName());
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(ex instanceof HttpRequestMethodNotSupportedException
                ? HttpStatus.METHOD_NOT_ALLOWED
                : HttpStatus.NOT_FOUND);
        return mav;
    }

    /**
     * An upload past the servlet limits.
     *
     * <p>Handled here so it is a 413 rather than a 500: the features that accept a photo already
     * refuse anything over 10 MB with a message the athlete can act on, so reaching this means a
     * request larger than the container itself accepts — a client problem, reported as one.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ModelAndView handleTooLarge(MaxUploadSizeExceededException ex) {
        log.info("Upload rejected: larger than the configured multipart limit");
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(HttpStatus.PAYLOAD_TOO_LARGE);
        return mav;
    }

    /**
     * A form or a request the browser sent malformed: a required parameter missing, a body that
     * cannot be read, a content type no handler takes.
     *
     * <p>Scan S-016: the same shape as {@link #handleClientError}, one step further in. These were
     * 500s with an ERROR and a stack trace, which anybody could produce by posting nonsense. The
     * status says whose mistake it is; the page is the one that already says "not here".
     *
     * <p>{@link BindException} is a form whose typed field does not parse - {@code kcal=abc} on a
     * {@code @ModelAttribute} with no {@code BindingResult} after it. It was left out and stayed a 500
     * (scan S-110); {@code MethodArgumentNotValidException} is one of its subclasses.
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            ServletRequestBindingException.class,
            BindException.class,
            HttpMediaTypeNotSupportedException.class})
    public ModelAndView handleBadRequest(Exception ex) {
        log.info("Unreadable request: {}", ex.getClass().getSimpleName());
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(ex instanceof HttpMediaTypeNotSupportedException
                ? HttpStatus.UNSUPPORTED_MEDIA_TYPE
                : HttpStatus.BAD_REQUEST);
        return mav;
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleGeneric(Exception ex) {
        log.error("Unhandled exception while rendering a view", ex);
        ModelAndView mav = new ModelAndView("error/500");
        mav.setStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        return mav;
    }
}
