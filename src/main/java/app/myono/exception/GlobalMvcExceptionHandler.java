package app.myono.exception;



import app.myono.config.CorrelationIdFilter;
import app.myono.controller.LayoutModel;
import app.myono.security.AdminGate;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.InvalidPropertyException;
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
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.server.ResponseStatusException;


/**
 * Error handling for the Thymeleaf (MVC) controllers.
 *
 * <p>Users get a clean page with no stack trace, framework version or other implementation detail
 * (spec §7.13). The diagnostic detail lives only in the server logs, findable through the
 * correlation id added by {@link CorrelationIdFilter}.
 *
 * <p><b>And the page wears the athlete's look</b> (taglio 9, D1, 27/09). The advices that fill the
 * layout's model - the theme, the drawer, «Uso di oggi», the colour selector - do not run for an
 * exception handler, and every page from here came out pink, untitled and half-drawn. Each branch now
 * asks {@link LayoutModel} for them: all of them for the client's mistakes, and none that needs the
 * database for the 500, where reading the profile may be what broke.
 */
@ControllerAdvice
public class GlobalMvcExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalMvcExceptionHandler.class);

    private final LayoutModel layout;
    /** Il cancello delle pagine degli admin, per gli errori che arrivano prima di lui; null nelle prove a mano. */
    private final AdminGate adminGate;

    /** Senza il cancello: per le prove che costruiscono la catena a mano, senza pagine degli admin. */
    public GlobalMvcExceptionHandler(LayoutModel layout) {
        this(layout, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GlobalMvcExceptionHandler(LayoutModel layout, AdminGate adminGate) {
        this.layout = layout;
        this.adminGate = adminGate;
    }

    /** A page for a client's mistake, with everything the layout draws for this athlete. */
    private ModelAndView page(String view, HttpStatus status, HttpServletRequest request) {
        ModelAndView mav = new ModelAndView(view);
        mav.setStatus(status);
        return layout.withTheAthlete(mav, request);
    }

    @ExceptionHandler(NotFoundException.class)
    public ModelAndView handleNotFound(NotFoundException ex, HttpServletRequest request) {
        log.warn("Resource missing or not owned by the current user: {}", ex.getMessage());
        return page("error/404", HttpStatus.NOT_FOUND, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ModelAndView handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return page("error/403", HttpStatus.FORBIDDEN, request);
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
     *
     * <p><b>Sotto {@code /admin/}, per chi non è admin, sempre 404</b> (revisione del 22/11): il metodo sbagliato si
     * ferma prima del cancello ({@link AdminGate#hides}), e il 405 diceva che la pagina c'è.
     */
    @ExceptionHandler({
            NoResourceFoundException.class,
            NoHandlerFoundException.class,
            TypeMismatchException.class,
            HttpRequestMethodNotSupportedException.class})
    public ModelAndView handleClientError(Exception ex, HttpServletRequest request) {
        // info, not error, and no stack trace: this is a client mistake, not a fault of ours.
        log.info("Nothing to serve for this request: {}", ex.getClass().getSimpleName());
        return page("error/404", ex instanceof HttpRequestMethodNotSupportedException && !hiddenAdminPage(request)
                ? HttpStatus.METHOD_NOT_ALLOWED
                : HttpStatus.NOT_FOUND, request);
    }

    /**
     * An upload the container could not take: past the servlet limits, or with nowhere to put it.
     *
     * <p>Handled here so it is a 413 rather than a 500: the features that accept a photo already
     * refuse anything over 10 MB with a message the athlete can act on, so reaching this means a
     * request larger than the container itself accepts — a client problem, reported as one.
     *
     * <p><b>And the spool that is full</b> (scan S-241). Tomcat writes the parts to {@code /dev/shm},
     * which on Railway has 61 MB; a request that does not fit fails with {@code No space left on
     * device}, which Spring hands over as a plain {@link MultipartException} - only the subclass for
     * the limits was handled, and the rest was a 500 with the stack trace and the photos lost. From
     * the athlete's side it is the same thing, photos too large for one go, and the page says so and
     * what to do. For whoever runs the service it is not: a WARN with the cause's class, nothing from
     * the request, so a full spool can be told from a size refusal in the log.
     *
     * <p>A {@code MultipartException} with no cause is a request that is not multipart at all where a
     * file is expected: no page sends that, and it is a malformed request, 400.
     */
    @ExceptionHandler(MultipartException.class)
    public ModelAndView handleUpload(MultipartException ex, HttpServletRequest request) {
        if (ex instanceof MaxUploadSizeExceededException) {
            log.info("Upload rejected: larger than the configured multipart limit");
        } else if (ex.getCause() != null) {
            log.warn("Upload could not be received ({}): the multipart spool may be full, see "
                    + "UPLOAD_TMP_DIR and the start-up line of UploadHygieneConfig (scan S-241)",
                    ex.getCause().getClass().getSimpleName());
        } else {
            log.info("Unreadable request: {}", ex.getClass().getSimpleName());
            return page("error/404", HttpStatus.BAD_REQUEST, request);
        }
        return page("error/413", HttpStatus.PAYLOAD_TOO_LARGE, request);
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
     *
     * <p>{@link InvalidPropertyException} is a list index past the ceiling the binder grows a list to
     * (256): {@code goals[300].goal} on the goals and welcome pages, {@code exercises[0].sets[5000].reps}
     * on a plan. It is thrown out of the binding, past any {@code BindingResult}, and no page writes
     * such an index: five forms answered 500 with a stack trace (scan S-258).
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            ServletRequestBindingException.class,
            BindException.class,
            InvalidPropertyException.class,
            HttpMediaTypeNotSupportedException.class})
    public ModelAndView handleBadRequest(Exception ex, HttpServletRequest request) {
        log.info("Unreadable request: {}", ex.getClass().getSimpleName());
        if (hiddenAdminPage(request)) {
            // Anche un tipo di contenuto rifiutato si decide nella scelta del gestore, prima del cancello degli admin.
            return page("error/404", HttpStatus.NOT_FOUND, request);
        }
        return page("error/404", ex instanceof HttpMediaTypeNotSupportedException
                ? HttpStatus.UNSUPPORTED_MEDIA_TYPE
                : HttpStatus.BAD_REQUEST, request);
    }

    /** Una pagina degli admin chiesta da chi non lo è: per lui non c'è ({@link AdminGate#hides}). */
    private boolean hiddenAdminPage(HttpServletRequest request) {
        return adminGate != null && adminGate.hides(request);
    }

    /**
     * A page that refuses with the status it means: «I tuoi consensi» and the phone's history for a reading that is not
     * one, the model's spend for whoever is not an admin.
     *
     * <p>It reached the {@code Exception} branch below, so a 404 the controller had written was a 500 with an ERROR and
     * the stack trace (25/10, {@code POST /consensi/pressione}) - the same shape as the client mistakes above, one
     * exception further on. A 4xx is the client's: its status, the page that says «not here», a line at info. A 5xx is
     * still ours, and goes the way of every fault, with its own status.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ModelAndView handleStatus(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            ModelAndView fault = handleGeneric(ex, request);
            fault.setStatus(ex.getStatusCode());
            return fault;
        }
        log.info("Refused with {}", status.value());
        return page(status == HttpStatus.FORBIDDEN ? "error/403" : "error/404", status, request);
    }

    /**
     * The password slot was busy ({@code BoundedPasswordEncoder}, 14/11): the registration, the change of password, the
     * erasures. A 503 with {@code Retry-After} and «Troppe richieste in questo momento. Riprova tra qualche secondo.»,
     * not the 500 of the branch below: nothing broke, and nothing was written - the password was not looked at. No line
     * here: the encoder writes one a minute at most. Without the database, like the 500: the database is not what is
     * busy, but this page does not need it.
     */
    @ExceptionHandler(ServerBusyException.class)
    public ModelAndView handleBusy(ServerBusyException ex, HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Retry-After", String.valueOf(ServerBusyException.RETRY_AFTER.toSeconds()));
        ModelAndView mav = new ModelAndView("error/503");
        mav.setStatus(HttpStatus.SERVICE_UNAVAILABLE);
        return layout.withoutTheDatabase(mav, request);
    }

    /**
     * Something of ours broke. The page still wears the athlete's look, from the cookie and the principal:
     * nothing here reads the database, because the database may be what broke.
     */
    @ExceptionHandler(Exception.class)
    public ModelAndView handleGeneric(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception while rendering a view", ex);
        ModelAndView mav = new ModelAndView("error/500");
        mav.setStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        return layout.withoutTheDatabase(mav, request);
    }
}
