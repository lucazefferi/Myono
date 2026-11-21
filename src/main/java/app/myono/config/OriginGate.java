package app.myono.config;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.web.filter.OncePerRequestFilter;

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
 * <p>Tre stati, dalle due variabili:
 * <ul>
 *   <li>senza {@code APP_ORIGIN_AUTH_SECRET}: spenta, tutto come prima (oggi);</li>
 *   <li>con il segreto: una richiesta che lo porta prende l'indirizzo da Cloudflare, le altre restano come
 *       prima. È lo stato dei giorni in cui i nameserver cambiano, e arrivano richieste dalle due strade;</li>
 *   <li>con il segreto e {@code APP_ORIGIN_AUTH_REQUIRED=true}: chi non lo porta riceve 403, tranne la GET
 *       delle pagine di salute che Railway chiama da sé. Così Cloudflare non si aggira dall'indirizzo di
 *       Railway.</li>
 * </ul>
 *
 * <p>L'intestazione del segreto non arriva a nessuno dopo questo filtro: chi legge le intestazioni, e i
 * registri, non la vedono.
 */
public final class OriginGate extends OncePerRequestFilter {

    public static final String ORIGIN_HEADER = "X-Origin-Auth";
    static final String CF_CONNECTING_IP = "CF-Connecting-IP";
    /** L'indirizzo dell'atleta detto da Cloudflare, su una richiesta con il segreto giusto; altrimenti assente. */
    public static final String CLIENT_IP = OriginGate.class.getName() + ".clientIp";
    /** Le pagine che Railway chiama senza passare da Cloudflare, durante il deploy. */
    static final Set<String> HEALTH = Set.of("/actuator/health", "/actuator/health/liveness",
            "/actuator/health/readiness");

    private static final Pattern IPV4 =
            Pattern.compile("(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}");
    /** Comincia con una cifra esadecimale o «:», così un nome di host non passa mai. */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:][0-9A-Fa-f:.]{1,44}");

    private final byte[] secret;
    private final boolean required;

    /**
     * @param secret   {@code APP_ORIGIN_AUTH_SECRET}: vuoto per spegnerla
     * @param required {@code APP_ORIGIN_AUTH_REQUIRED}: 403 a chi non porta il segreto
     */
    public OriginGate(String secret, boolean required) {
        this.secret = secret == null || secret.isBlank() ? null : secret.strip().getBytes(StandardCharsets.UTF_8);
        if (required && this.secret == null) {
            throw new IllegalStateException("APP_ORIGIN_AUTH_REQUIRED needs APP_ORIGIN_AUTH_SECRET");
        }
        this.required = required;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (secret == null) {
            chain.doFilter(request, response);
            return;
        }
        boolean verified = verified(request.getHeader(ORIGIN_HEADER));
        if (verified) {
            String client = literal(request.getHeader(CF_CONNECTING_IP));
            if (client != null) {
                request.setAttribute(CLIENT_IP, client);
            }
        } else if (required && !health(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(new WithoutTheSecret(request), response);
    }

    private boolean verified(String header) {
        return header != null && MessageDigest.isEqual(header.getBytes(StandardCharsets.UTF_8), secret);
    }

    /** La GET di una pagina di salute: il percorso, non l'host, che chiunque scrive. */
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
