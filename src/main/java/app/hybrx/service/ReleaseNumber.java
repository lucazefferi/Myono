package app.hybrx.service;

import java.util.List;
import java.util.Map;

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
 * <p><b>E la cifra dopo il punto</b> (V203; Luca, 05/11: «Si implementa i numeri dopo il . Per piccole modifiche»): una
 * versione piccola sale dopo il punto, una grande sale prima e torna a .0. Grande e' il commit con la riga «Versione: grande»
 * nel messaggio ({@code RAILWAY_GIT_COMMIT_MESSAGE}, {@link #isBig}); senza, piccola, perche' la gran parte dei rilasci sono
 * correzioni. Il numero di una versione nuova si calcola da quella piu' alta gia' partita, nella stessa istruzione che la
 * scrive.
 *
 * <p>Se il database non risponde all'avvio il numero non c'e', e il logo resta com'era: e' un'informazione, non qualcosa da
 * cui dipende la pagina.
 */
@Component
public class ReleaseNumber {

    private static final Logger log = LoggerFactory.getLogger(ReleaseNumber.class);

    /** La colonna {@code app_releases.build_key}. */
    static final int LONGEST_KEY = 64;

    /** La riga che fa di un commit una versione grande: in una riga sua del messaggio, maiuscole o no. */
    private static final java.util.regex.Pattern BIG =
            java.util.regex.Pattern.compile("(?im)^\\s*versione:\\s*grande\\s*$");

    private final JdbcTemplate jdbc;
    private final String buildKey;
    private final boolean big;
    private volatile String label;

    public ReleaseNumber(JdbcTemplate jdbc, @Value("${RAILWAY_GIT_COMMIT_SHA:}") String commit,
            @Value("${RAILWAY_GIT_COMMIT_MESSAGE:}") String message, ObjectProvider<BuildProperties> build) {
        this.jdbc = jdbc;
        this.buildKey = keyOf(commit, build.getIfAvailable());
        this.big = isBig(message);
    }

    /** Se il messaggio del commit dice «Versione: grande», in una riga sua. */
    static boolean isBig(String message) {
        return message != null && BIG.matcher(message).find();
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
            // La versione dopo la piu' alta gia' partita: grande, il numero dopo e .0; piccola, lo stesso numero e la cifra
            // dopo. Lo stesso commit ridistribuito non scrive niente e ritrova la sua riga.
            jdbc.update("""
                    INSERT INTO app_releases (build_key, major, minor)
                    SELECT ?, CASE WHEN ? THEN COALESCE(top.major, 0) + 1 ELSE COALESCE(top.major, 1) END,
                              CASE WHEN ? OR top.major IS NULL THEN 0 ELSE top.minor + 1 END
                    FROM (SELECT 1) AS one
                    LEFT JOIN (SELECT major, minor FROM app_releases WHERE major IS NOT NULL
                               ORDER BY major DESC, minor DESC LIMIT 1) AS top ON true
                    ON CONFLICT (build_key) DO NOTHING
                    """, buildKey, big, big);
            List<Map<String, Object>> mine = jdbc.queryForList(
                    "SELECT major, minor FROM app_releases WHERE build_key = ?", buildKey);
            if (!mine.isEmpty() && mine.get(0).get("major") != null) {
                label = "v" + mine.get(0).get("major") + "." + mine.get(0).get("minor");
            }
        } catch (DataAccessException unreadable) {
            log.warn("Release number not read: the logo goes without it");
        }
    }

    /**
     * «v15.0», «v15.1», o null finché non c'e' un numero. Sempre con la cifra dopo il punto (Luca, 05/11: «Versione deve sempre
     * finire con un .cifra, in questo caso V15 diventa V15.0»).
     */
    public String label() {
        return label;
    }
}
