package app.myono.service;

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
 * <p><b>Tre cifre</b> (V215; Luca, 07/11: «ora la versione è v18.9 portiamolo formato a es: v1.8.9»; prima, dal 05/11, due,
 * V203). Una versione piccola sale l'ultima cifra (v1.8.9 → v1.8.10), una grande quella in mezzo e azzera l'ultima (→ v1.9.0),
 * una maggiore la prima e azzera le altre (→ v2.0.0). Lo dice il messaggio del commit ({@code RAILWAY_GIT_COMMIT_MESSAGE}): la
 * riga «Versione: grande» ({@link #isBig}) o «Versione: maggiore» ({@link #isMajor}); senza, piccola, perche' la gran parte
 * dei rilasci sono correzioni. Il numero di una versione nuova si calcola da quella piu' alta gia' partita, nella stessa
 * istruzione che la scrive.
 *
 * <p><b>E il numero si scrive nel registro all'avvio</b> (Luca, 07/11: «Alla fine di ogni push devi dirmi che numero di
 * versione corrisponde»): chi rilascia lo legge nei log del deploy, senza aprire il sito.
 *
 * <p>Se il database non risponde all'avvio il numero non c'e', e il logo resta com'era: e' un'informazione, non qualcosa da
 * cui dipende la pagina.
 */
@Component
public final class ReleaseNumber {

    private static final Logger log = LoggerFactory.getLogger(ReleaseNumber.class);

    /** La colonna {@code app_releases.build_key}. */
    static final int LONGEST_KEY = 64;

    /** La riga che fa di un commit una versione grande: in una riga sua del messaggio, maiuscole o no. */
    private static final java.util.regex.Pattern BIG =
            java.util.regex.Pattern.compile("(?im)^\\s*versione:\\s*grande\\s*$");

    /** La riga che fa di un commit una versione maggiore, la prima cifra. */
    private static final java.util.regex.Pattern MAJOR =
            java.util.regex.Pattern.compile("(?im)^\\s*versione:\\s*maggiore\\s*$");

    private final JdbcTemplate jdbc;
    private final String buildKey;
    private final boolean big;
    private final boolean major;
    private volatile String label;

    public ReleaseNumber(JdbcTemplate jdbc, @Value("${RAILWAY_GIT_COMMIT_SHA:}") String commit,
            @Value("${RAILWAY_GIT_COMMIT_MESSAGE:}") String message, ObjectProvider<BuildProperties> build) {
        this.jdbc = jdbc;
        this.buildKey = keyOf(commit, build.getIfAvailable());
        this.big = isBig(message);
        this.major = isMajor(message);
    }

    /** Se il messaggio del commit dice «Versione: grande», in una riga sua. */
    static boolean isBig(String message) {
        return message != null && BIG.matcher(message).find();
    }

    /** Se il messaggio del commit dice «Versione: maggiore», in una riga sua. */
    static boolean isMajor(String message) {
        return message != null && MAJOR.matcher(message).find();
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
            // La versione dopo la piu' alta gia' partita: maggiore, la prima cifra dopo e .0.0; grande, quella in mezzo dopo e
            // .0; piccola, l'ultima dopo. La prima di tutte e' v1.0.0. Lo stesso commit ridistribuito non scrive niente e
            // ritrova la sua riga.
            jdbc.update("""
                    INSERT INTO app_releases (build_key, major, minor, patch)
                    SELECT ?,
                           CASE WHEN top.major IS NULL THEN 1 WHEN ? THEN top.major + 1 ELSE top.major END,
                           CASE WHEN top.major IS NULL OR ? THEN 0 WHEN ? THEN top.minor + 1 ELSE top.minor END,
                           CASE WHEN top.major IS NULL OR ? OR ? THEN 0 ELSE top.patch + 1 END
                    FROM (SELECT 1) AS one
                    LEFT JOIN (SELECT major, minor, patch FROM app_releases WHERE major IS NOT NULL AND patch IS NOT NULL
                               ORDER BY major DESC, minor DESC, patch DESC LIMIT 1) AS top ON true
                    ON CONFLICT (build_key) DO NOTHING
                    """, buildKey, major, major, big, major, big);
            List<Map<String, Object>> mine = jdbc.queryForList(
                    "SELECT major, minor, patch FROM app_releases WHERE build_key = ?", buildKey);
            if (!mine.isEmpty() && mine.get(0).get("major") != null && mine.get(0).get("patch") != null) {
                label = "v" + mine.get(0).get("major") + "." + mine.get(0).get("minor") + "." + mine.get(0).get("patch");
                log.info("Release {} running", label);
            }
        } catch (DataAccessException unreadable) {
            log.warn("Release number not read: the logo goes without it");
        }
    }

    /**
     * «v1.8.9», o null finché non c'e' un numero. Sempre con tre cifre (Luca, 07/11; prima «v15.0», 05/11: «Versione deve
     * sempre finire con un .cifra»).
     */
    public String label() {
        return label;
    }
}
