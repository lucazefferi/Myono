package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.BetaAccess;
import app.hybrx.model.BetaAccessStatus;
import app.hybrx.model.HeardAbout;

/**
 * La porta della beta chiusa.
 *
 * <p><i>"Non voglio permettere a tutti di registrarsi, o meglio voglio che quando ti registri e fai
 * submit la registrazione vada a buon fine solo se sei uno degli utenti censiti a poterla usare,
 * altrimenti ti esce un form per chiedere l'accesso."</i>
 *
 * <p>Quello che viene fissato qui e' il verso della porta: chiusa a meno che qualcosa non dica
 * esplicitamente il contrario. Ogni altro esito - indirizzo sconosciuto, richiesta in attesa,
 * rifiutato, stato scritto a mano in modo che l'applicazione non riconosce - deve valere no.
 */
class BetaAccessTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/BetaAccessService.java");
    private static final Path REGISTRATION =
            Path.of("src/main/java/app/hybrx/service/RegistrationService.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V69__beta_access.sql");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    // ---------- il verso della porta ----------

    @Test
    @DisplayName("solo ALLOWED apre la porta: tutto il resto la tiene chiusa")
    void onlyAllowedOpensTheDoor() {
        assertThat(BetaAccess.allowed(java.util.UUID.randomUUID(), "a@b.it").isAllowed()).isTrue();

        BetaAccess asking = BetaAccess.requestedBy(java.util.UUID.randomUUID(), "a@b.it",
                null, HeardAbout.UNSPECIFIED, null);
        assertThat(asking.isAllowed()).as("chi ha solo chiesto non entra").isFalse();
        assertThat(asking.getStatus()).contains(BetaAccessStatus.REQUESTED);
    }

    /**
     * Uno stato illeggibile vale "non ammesso", mai un valore di riserva.
     *
     * <p>E' la differenza fra questo enum e quelli dell'aspetto: un accento sconosciuto diventa il
     * rosa e non fa danni, uno stato sconosciuto che diventasse ALLOWED aprirebbe la porta a chi ha
     * scritto una stringa nella colonna.
     */
    @Test
    @DisplayName("uno stato che non riconosciamo non e' un permesso")
    void anUnreadableStatusIsNotAPermission() {
        assertThat(BetaAccessStatus.fromId("allowed")).contains(BetaAccessStatus.ALLOWED);
        assertThat(BetaAccessStatus.fromId(" REFUSED ")).contains(BetaAccessStatus.REFUSED);
        assertThat(BetaAccessStatus.fromId("ADMIN")).isEmpty();
        assertThat(BetaAccessStatus.fromId(null)).isEmpty();
        assertThat(BetaAccessStatus.fromId("' OR 1=1 --")).isEmpty();
    }

    /** Due grafie dello stesso indirizzo sarebbero due decisioni sulla stessa persona. */
    @Test
    @DisplayName("l'indirizzo e' normalizzato come quello degli account")
    void addressesAreNormalised() {
        assertThat(BetaAccess.normalise("  Davide.R@Example.COM ")).isEqualTo("davide.r@example.com");
        assertThat(BetaAccess.normalise(null)).isEmpty();
    }

    /** Una risposta assente o inventata non fa perdere la richiesta: non decide niente. */
    @Test
    @DisplayName("come ci hai conosciuto e' un insieme chiuso, e non rifiuta mai nulla")
    void heardAboutIsAClosedSet() {
        assertThat(HeardAbout.fromIdOrUnspecified("instagram")).isEqualTo(HeardAbout.INSTAGRAM);
        assertThat(HeardAbout.fromIdOrUnspecified("<script>alert(1)</script>"))
                .isEqualTo(HeardAbout.UNSPECIFIED);
        assertThat(HeardAbout.fromIdOrUnspecified(null)).isEqualTo(HeardAbout.UNSPECIFIED);
    }

    // ---------- dove sta la porta ----------

    /**
     * Nel servizio che crea l'account, non nel controller e non nella pagina.
     *
     * <p>E' l'unico punto in cui un account viene creato, quindi e' l'unico posto dove chiuderla che
     * valga anche per la strada che qualcuno aggiungera' il mese prossimo. Un controllo nella pagina
     * e' un suggerimento; un controllo qui e' una porta.
     */
    @Test
    @DisplayName("il controllo sta dentro RegistrationService, dove nascono gli account")
    void theGateIsInTheServiceThatCreatesAccounts() throws IOException {
        String registration = read(REGISTRATION);

        assertThat(registration).contains("if (!beta.isAllowed(form.getEmail()))");
        assertThat(registration.indexOf("beta.isAllowed"))
                .as("prima di sapere se l'indirizzo e' gia' preso: chi non puo' registrarsi non deve"
                        + " nemmeno scoprirlo")
                .isLessThan(registration.indexOf("users.emailInUse"));
        assertThat(registration.indexOf("beta.isAllowed"))
                .as("e prima di creare qualunque cosa")
                .isLessThan(registration.indexOf("users.createAccount"));
    }

    // ---------- il modulo, e cosa non racconta ----------

    /**
     * La stessa risposta per ogni esito.
     *
     * <p>Nuova richiesta, seconda richiesta dallo stesso indirizzo, indirizzo gia' rifiutato, modulo
     * compilato male: se rispondessero cose diverse, il modulo diventerebbe un modo per chiedere
     * all'applicazione quali indirizzi conosce, un tentativo alla volta.
     */
    @Test
    @DisplayName("chiedere due volte non dice che si e' gia' chiesto")
    void askingTwiceSaysNothing() throws IOException {
        String service = read(SERVICE);
        String controller = read(
                Path.of("src/main/java/app/hybrx/controller/AuthController.java"));

        assertThat(service)
                .as("un indirizzo gia' noto esce in silenzio, senza sovrascrivere la sua decisione")
                .contains("if (known.isPresent()) {");
        assertThat(controller)
                .as("una risposta sola per ogni strada: limite superato, modulo invalido, script,"
                        + " richiesta buona")
                .contains("private String answerTheSameWay(RedirectAttributes redirectAttributes)");
        assertThat(controller.split("answerTheSameWay\\(redirectAttributes\\)", -1).length - 1)
                .as("e ogni uscita del metodo la usa")
                .isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("il modulo pubblico e' limitato per IP e ha il campo trappola")
    void theFormIsBounded() throws IOException {
        String controller = read(
                Path.of("src/main/java/app/hybrx/controller/AuthController.java"));
        String form = read(Path.of("src/main/java/app/hybrx/dto/BetaRequestForm.java"));

        assertThat(controller)
                .as("il limite si consuma prima di qualunque lavoro sul database")
                .contains("rateLimiter.tryConsume(\"beta:ip:\" + ip");
        assertThat(controller).contains("betaForm.looksAutomated()");
        assertThat(form)
                .as("ogni campo e' limitato sul server, non solo con un maxlength nel markup")
                .contains("@Size(max = 255)")
                .contains("@Size(max = 120)")
                .contains("@Size(max = 500)")
                .as("e la trappola deve arrivare vuota")
                .contains("@Size(max = 0)");
    }

    /**
     * L'indirizzo non finisce nei log.
     *
     * <p>Un log sopravvive alla cancellazione della riga, lo legge chiunque possa leggere i log e va
     * dove vanno i log. Vale la pena registrare che una richiesta e' arrivata; chi era sta nella
     * tabella, dove si puo' cancellare.
     */
    @Test
    @DisplayName("i log dicono che e' successo, non a chi")
    void logsDoNotCarryTheAddress() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("securityLog.info(\"Closed beta: an access request was received\")");

        // Le sole righe che scrivono nel log, non tutto il file: findByEmail(email) e' codice
        // legittimo, ed e' quello che un controllo sul file intero scambiava per una fuga.
        List<String> logLines = service.lines()
                .filter(line -> line.contains("securityLog."))
                .toList();
        assertThat(logLines).as("il servizio scrive nel log").isNotEmpty();
        assertThat(logLines)
                .as("nessuna riga di log passa un indirizzo, in nessuna forma - getEmail() compreso."
                        + " Contare quanti sono va bene: e' chi sono che non deve finire li'")
                .noneMatch(line -> line.toLowerCase(java.util.Locale.ROOT).contains("email"));
    }

    // ---------- i dati personali, e dove non stanno ----------

    /**
     * Nessun indirizzo nella migrazione.
     *
     * <p>Un indirizzo email e' un dato personale, e in una migrazione resta nella cronologia del
     * repository per sempre: anche dopo averlo tolto, anche se il repository e' privato. Chi puo'
     * entrare arriva dall'ambiente e viene riversato all'avvio.
     */
    @Test
    @DisplayName("la migrazione non contiene nessun indirizzo")
    void theMigrationSeedsNobody() throws IOException {
        String migration = read(MIGRATION);

        assertThat(migration).doesNotContain("@");
        assertThat(migration)
                .as("la tabella nasce vuota")
                .doesNotContain("INSERT");
        assertThat(read(SERVICE))
                .as("gli indirizzi ammessi arrivano dall'ambiente")
                .contains("@Value(\"${app.beta.allowed:}\")");
    }

    /**
     * Cancellare l'account cancella anche la riga della beta.
     *
     * <p>La riga e' agganciata all'indirizzo e non all'account - esiste da prima che l'account
     * esista - quindi nessuna chiave esterna la porta via. Lasciarla vorrebbe dire due cose sbagliate
     * insieme: un indirizzo ancora scritto dopo che il suo proprietario ha chiesto di essere
     * dimenticato, e la porta aperta per chiunque si registri con quell'indirizzo domani.
     */
    @Test
    @DisplayName("cancellare l'account dimentica anche l'indirizzo")
    void deletingAnAccountForgetsTheAddress() throws IOException {
        String users = read(Path.of("src/main/java/app/hybrx/service/UserService.java"));

        int forget = users.indexOf("beta.forget(email)");
        assertThat(forget).as("la riga viene tolta").isGreaterThan(0);
        assertThat(forget)
                .as("prima della cancellazione, o l'indirizzo non c'e' piu' da leggere")
                .isLessThan(users.indexOf("users.deleteById(userId)"));

        // L'altra cosa agganciata all'indirizzo e non all'account: la tabella dei dispositivi
        // ricordati di Spring, indicizzata sul nome utente e senza chiave esterna verso users. Il
        // gettone rimasto non fa entrare nessuno - l'account che dovrebbe caricare non c'e' piu' -
        // ma e' un indirizzo scritto da qualche parte dopo una cancellazione che promette il
        // contrario.
        int devices = users.indexOf("rememberedDevices.removeUserTokens(email)");
        assertThat(devices).as("anche i dispositivi ricordati se ne vanno").isGreaterThan(0);
        assertThat(devices).isLessThan(users.indexOf("users.deleteById(userId)"));
    }
}
