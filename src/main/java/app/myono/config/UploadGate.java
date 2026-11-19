package app.myono.config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Function;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import app.myono.security.CurrentUserPrincipal;

/**
 * Chi può mandare un file, e quanti byte di file stanno arrivando insieme: deciso prima che Tomcat ne legga uno (14/11).
 *
 * <p><b>Perché qui, prima del {@code CsrfFilter}.</b> Il controllo del gettone chiama {@code getParameter}, e per un
 * {@code multipart/form-data} Tomcat legge allora il corpo intero e lo scrive nello spool, su {@code /dev/shm}, che in
 * produzione ha circa 61 MB liberi ({@code UploadHygieneConfig}, S-117, S-241). Anche per chi non ha fatto l'accesso:
 * due richieste anonime da 48 MB riempivano lo spool, e i caricamenti veri dell'atleta rispondevano «foto troppo
 * grandi». Qui, per un multipart, e solo per lui:
 * <ol>
 *   <li><b>una sessione viva con un atleta</b> (il contesto che {@code SecurityContextHolderFilter} ha già caricato,
 *       una sessione che il registro non ha chiuso), <b>o un dispositivo ricordato</b>: una sessione scaduta da sola,
 *       con il cookie di «Mantieni l'accesso» che il registro dei dispositivi riconosce
 *       ({@code GracefulRememberMeServices.rememberedUsername}, letto e non usato: l'accesso lo fa dopo il suo filtro).
 *       Senza, l'atleta ricordato che mandava una foto dopo mezz'ora la perdeva sulla pagina d'accesso. Altrimenti la
 *       risposta di una sessione scaduta,
 *       {@code SecurityConfig.expiredSession}: un rimando all'accesso, {@code HX-Redirect} per htmx, il JSON di
 *       {@code /api}. Mai «file troppo grande» a uno sconosciuto: non deve sapere niente di quello che c'è dietro;</li>
 *   <li><b>uno degli indirizzi che prendono file</b> ({@link #PATHS}, un elenco chiuso:
 *       {@code EveryUploadIsBehindTheGateTest} lo confronta con ogni handler che prende un {@code MultipartFile});
 *       altrove 415, senza leggere;</li>
 *   <li><b>la lunghezza dichiarata</b>: oltre lo spool intero, la pagina delle foto troppo grandi; senza
 *       ({@code Transfer-Encoding: chunked}) il caricamento conta per la richiesta più grande che Tomcat accetta,
 *       {@link #UNKNOWN_LENGTH_KB}. Era un 411, e un proxy davanti che manda il corpo a pezzi avrebbe fermato ogni
 *       caricamento: le prove girano su un Tomcat senza proxy, e non l'avrebbero visto (revisione del lotto B);</li>
 *   <li><b>un caricamento alla volta per atleta</b>, e <b>al più {@link #SPOOL_BUDGET_KB} KB in arrivo</b> in tutto il
 *       processo; oltre, 503 con {@code Retry-After} e la frase di casa ({@code error/503}).</li>
 * </ol>
 *
 * <p>Le risposte non passano mai da {@code sendError} né da un forward del multipart: tutte e due arrivano al
 * DispatcherServlet, che legge le parti - cioè lo spool. La pagina si disegna con un forward di una richiesta che non è
 * più un multipart ({@link NotAnUpload}). E il corpo non letto lo scarta Tomcat dopo la risposta, fino a
 * {@code max-swallow-size}, e oltre chiude la connessione.
 *
 * <p>Costruito in {@code SecurityConfig} e messo nella catena della sicurezza, non un {@code @Component}: un filtro
 * registrato anche come filtro del servlet girerebbe due volte, e la seconda fuori ordine.
 */
public final class UploadGate extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(UploadGate.class);

    /**
     * Gli indirizzi che prendono un file: ognuno è un handler con un {@code MultipartFile} (o un elenco di loro). Un
     * indirizzo nuovo che prende file va scritto qui, o {@code EveryUploadIsBehindTheGateTest} va rossa - e senza, il
     * suo caricamento risponde 415.
     */
    public static final List<String> PATHS = List.of(
            "/chat/messages", "/chat/onto/{activityId}",
            "/analisi/leggi", "/analisi/referto/{id}/leggi", "/referti/leggi",
            "/plans/import", "/plans/import/blocks",
            "/import", "/import/onto/{activityId}",
            "/nutrition", "/diet/scan", "/profile/photo");

    /**
     * Quanti KB di caricamenti possono essere in arrivo insieme, in tutto il processo: 56 MB.
     *
     * <p>Legato allo spool, non a un gusto: {@code /dev/shm} ha circa 61 MB liberi in produzione (la riga d'avvio di
     * {@code UploadHygieneConfig}), e un caricamento nello spool occupa al più quanto la sua richiesta. 56 lascia 5 MB
     * a quello che Tomcat non conta qui; e sta sopra {@code spring.servlet.multipart.max-request-size} (48 MB), così una
     * richiesta della misura massima passa da sola ({@code AStrangerDoesNotFillTheSpoolIT} lo legge dal contesto). Chi
     * cambia lo spool cambia questo.
     */
    static final int SPOOL_BUDGET_KB = 57_344;

    /**
     * Quanti KB conta un caricamento senza {@code Content-Length}: la richiesta più grande che Tomcat legge,
     * {@code spring.servlet.multipart.max-request-size} (48 MB), oltre la quale smette. Uno così passa da solo, o quasi;
     * {@code AStrangerDoesNotFillTheSpoolIT} lo tiene uguale alla proprietà.
     */
    static final int UNKNOWN_LENGTH_KB = 49_152;

    /** Fra quanto riprovare, detto a chi il cancello rifiuta per il carico: un caricamento di foto dura qualche secondo. */
    static final int RETRY_AFTER_SECONDS = 10;

    private final Semaphore spool = new Semaphore(SPOOL_BUDGET_KB, true);

    /**
     * Gli atleti con un caricamento in corso. Un atleta esce dall'insieme con il suo caricamento, quindi non tiene mai
     * più voci dei caricamenti in arrivo (la stessa forma di {@code AiBudgetGuard.slotsHeld}).
     */
    private final Set<String> sending = ConcurrentHashMap.newKeySet();

    private final RequestMatcher acceptingFiles = SecurityConfig.matching(PATHS);
    /**
     * Se il registro ha chiuso la sessione con questo id. Una domanda sola e non il registro: il cancello non deve poter
     * registrare o togliere sessioni, e un oggetto che può farlo tenuto qui SpotBugs lo segnala (EI_EXPOSE_REP2).
     */
    private final java.util.function.Predicate<String> closed;
    private final SessionInformationExpiredStrategy expired;
    /** Di chi è il dispositivo ricordato della richiesta, se lo è: {@code GracefulRememberMeServices.rememberedUsername}. */
    private final Function<HttpServletRequest, Optional<String>> remembered;

    /**
     * @param sessions il registro delle sessioni: una sessione chiusa dal registro (la quarta, una password cambiata)
     *                 non manda file, come non apre pagine
     * @param expired  la risposta di una sessione scaduta, {@code SecurityConfig.expiredSession()}
     * @param remembered di chi è il dispositivo ricordato della richiesta, senza usarlo:
     *                 {@code GracefulRememberMeServices::rememberedUsername}
     */
    public UploadGate(SessionRegistry sessions, SessionInformationExpiredStrategy expired,
            Function<HttpServletRequest, Optional<String>> remembered) {
        this.closed = id -> {
            SessionInformation information = sessions.getSessionInformation(id);
            return information != null && information.isExpired();
        };
        this.expired = expired;
        this.remembered = remembered;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!isMultipart(request)) {
            chain.doFilter(request, response);
            return;
        }
        String athlete = sender(request);
        if (athlete == null) {
            expired.onExpiredSessionDetected(new SessionInformationExpiredEvent(
                    new SessionInformation("anonymous", "none", new Date(0)), request, response));
            return;
        }
        if (!acceptingFiles.matches(request)) {
            response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            return;
        }
        long length = request.getContentLengthLong();
        int kilobytes = length < 0 ? UNKNOWN_LENGTH_KB : (int) Math.min(Integer.MAX_VALUE, Math.ceilDiv(length, 1024L));
        if (kilobytes > SPOOL_BUDGET_KB) {
            show("/error/413", HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, request, response);
            return;
        }
        if (!sending.add(athlete)) {
            log.info("Upload refused: the athlete has another one in flight");
            busy(request, response);
            return;
        }
        try {
            if (!spool.tryAcquire(kilobytes)) {
                log.info("Upload refused: {} KB already in flight out of {}", SPOOL_BUDGET_KB - spool.availablePermits(),
                        SPOOL_BUDGET_KB);
                busy(request, response);
                return;
            }
            try {
                chain.doFilter(request, response);
            } finally {
                spool.release(kilobytes);
            }
        } finally {
            sending.remove(athlete);
        }
    }

    /** {@code multipart/*}, in qualunque grafia: è quello che Tomcat legge come parti. */
    static boolean isMultipart(HttpServletRequest request) {
        String type = request.getContentType();
        return type != null && type.toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    /**
     * Chi manda il file, come chiave del suo posto: l'atleta di una sessione viva (il contesto caricato dalla sessione,
     * una sessione che c'è e che il registro non ha chiuso), o, senza sessione, il dispositivo ricordato che il registro
     * dei dispositivi riconosce. Null per tutto il resto: uno sconosciuto, un cookie inventato, una sessione chiusa dal
     * registro - la quarta, o una password cambiata, che ha tolto anche i dispositivi.
     */
    private String sender(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        HttpSession session = request.getSession(false);
        if (session != null && closed.test(session.getId())) {
            return null;
        }
        if (session != null && authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof CurrentUserPrincipal principal) {
            return "athlete:" + principal.userId();
        }
        if (session != null) {
            return null;
        }
        return remembered.apply(request).map(username -> "remembered:" + username).orElse(null);
    }

    private static void busy(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setHeader("Retry-After", String.valueOf(RETRY_AFTER_SECONDS));
        show("/error/503", HttpServletResponse.SC_SERVICE_UNAVAILABLE, request, response);
    }

    /**
     * La pagina, disegnata da una richiesta che non porta più le parti ({@link NotAnUpload}). Lo stato si scrive anche qui
     * e non solo nel controller della pagina: è la risposta del cancello, e la dice anche se la pagina non si disegna.
     */
    private static void show(String page, int status, HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setStatus(status);
        HttpServletRequest withoutTheBody = new NotAnUpload(request);
        withoutTheBody.getRequestDispatcher(page).forward(withoutTheBody, response);
    }

    /**
     * La richiesta rifiutata come la vede la pagina che lo dice: un {@code GET} senza corpo, senza tipo e senza
     * parametri.
     *
     * <p>Ogni pezzo chiude una strada verso lo spool. Senza il tipo il DispatcherServlet non la legge come multipart;
     * senza parametri {@code getParameter} non chiede a Tomcat, che per un {@code multipart/form-data} leggerebbe le parti
     * per trovarli; {@code GET} perché il {@code CsrfFilter}, che sul forward gira per la prima volta (il cancello lo
     * precede), non cerchi un gettone nel corpo, e perché la pagina d'errore è un {@code GET}.
     */
    static final class NotAnUpload extends HttpServletRequestWrapper {

        NotAnUpload(HttpServletRequest request) {
            super(request);
        }

        @Override
        public String getMethod() {
            return "GET";
        }

        @Override
        public String getContentType() {
            return null;
        }

        @Override
        public String getHeader(String name) {
            return isTheBody(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return isTheBody(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public int getContentLength() {
            return 0;
        }

        @Override
        public long getContentLengthLong() {
            return 0;
        }

        @Override
        public String getParameter(String name) {
            return null;
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return Map.of();
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.emptyEnumeration();
        }

        @Override
        public String[] getParameterValues(String name) {
            return null;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream nothing = new ByteArrayInputStream(new byte[0]);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return true;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("not an asynchronous read");
                }

                @Override
                public int read() {
                    return nothing.read();
                }
            };
        }

        private static boolean isTheBody(String name) {
            return "content-type".equalsIgnoreCase(name) || "content-length".equalsIgnoreCase(name)
                    || "transfer-encoding".equalsIgnoreCase(name);
        }
    }
}
