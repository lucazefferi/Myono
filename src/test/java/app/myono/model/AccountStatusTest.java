package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Chi puo' accedere, mentre la beta e' chiusa.
 *
 * <p><i>"Aggiungiamoci una colonna alla tabella user con account status: quando le persone si
 * registrano io a mano andro' a settare la colonna ad Active, in futuro quel Active sara' impostato
 * tramite conferma email."</i>
 *
 * <p>Il verso e' l'opposto della lista di indirizzi ammessi che c'era prima, e in meglio: chiunque
 * puo' registrarsi, nessuno entra finche' non e' attivato. Una registrazione non e' piu' un rifiuto
 * da spiegare, e' una richiesta che ha gia' lasciato tutto quello che serve - e la conferma via
 * email, quando arrivera', non e' una funzionalita' diversa: e' solo chi scrive ACTIVE al posto di
 * una persona.
 */
class AccountStatusTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V70__account_status.sql");
    private static final Path ACCOUNT = Path.of("src/main/java/app/myono/model/UserAccount.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Un solo stato apre la porta. Il valore predefinito e' quello che la tiene chiusa. */
    @Test
    @DisplayName("solo ACTIVE puo' accedere, e un account nasce in attesa")
    void onlyActiveSignsIn() {
        assertThat(AccountStatus.ACTIVE.canSignIn()).isTrue();
        assertThat(AccountStatus.PENDING.canSignIn()).isFalse();
        assertThat(AccountStatus.SUSPENDED.canSignIn()).isFalse();

        assertThat(new UserAccount().getAccountStatus())
                .as("un account appena costruito non e' ancora attivo")
                .isEqualTo(AccountStatus.PENDING);
        assertThat(new UserAccount().isEnabled()).isFalse();
    }

    /**
     * Uno stato illeggibile non e' un permesso.
     *
     * <p>La differenza rispetto agli enum dell'aspetto: un accento sconosciuto diventa il rosa e non
     * fa danni, uno stato sconosciuto che diventasse ACTIVE farebbe entrare chi ha scritto una
     * stringa nella colonna.
     */
    @Test
    @DisplayName("uno stato che non riconosciamo lascia la porta chiusa")
    void anUnreadableStatusIsNotAPermission() {
        assertThat(AccountStatus.fromIdOrPending("active")).isEqualTo(AccountStatus.ACTIVE);
        assertThat(AccountStatus.fromIdOrPending(" SUSPENDED ")).isEqualTo(AccountStatus.SUSPENDED);
        assertThat(AccountStatus.fromIdOrPending("ADMIN")).isEqualTo(AccountStatus.PENDING);
        assertThat(AccountStatus.fromIdOrPending(null)).isEqualTo(AccountStatus.PENDING);
        assertThat(AccountStatus.fromIdOrPending("' OR 1=1 --")).isEqualTo(AccountStatus.PENDING);
    }

    /** Una verita' sola: Spring legge lo stato, non un secondo campo che potrebbe smentirlo. */
    @Test
    @DisplayName("isEnabled deriva dallo stato invece di stargli accanto")
    void thereIsOnlyOneTruth() throws IOException {
        String account = read(ACCOUNT);

        assertThat(account).contains("return getAccountStatus().canSignIn();");
        assertThat(account)
                .as("la colonna enabled se n'e' andata con V70")
                .doesNotContain("@Column(name = \"enabled\"");
    }

    /**
     * Nessuna etichetta, per ora, ed e' voluto.
     *
     * <p>I tre stati non compaiono su nessuna schermata: si leggono nella tabella e si scrivono a
     * mano. Tre righe nei due dizionari sarebbero testo per qualcosa che nessuno vede, che e'
     * esattamente cio' che UnusedMessageKeyTest chiama codice morto - e arriveranno scritte accanto
     * alla schermata che le mostrera'.
     */
    @ParameterizedTest
    @DisplayName("ogni stato e' ammesso dal CHECK della colonna")
    @EnumSource(AccountStatus.class)
    void isStorable(AccountStatus status) throws IOException {
        assertThat(read(MIGRATION))
                .as("il CHECK rifiuterebbe " + status)
                .contains("'" + status.id() + "'");
    }

    /**
     * Chi c'era dentro resta dentro.
     *
     * <p>Un rilascio non e' un motivo per chiudere fuori qualcuno: gli account che esistono
     * diventano ACTIVE, i nuovi nascono PENDING perche' quello e' il valore predefinito della
     * colonna.
     */
    @Test
    @DisplayName("gli account che esistono gia' restano dentro")
    void existingAccountsStayIn() throws IOException {
        String migration = read(MIGRATION);

        assertThat(migration).contains("ADD COLUMN account_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'");
        assertThat(migration).contains("SET account_status = CASE WHEN enabled THEN 'ACTIVE' ELSE 'SUSPENDED' END");
        assertThat(migration)
                .as("e la tabella della vecchia lista di indirizzi se ne va con lei")
                .contains("DROP TABLE IF EXISTS beta_access");
        assertThat(migration).contains("DROP COLUMN enabled");
    }

    /**
     * Chi non e' ancora attivo non ha sbagliato la password, e non gli si dice che l'ha sbagliata.
     *
     * <p>Non e' un'enumerazione: per arrivare a questo messaggio bisogna gia' aver indovinato la
     * password, e chi conosce la password sa gia' che l'account esiste.
     */
    @Test
    @DisplayName("l'accesso di un account in attesa ha un messaggio suo")
    void aPendingSignInSaysSo() throws IOException {
        // Il gestore del fallimento e' una classe sua dal 23/09 (S-018) e legge lo stato dall'eccezione;
        // la password la controlla prima il fornitore (SecurityConfig.passwordFirst, S-248, 03/10). La stessa
        // garanzia e' provata dal vivo, contando i BCrypt, in TheSignInChecksThePasswordOnceTest.
        assertThat(read(Path.of("src/main/java/app/myono/security/FailedLoginHandler.java")))
                .contains("failure instanceof DisabledException ? \"login.pending\"")
                .contains("request.getRequestDispatcher(REFUSED_VIEW).forward(request, response);");
        assertThat(read(Path.of("src/main/java/app/myono/config/SecurityConfig.java")))
                .contains("provider.setPreAuthenticationChecks(nothingBeforeThePassword -> { });");
        /*
         * Dal taglio 10 l'avviso e' uno solo, scelto dal controller (AuthController.chooseTheNotice): «in
         * attesa» e' una notizia, non un allarme, e la pagina la disegna .alert-notice. Resa per davvero, con
         * la sua frase, in TheEntranceHoldsItsRulesTest.pendingAndSuspendedAreNotices (il commento nominava
         * due prove che la pagina d'attesa non la rendono, e «in attesa» in rosso restava verde: verifica delle
         * prove del taglio 10, A2); qui le due meta' del contratto nel sorgente.
         *
         * .alert-notice e non .alert-success: quest'ultima e' l'avviso a comparsa che sfuma dopo
         * quattro secondi. Va bene per "salvato" - la conferma di un gesto appena fatto - e non va
         * bene per una notizia da leggere: "l'account esiste ma va attivato" sfumato via mentre gli
         * occhi sono ancora sul modulo e' un messaggio che non e' mai stato dato.
         */
        String login = read(Path.of("src/main/resources/templates/auth/login.html"))
                .replaceAll("(?s)<!--.*?-->", "");
        assertThat(login)
                .as("le notizie sulla beta restano in pagina, non sfumano")
                .contains("th:classappend=\"${signInNoticeIsAlert} ? 'alert-error' : 'alert-notice'\"")
                .doesNotContain("alert-success");
        // Dal 14/11 il rifiuto arriva con l'inoltro, non con ?pending, e il tono lo decide l'elenco degli allarmi:
        // «in attesa» non c'è (TheEntranceHoldsItsRulesTest lo rende).
        assertThat(read(Path.of("src/main/java/app/myono/controller/AuthController.java")))
                .contains("alert = ALERTS.contains(refused);")
                .contains("\"login.error\", \"login.failed.check\", app.myono.exception.ServerBusyException.SENTENCE);");
        /*
         * SENZA I COMMENTI. Questa e' un'asserzione di ASSENZA - ".alert-notice" non deve comparire
         * in un selettore raggruppato, o si prenderebbe la posizione e l'animazione del gruppo - e le
         * asserzioni di assenza sono quelle su cui la trappola dei commenti morde piu' forte: il
         * commento che spiega perche' una cosa non c'e' e' l'unico posto in cui quella cosa deve
         * essere nominata. E' successo: una regola nuova spiegava nel suo commento che il colore
         * "lo porta gia' .alert-notice, che e' il motivo per cui questa regola non lo nomina" - e
         * quella virgola ha fatto fallire questo test su un foglio corretto.
         */
        String css = read(Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css)
                .as("e .alert-notice non prende ne' posizione ne' animazione")
                .contains(".alert-notice {")
                .doesNotContain(".alert-notice,");
        assertThat(read(Path.of("src/main/java/app/myono/controller/AuthController.java")))
                .as("e la registrazione dice che l'account e' stato creato in attesa")
                .contains("\"registration.pending\"");
    }
}
