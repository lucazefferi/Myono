package app.myono.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Resolves the client IP used as a rate-limiting key.
 *
 * <p>The application runs behind a reverse proxy that terminates TLS, so the address that matters
 * arrives in a header, and {@link HttpServletRequest#getRemoteAddr()} is what the framework's
 * {@code ForwardedHeaderFilter} made of it. This class used to say that delegating to the framework
 * kept us from trusting a value the client can set. It did not: Spring reads the RFC 7239
 * {@code Forwarded} header first, no proxy in front of us rewrites it, and the login throttle's
 * keys came from whatever the request said (security audit of September 2026, A-2).
 *
 * <p>What makes the value trustworthy now is {@code ForwardedHeaderHygieneFilter}, which runs
 * before the framework's filter: it removes {@code Forwarded} and keeps only the last hop of
 * {@code X-Forwarded-For} - the one appended by the edge proxy, the only hop we can vouch for.
 * This class stays the one place the address is read, so the rule has one home.
 *
 * <p>Behind Cloudflare (21/11, DA-FARE §95) that last hop is Cloudflare's, the same few addresses for every
 * athlete. A request that came through Cloudflare with the right secret carries the athlete's address as an
 * attribute set by {@code OriginGate}, from {@code CF-Connecting-IP}, and that wins; any other request is read as
 * before.
 */
@Component
public class ClientIpResolver {

    /**
     * The client's address, an IPv6 one without brackets: Cloudflare's {@code CF-Connecting-IP} when
     * {@code OriginGate} vouched for the request, the address Spring made of the last forwarded hop otherwise.
     * Spring Framework 7 (Spring Boot 4, 18/10) writes the
     * address it takes from {@code X-Forwarded-For} as {@code [2001:db8::1]}: {@link #networkOf} did not read that as
     * an address, and every address of a /64 was a bucket of its own again - the login throttle and the
     * registration limit counted the exact address (S-025, S-152), and {@code ALoginIsLimitedPerAccountTest} went red.
     */
    public String resolve(HttpServletRequest request) {
        if (request.getAttribute(app.myono.config.OriginGate.CLIENT_IP) instanceof String fromCloudflare) {
            return fromCloudflare;
        }
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null) {
            return "unknown";
        }
        return remoteAddr.length() > 2 && remoteAddr.startsWith("[") && remoteAddr.endsWith("]")
                ? remoteAddr.substring(1, remoteAddr.length() - 1) : remoteAddr;
    }

    /**
     * The address an attempt is counted against: itself for IPv4, its /64 for IPv6.
     *
     * <p>One IPv6 subscriber is usually handed a whole /64, so counting per address would give them
     * a fresh bucket for every one of eighteen quintillion addresses. Anything that is not a literal
     * address is counted as it is: no lookup is ever made from here.
     *
     * <p>Here and not in the login throttle, where it was born (S-025): the registration kept counting
     * the exact address, and a /64 registered without limit (scan round 3, GDPR-2). Whatever counts
     * strangers counts networks.
     */
    public static String networkOf(String ip) {
        return prefixOf(ip, 8, "::/64");
    }

    /**
     * The wider network an attempt is also counted against: itself for IPv4, like {@link #networkOf}, its /48 for IPv6.
     *
     * <p>Un /48 è quello che un fornitore dà a un sito intero - e quello che un tunnel IPv6 gratuito dà a chiunque in un
     * minuto: 65.536 reti /64, ognuna con il suo secchio, e il limite per rete moltiplicato per tanto (14/11). Chi conta
     * gli sconosciuti sull'accesso, sulla registrazione e sulle due pagine dei moduli conta anche questo secchio, con un
     * tetto più largo: in un /48 possono stare molte famiglie. Per IPv4 è lo stesso indirizzo di {@link #networkOf}, e il
     * tetto più largo non morde mai.
     */
    public static String siteOf(String ip) {
        return prefixOf(ip, 6, "::/48");
    }

    /** The first {@code bytes} of an IPv6 literal in hex, with {@code suffix}; anything else as it is. */
    private static String prefixOf(String ip, int bytes, String suffix) {
        // Only hex digits, colons and dots: with nothing else in it, getByName reads a literal and
        // never asks a name server.
        if (ip == null || !ip.contains(":") || !ip.matches("[0-9A-Fa-f:.]{2,45}")) {
            return ip;
        }
        try {
            byte[] address = java.net.InetAddress.getByName(ip).getAddress();
            return address.length == 16
                    ? java.util.HexFormat.of().formatHex(address, 0, bytes) + suffix : ip;
        } catch (java.net.UnknownHostException notALiteral) {
            return ip;
        }
    }
}
