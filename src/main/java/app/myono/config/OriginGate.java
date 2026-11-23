package app.myono.config;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * La porta di Cloudflare (21/11, DA-FARE §95, come in Fedelix): una richiesta passata da Cloudflare porta
 * {@code X-Origin-Auth} con il segreto che una sua regola aggiunge, e solo per lei l'indirizzo dell'atleta è
 * {@code CF-Connecting-IP}.
 *
 * <p>Perché serve: dietro Cloudflare l'ultimo passaggio di {@code X-Forwarded-For}, l'indirizzo che
 * {@code ForwardedHeaderHygieneFilter} lascia a Spring, è quello di Cloudflare. Tutti gli atleti avrebbero
 * pochi indirizzi, e i limiti per rete (l'accesso, la registrazione, le pagine di salute) scatterebbero per
 * tutti insieme. {@code CF-Connecting-IP} però lo può scrivere chiunque chiami Railway senza passare da
 * Cloudflare: vale solo con il segreto giusto, confrontato in tempo costante.
 *
 * <p>Tre stati, dal segreto e dal profilo:
 * <ul>
 *   <li>senza {@code APP_ORIGIN_AUTH_SECRET}: spenta, tutto come prima - solo senza il profilo {@code prod}, sul computer
 *       di sviluppo: con il profilo l'app non parte;</li>
 *   <li>con il segreto: una richiesta che lo porta prende l'indirizzo da Cloudflare, le altre restano come
 *       prima. È lo stato dei giorni in cui i nameserver cambiano, e arrivano richieste dalle due strade;</li>
 *   <li>con il segreto e il profilo {@code prod} (dal 23/11; era la variabile {@code APP_ORIGIN_AUTH_REQUIRED}, mai
 *       messa su Railway): chi non lo porta riceve 403, tranne la GET
 *       delle pagine di salute che Railway chiama da sé. Così Cloudflare non si aggira dall'indirizzo di
 *       Railway. Vale per ogni host: un dominio che non passa da Cloudflare prende 403 anche lui, e non si esenta
 *       per host, perché l'{@code Host} lo scrive chi chiama.</li>
 * </ul>
 *
 * <p>Il segreto può essere due, separati da una virgola: il vecchio e il nuovo, per cambiarlo senza un'ora di 403
 * (OPERAZIONI §10ter). Ognuno lungo almeno 32 caratteri di un alfabeto che Tomcat legge com'è scritto: un segreto
 * corto si indovina chiamando Railway, e chi lo indovina sceglie l'indirizzo con cui consumare i limiti di un altro
 * (revisione di sicurezza del 21/11). Un valore che non va bene ferma l'avvio, come l'obbligo senza segreto.
 *
 * <p>Un segreto che non combacia non si vede a schermo: dopo il cambio dei nameserver gli atleti prenderebbero 429
 * l'uno per l'altro. Per questo una richiesta con un {@code X-Origin-Auth} sbagliato, una verificata senza un
 * {@code CF-Connecting-IP} leggibile, e un rifiuto per obbligo lasciano una riga nel registro {@code SECURITY}, al
 * più una al minuto per tipo, con quante ne sono arrivate, mai il valore.
 *
 * <p>L'intestazione del segreto non arriva a chi viene dopo, nemmeno nel giro della pagina d'errore: il filtro gira
 * anche lì, solo per nasconderla.
 */
public final class OriginGate extends OncePerRequestFilter {

    public static final String ORIGIN_HEADER = "X-Origin-Auth";
    static final String CF_CONNECTING_IP = "CF-Connecting-IP";
    /** L'indirizzo dell'atleta detto da Cloudflare, su una richiesta con il segreto giusto; altrimenti assente. */
    public static final String CLIENT_IP = OriginGate.class.getName() + ".clientIp";
    /** Le pagine che Railway chiama senza passare da Cloudflare, durante il deploy: le stesse del loro tetto. */
    static final Set<String> HEALTH = Set.copyOf(HealthPageThrottle.PAGES);
    /** Un segreto: almeno 32 caratteri che Tomcat legge come sono scritti. */
    private static final Pattern A_SECRET = Pattern.compile("[A-Za-z0-9_-]{32,}");

    private static final Pattern IPV4 =
            Pattern.compile("(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}");
    /** Comincia con una cifra esadecimale o «:», così un nome di host non passa mai. */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:][0-9A-Fa-f:.]{1,44}");
    private static final Logger SECURITY = LoggerFactory.getLogger("SECURITY");
    private static final long MINUTE_MS = 60_000;

    private final List<byte[]> secrets;
    private final boolean required;
    private final Told wrongSecret;
    private final Told noAddress;
    private final Told refused;

    /**
     * @param secrets  {@code APP_ORIGIN_AUTH_SECRET}: uno o due segreti separati da una virgola; vuoto per spegnerla
     * @param required il profilo {@code prod} ({@code SecurityConfig.originGate}): 403 a chi non porta il segreto
     */
    public OriginGate(String secrets, boolean required) {
        this(secrets, required, Clock.systemUTC());
    }

    OriginGate(String secrets, boolean required, Clock clock) {
        this.secrets = read(secrets);
        if (required && this.secrets.isEmpty()) {
            throw new IllegalStateException("The prod profile needs APP_ORIGIN_AUTH_SECRET");
        }
        this.required = required;
        this.wrongSecret = new Told(clock, "Origin secret did not match: {} requests in the last minute"
                + " (check APP_ORIGIN_AUTH_SECRET against Cloudflare's rule)");
        this.noAddress = new Told(clock, "Origin secret matched without a readable CF-Connecting-IP: {} requests"
                + " in the last minute, counted by the forwarded hop");
        this.refused = new Told(clock, "Origin gate refused {} requests without the secret in the last minute");
    }

    /** I segreti della variabile; un valore che non è un segreto ferma l'avvio, senza scriverlo. */
    private static List<byte[]> read(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        String[] parts = value.split(",", -1);
        if (parts.length > 2) {
            throw new IllegalStateException("APP_ORIGIN_AUTH_SECRET holds at most two secrets, the old and the new");
        }
        List<byte[]> read = new ArrayList<>();
        for (String part : parts) {
            String secret = part.strip();
            if (!A_SECRET.matcher(secret).matches()) {
                throw new IllegalStateException("APP_ORIGIN_AUTH_SECRET: each secret needs at least 32 characters"
                        + " among letters, digits, '-' and '_'");
            }
            read.add(secret.getBytes(StandardCharsets.US_ASCII));
        }
        return List.copyOf(read);
    }

    /** Il filtro gira anche nel giro della pagina d'errore, dove fa solo una cosa: nasconde il segreto. */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterNestedErrorDispatch(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        chain.doFilter(secrets.isEmpty() ? request : new WithoutTheSecret(request), response);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (secrets.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        if (request.getDispatcherType() != DispatcherType.REQUEST) {
            // Un giro d'errore di una richiesta che non è passata da qui (un errore di Tomcat prima dei filtri): niente
            // da decidere, solo il segreto da nascondere.
            chain.doFilter(new WithoutTheSecret(request), response);
            return;
        }
        String header = request.getHeader(ORIGIN_HEADER);
        if (verified(header)) {
            String client = literal(request.getHeader(CF_CONNECTING_IP));
            if (client != null) {
                request.setAttribute(CLIENT_IP, client);
            } else {
                noAddress.count();
            }
        } else {
            if (header != null) {
                wrongSecret.count();
            }
            if (required && !health(request)) {
                refused.count();
                // Senza pagina: un colpo diretto a Railway non costa un giro di Thymeleaf e di Spring Security.
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setHeader("Cache-Control", "no-store");
                return;
            }
        }
        chain.doFilter(new WithoutTheSecret(request), response);
    }

    private boolean verified(String header) {
        if (header == null) {
            return false;
        }
        byte[] sent = header.getBytes(StandardCharsets.ISO_8859_1);
        boolean matched = false;
        for (byte[] secret : secrets) {
            matched |= MessageDigest.isEqual(sent, secret);
        }
        return matched;
    }

    /** La GET di una pagina di salute: il percorso esatto, non l'host, che chiunque scrive. */
    private static boolean health(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return "GET".equals(request.getMethod()) && HEALTH.contains(path);
    }

    /**
     * Un indirizzo letterale, IPv6 senza parentesi, o null. Mai un nome a {@link InetAddress}: farebbe una
     * domanda al DNS.
     */
    static String literal(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        boolean v4 = IPV4.matcher(trimmed).matches();
        boolean v6 = trimmed.indexOf(':') >= 0 && IPV6.matcher(trimmed).matches();
        if (!v4 && !v6) {
            return null;
        }
        try {
            InetAddress address = InetAddress.getByName(trimmed);
            boolean right = v4 ? address instanceof Inet4Address
                    : address instanceof Inet6Address || address instanceof Inet4Address;
            return right ? address.getHostAddress() : null;
        } catch (UnknownHostException notALiteral) {
            return null;
        }
    }

    /** Una riga di registro al più al minuto per un tipo di evento, con quanti ne sono arrivati da quella prima. */
    private static final class Told {

        private final Clock clock;
        private final String line;
        private final AtomicLong lastTold = new AtomicLong(Long.MIN_VALUE);
        private final AtomicLong since = new AtomicLong();

        Told(Clock clock, String line) {
            this.clock = clock;
            this.line = line;
        }

        void count() {
            long seen = since.incrementAndGet();
            long now = clock.millis();
            long last = lastTold.get();
            boolean due = last == Long.MIN_VALUE || now - last >= MINUTE_MS;
            if (due && lastTold.compareAndSet(last, now)) {
                since.addAndGet(-seen);
                SECURITY.warn(line, seen);
            }
        }
    }

    /** La richiesta senza l'intestazione del segreto: chi viene dopo non la legge e non la scrive in un registro. */
    private static final class WithoutTheSecret extends HttpServletRequestWrapper {

        WithoutTheSecret(HttpServletRequest request) {
            super(request);
        }

        private static boolean theSecret(String name) {
            return ORIGIN_HEADER.equalsIgnoreCase(name);
        }

        @Override
        public String getHeader(String name) {
            return theSecret(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return theSecret(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !theSecret(name)).toList());
        }
    }
}
