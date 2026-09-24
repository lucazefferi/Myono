package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;

/**
 * La finestra da cui si conta l'allowance AI non si accorcia cambiando fuso orario.
 *
 * <p>Trovato da un audit di sicurezza sull'intero branch, come <b>F-BL-01</b>, severita' alta. Il
 * tetto giornaliero contava le chiamate da {@code startOfToday(userId)}, cioe' dalla mezzanotte nel
 * fuso dell'atleta, e il fuso lo cambia l'atleta con {@code POST /timezone} quante volte vuole. Gli
 * offset vanno da UTC-12 a UTC+14, quindi in ogni istante esiste un fuso la cui mezzanotte e' appena
 * passata: bastava sceglierlo perche' l'inizio della finestra diventasse "adesso" e il conteggio del
 * giorno tornasse a zero.
 *
 * <p>Non era un problema di riservatezza. Era il conto dell'operatore, e la disponibilita' del coach
 * per tutti gli altri: il tetto di deployment limita l'installazione, non la persona, quindi un solo
 * account poteva consumarlo e lasciare gli altri atleti senza risposte.
 *
 * <p>E' lo stesso invariante che il progetto difende altrove <em>e per iscritto</em>: il reset dei
 * dati registrati tiene apposta {@code ai_calls}, perche' cancellarla <i>"would hand the athlete a
 * fresh twenty-five interactions on demand - a reset button that is also a way around the limit"</i>.
 * Stessa porta, era aperta da un'altra parte.
 */
class AllowanceWindowTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private UserAccountRepository users;
    private AthleteClock clock;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        account = new UserAccount(ATHLETE, "athlete@example.com", "hash", "Davide", Instant.now());
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));
        // The one writer of the window (scan S-101): here it opens, as it does on an account with no
        // window open.
        when(users.openAllowanceWindow(eq(ATHLETE), any(), any(), any())).thenReturn(1);
        clock = new AthleteClock(users, "Europe/Rome");
    }

    /**
     * <b>Scan S-101.</b> Two requests of the same athlete opening the window at the same instant:
     * the second updates nothing, and the window is the first one's - read from the database, not
     * from the copy in memory, which still has none.
     */
    @Test
    @DisplayName("se un'altra richiesta l'ha appena aperta, la finestra e' quella")
    void aWindowOpenedMeanwhileIsTheWindow() {
        Instant openedByTheOther = Instant.now().minusSeconds(2);
        when(users.openAllowanceWindow(eq(ATHLETE), any(), any(), any())).thenReturn(0);
        when(users.findAllowanceFrom(ATHLETE)).thenReturn(Optional.of(openedByTheOther));

        assertThat(clock.allowanceWindowStart(ATHLETE)).isEqualTo(openedByTheOther);
    }

    /** L'attacco, esattamente come sarebbe stato eseguito. */
    @Test
    @DisplayName("cambiare fuso non sposta la finestra gia' aperta")
    void changingZoneDoesNotResetTheCount() {
        account.setTimeZone("Europe/Rome");
        Instant opened = clock.allowanceWindowStart(ATHLETE);

        // Il giro che azzerava il contatore: si cerca un fuso in cui mezzanotte e' appena passata.
        // Ce n'e' sempre uno, ovunque siano le lancette: gli offset vanno da UTC-12 a UTC+14.
        for (String zone : new String[] {
                "Pacific/Kiritimati", "Etc/GMT+12", "Asia/Tokyo", "America/Los_Angeles", "UTC"}) {
            account.setTimeZone(zone);
            assertThat(clock.allowanceWindowStart(ATHLETE))
                    .as("con il fuso %s la finestra si e' spostata: il conteggio ripartirebbe", zone)
                    .isEqualTo(opened);
        }
    }

    @Test
    @DisplayName("la finestra si apre una volta sola e resta scritta")
    void theWindowIsWrittenDown() {
        Instant opened = clock.allowanceWindowStart(ATHLETE);

        assertThat(account.getAiAllowanceFrom())
                .as("da qui si contano le chiamate")
                .isEqualTo(opened);
        assertThat(account.getAiAllowanceUntil())
                .as("e fin qui questa finestra e' quella in corso")
                .isAfter(opened);
        assertThat(clock.allowanceWindowStart(ATHLETE))
                .as("una seconda lettura non ne apre un'altra")
                .isEqualTo(opened);
    }

    /**
     * La falla di lato, chiusa prima che qualcuno la trovasse.
     *
     * <p>Senza un minimo, al momento in cui una finestra scade basterebbe scegliere un fuso in cui
     * mancano due minuti a mezzanotte per aprirne una da due minuti - e poi un'altra, e un'altra.
     * Il tetto giornaliero diventerebbe un tetto al minuto.
     */
    @Test
    @DisplayName("una finestra non puo' essere corta, comunque la si apra")
    void aWindowIsNeverShort() {
        for (String zone : new String[] {
                "Pacific/Kiritimati", "Etc/GMT+12", "Asia/Tokyo", "Pacific/Chatham", "UTC"}) {
            account.openAiAllowanceWindow(null, null);
            account.setTimeZone(zone);

            Instant from = clock.allowanceWindowStart(ATHLETE);
            assertThat(Duration.between(from, account.getAiAllowanceUntil()))
                    .as("finestra aperta nel fuso %s", zone)
                    .isGreaterThanOrEqualTo(Duration.ofHours(20));
        }
    }

    /**
     * Chi viaggia davvero non viene punito.
     *
     * <p>Il fuso nuovo conta dalla finestra successiva: chi vola continua ad azzerarsi alla propria
     * mezzanotte, solo a partire dal giorno dopo. Se la correzione avesse ignorato il fuso del tutto
     * questo non sarebbe vero, ed e' la ragione per cui non l'ha ignorato.
     */
    @Test
    @DisplayName("il fuso nuovo vale dalla finestra dopo")
    void theNewZoneCountsFromTheNextWindow() {
        account.setTimeZone("Europe/Rome");
        Instant first = clock.allowanceWindowStart(ATHLETE);

        // La finestra scade: e' l'unico momento in cui il fuso corrente torna a decidere.
        account.openAiAllowanceWindow(first, Instant.now().minusSeconds(1));
        account.setTimeZone("Asia/Tokyo");

        assertThat(clock.allowanceWindowStart(ATHLETE))
                .as("scaduta la vecchia, se ne apre una nuova")
                .isAfter(first);
    }
}
