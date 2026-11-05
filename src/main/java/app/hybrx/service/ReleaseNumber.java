package app.hybrx.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Il numero della versione del sito, quello in grigio accanto al logo (Luca, 04/11: «affianco a logo [...] numero della
 * versione attualmente installata senza grassetto in grigio. Ogni push che aggiorna una versione deve aggiornare anche quel
 * numero»; alla domanda su quale versione, quella del sito).
 *
 * <p><b>Il numero lo da' il database, una volta all'avvio</b> (V202): la chiave e' il commit da cui la versione e' costruita
 * ({@code RAILWAY_GIT_COMMIT_SHA}, che Railway scrive a ogni deploy), e fuori da Railway l'ora della build. Un commit nuovo
 * prende il numero dopo; lo stesso commit ridistribuito, o rimesso in produzione, ritrova il suo. Niente da ricordarsi a mano
 * a ogni push, e niente file riscritto a ogni commit (un conflitto a ogni rebase); la build su Railway non vede la storia di
 * git, e il numero dei commit non c'e'.
 *
 * <p>Se il database non risponde all'avvio il numero non c'e', e il logo resta com'era: e' un'informazione, non qualcosa da
 * cui dipende la pagina.
 */
@Component
public class ReleaseNumber {

    private static final Logger log = LoggerFactory.getLogger(ReleaseNumber.class);

    /** La colonna {@code app_releases.build_key}. */
    static final int LONGEST_KEY = 64;

    private final JdbcTemplate jdbc;
    private final String buildKey;
    private volatile Integer number;

    public ReleaseNumber(JdbcTemplate jdbc, @Value("${RAILWAY_GIT_COMMIT_SHA:}") String commit,
            ObjectProvider<BuildProperties> build) {
        this.jdbc = jdbc;
        this.buildKey = keyOf(commit, build.getIfAvailable());
    }

    /** Il commit se c'e', altrimenti l'ora della build, altrimenti una chiave sola per chi non ha nessuna delle due. */
    static String keyOf(String commit, BuildProperties build) {
        String key = commit != null && !commit.isBlank() ? commit.strip()
                : build != null && build.getTime() != null ? "build-" + build.getTime() : "local";
        return key.length() > LONGEST_KEY ? key.substring(0, LONGEST_KEY) : key;
    }

    /** All'avvio: la riga di questa versione, se non c'e', e il suo numero. */
    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        try {
            jdbc.update("INSERT INTO app_releases (build_key) VALUES (?) ON CONFLICT (build_key) DO NOTHING", buildKey);
            number = jdbc.queryForObject("SELECT number FROM app_releases WHERE build_key = ?", Integer.class, buildKey);
        } catch (DataAccessException unreadable) {
            log.warn("Release number not read: the logo goes without it");
        }
    }

    /**
     * «v15.0», o null finché non c'e' un numero. Sempre con la cifra dopo il punto (Luca, 05/11: «Versione deve sempre finire
     * con un .cifra, in questo caso V15 diventa V15.0»): il numero contato dal database e' quello prima del punto.
     */
    public String label() {
        Integer n = number;
        return n == null ? null : "v" + n + ".0";
    }
}
