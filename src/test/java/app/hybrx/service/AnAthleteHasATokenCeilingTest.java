package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AiCall;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.AthleteAiSpend;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Un atleta ha un tetto anche in token, sopra ai contatori di ogni corsia (S-251; Luca, 23/10: *«Abbassa i token per
 * user alla metà»*, cioè 500.000 invece del milione proposto).
 *
 * <p>I contatori dicono quante volte; i token quanto. Dentro le sue 25 domande, facendole tutte con gli strumenti e le
 * foto, un'atleta arrivava a 7-8 milioni di token, e il fusibile di tutta l'app è a 10: due così spegnevano il coach a
 * tutti per un giorno. Il tetto somma tutte le righe dell'atleta nella sua finestra, e ferma ogni corsia che si prenota;
 * le ricerche nelle note e i controlli delle risposte no, perché sono parte di una risposta già pagata.
 */
class AnAthleteHasATokenCeilingTest {

    private static final long CAP = 500_000;

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final UUID athlete = UUID.randomUUID();
    private final Instant midnight = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();

    // 10 al minuto, 25 domande, 16 commenti, 5 foto, 100 per la piattaforma, 20 insieme, nessun tetto
    // in token di piattaforma, 30 riletture, e il tetto in token dell'atleta.
    private AiBudgetGuard guard(String unlimited, long cap) {
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), new AiMetrics(registry),
                TestClocks.utc(), accounts, unlimited, 10, 25, 16, 5, 25, 16, 5, 100, 20, 0, 30, cap);
    }

    private void spent(long tokens) {
        when(calls.sumTokensFor(eq(athlete), any(Instant.class))).thenReturn(tokens);
        when(calls.spentFor(eq(athlete), any(Instant.class), anyString())).thenReturn(new AthleteAiSpend(0L, 0L, tokens));
    }

    private double refusals() {
        Counter counter = registry.find("ai.refusals").tag("reason", "athlete_token_cap").counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    @DisplayName("sotto il tetto ogni corsia passa, e la somma si legge dalla finestra dell'atleta")
    void underTheCeilingEveryLanePasses() {
        spent(CAP - 1);
        AiBudgetGuard guard = guard("", CAP);

        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.reserve(athlete, "chat").refused()).isFalse();
        assertThat(guard.photoAllowance(athlete)).isNull();
        assertThat(guard.reserveAdvice(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run").refused()).isFalse();
        verify(calls, org.mockito.Mockito.atLeastOnce()).sumTokensFor(athlete, midnight);
    }

    @Test
    @DisplayName("al tetto si fermano domande, foto, commenti, riletture e lavori notturni, e non si scrive niente")
    void atTheCeilingEveryReservedLaneStops() {
        spent(CAP);
        AiBudgetGuard guard = guard("", CAP);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reserve(athlete, "chat").refusal()).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.photoAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "chat").refusal())
                .as("la frase delle foto direbbe «hai usato le 5 foto»: non è vero")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.adviceAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reserveAdvice(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run").refused()).isTrue();
        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
        assertThat(guard.reserveService(athlete, "insight").refused()).isTrue();
        verify(calls, never()).save(any(AiCall.class));
        assertThat(refusals()).as("ogni rifiuto arriva al contatore").isEqualTo(8);
    }

    @Test
    @DisplayName("le note da un modulo restano sotto il loro tetto, non sotto quello in token")
    void aNoteFromAFormIsNotRefused() {
        spent(CAP * 2);

        assertThat(guard("", CAP).reserveFormNote(athlete).refused()).isFalse();
    }

    @Test
    @DisplayName("al tetto la barra delle domande e dei commenti dice zero, anche se il conto delle righe no")
    void theBarSaysNothingIsLeft() {
        spent(CAP);

        AiBudgetGuard.Allowance left = guard("", CAP).allowance(athlete);
        assertThat(left.left()).isZero();
        assertThat(left.adviceLeft()).isZero();
        assertThat(left.cap()).isEqualTo(25);
    }

    @Test
    @DisplayName("un account illimitato non ha il tetto in token, come non ha le corsie")
    void anUnlimitedAccountIsExempt() {
        UserAccount account = mock(UserAccount.class);
        when(account.getEmail()).thenReturn("founder@example.com");
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        spent(CAP * 10);

        AiBudgetGuard guard = guard("founder@example.com", CAP);
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "chat").refused()).isFalse();
    }

    @Test
    @DisplayName("zero lo spegne, e non si conta nemmeno")
    void zeroSwitchesItOff() {
        spent(CAP * 10);

        assertThat(guard("", 0).checkAllowance(athlete)).isNull();
        verify(calls, never()).sumTokensFor(any(), any(Instant.class));
    }
}
