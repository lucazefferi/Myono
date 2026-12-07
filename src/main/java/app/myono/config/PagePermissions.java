package app.myono.config;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.header.HeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * La {@code Permissions-Policy}: cosa la pagina puo' chiedere al telefono. Il microfono ovunque (la dettatura), la
 * posizione solo sulla corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10) e sulle ripetute dal vivo (lotto 2, 12/10),
 * e dal 07/12 la fotocamera ovunque tranne la corsa: la fotocamera del pasto sulla home (Luca: «Icona fotocamera se cliccata
 * apre direttamente fotocamera»). Ovunque e non solo sulla home perche' la home arriva anche senza ricaricare, dalla barra
 * (myonoVersoLaHome), e un documento tiene l'intestazione con cui e' nato: con la fotocamera solo su {@code /dashboard}, da
 * un'altra pagina il tocco avrebbe trovato la fotocamera negata. Fino ad allora era da nessuna parte: le foto passavano solo
 * dal selettore dei file, che non la chiede.
 *
 * <p><b>Uno scrittore solo, che sceglie dal percorso.</b> Quello di Spring ({@code permissionsPolicy(...)}) scrive un
 * valore per tutte le risposte e solo se l'intestazione non c'e' ancora, e gli scrittori aggiunti accanto vengono dopo:
 * un secondo scrittore per la pagina della corsa non avrebbe scritto niente, e la corsa sarebbe uscita con
 * {@code geolocation=()} - ogni corsa «senza GPS» (revisione di sicurezza del lotto 1). Qui ogni risposta ha
 * un'intestazione sola, quella restrittiva tranne il {@code GET} degli indirizzi della corsa e delle ripetute: anche il rimando
 * all'accesso o una pagina d'errore usciti da quell'indirizzo portano la sua, e non chiedono niente perche' non hanno un
 * documento che la usi; ogni altra pagina, rimando e API prende la regola di sempre.
 *
 * <p><b>E' difesa in profondita', non il confine.</b> Il permesso del telefono vale per l'origine: una XSS su una pagina
 * qualunque potrebbe aprire la corsa e leggerne la posizione, e WebKit (Safari, l'app su iPhone) l'intestazione non la
 * applica. La barriera vera e' la CSP senza script in linea, e la pagina della corsa che scrive solo testo
 * ({@code th:text}, {@code textContent}).
 */
final class PagePermissions implements HeaderWriter {

    static final String HEADER = "Permissions-Policy";

    /** Ogni pagina: il microfono della dettatura, la fotocamera del pasto, niente posizione. */
    static final String EVERYWHERE = "microphone=(self), geolocation=(), camera=(self)";

    /** La corsa dal vivo: la posizione, e il microfono no - li' non si detta. */
    static final String DURING_A_RUN = "geolocation=(self), microphone=(), camera=()";

    /** La pagina della corsa, con o senza parametri: i parametri non sono nel percorso. */
    static final RequestMatcher RUN_PAGE =
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/allenamento/corsa");

    /** La pagina delle ripetute dal vivo (lotto 2, 12/10): misura col GPS come la corsa. */
    static final RequestMatcher INTERVALS_PAGE =
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/allenamento/ripetute");

    @Override
    public void writeHeaders(HttpServletRequest request, HttpServletResponse response) {
        if (!response.containsHeader(HEADER)) {
            boolean gps = RUN_PAGE.matches(request) || INTERVALS_PAGE.matches(request);
            response.setHeader(HEADER, gps ? DURING_A_RUN : EVERYWHERE);
        }
    }
}
