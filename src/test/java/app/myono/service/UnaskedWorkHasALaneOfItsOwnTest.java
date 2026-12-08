package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.model.AiCall;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Il lavoro che l'atleta non ha chiesto ha una corsia sua, e la notte non spende il giorno.
 *
 * <p><b>Scan S-113.</b> L'analisi notturna, la compattazione della chat e la lettura dei carichi
 * degli esercizi prenotavano fra le 25 domande dell'atleta: domande perse per un lavoro mai visto, e
 * con il fornitore giù una in più ogni mezz'ora di visite alla home. <b>Scan S-007.</b> Sulle stesse
 * ventiquattro ore del tetto di piattaforma, il lavoro notturno poteva spenderlo tutto da solo, dai
 * cinquecento atleti in su. <b>Scan S-115.</b> E ogni rifiuto di corsia arriva al contatore.
 */
class UnaskedWorkHasALaneOfItsOwnTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    @org.junit.jupiter.api.extension.RegisterExtension
    final RefusalLines refusalLines = new RefusalLines();
    private final UUID athlete = UUID.randomUUID();
    // 10 a minute, 25 questions, 16 advice, 5 photos (both plans), 100 platform, 20 at once,
    // no token cap, 30 note readings.
    private final AiBudgetGuard guard = new AiBudgetGuard(
            calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(25, 16, 5, 0), TestCaps.monthly(calls),
                10, 100, 20, 0, 30);

    private long refusals(String reason) {
        return refusalLines.of(reason);
    }

    @Test
    @DisplayName("il lavoro non chiesto si scrive nella sua corsia, non fra le domande")
    void serviceWorkIsWrittenInItsLane() {
        assertThat(guard.reserveService(athlete, "insight").refused()).isFalse();

        ArgumentCaptor<AiCall> row = ArgumentCaptor.forClass(AiCall.class);
        verify(calls).save(row.capture());
        assertThat(row.getValue().getFeature()).isEqualTo(AiBudgetGuard.SERVICE_PREFIX + "insight");
    }

    @Test
    @DisplayName("la corsia ha un tetto per atleta, e il rifiuto si conta")
    void theLaneHasACeilingPerAthlete() {
        when(calls.countWithPrefixFor(eq(athlete), any(Instant.class), eq(AiBudgetGuard.SERVICE_PREFIX + "%")))
                .thenReturn(AiBudgetGuard.SERVICE_CALLS_PER_DAY);

        assertThat(guard.reserveService(athlete, "exercise-load").refused()).isTrue();
        assertThat(refusals("service_cap")).isEqualTo(1);
        verify(calls, never()).save(any());
    }

    /**
     * Luca, 08/12: <i>«Non ha mandato la notifica delle 20»</i>, <i>«Né il messaggio»</i>. Il riordino delle note delle 3:40
     * fa una chiamata per nota e andava avanti fino al tetto della corsia: la finestra dura almeno venti ore, e il 07/12 e
     * l'08/12 la domanda sulla nota, i carichi degli esercizi e la chiusura delle 20 trovavano la corsia piena.
     */
    @Test
    @DisplayName("il lavoro della notte lascia al giorno la sua parte della corsia")
    void theNightLeavesTheDayItsPart() {
        when(calls.countWithPrefixFor(eq(athlete), any(Instant.class), eq(AiBudgetGuard.SERVICE_PREFIX + "%")))
                .thenReturn(AiBudgetGuard.SERVICE_CALLS_PER_DAY - AiBudgetGuard.SERVICE_KEPT_FOR_THE_DAY);

        for (String night : AiBudgetGuard.NIGHT_SERVICE) {
            assertThat(guard.reserveService(athlete, night).refused()).as(night).isTrue();
        }
        assertThat(refusals("service_night_cap")).isEqualTo(AiBudgetGuard.NIGHT_SERVICE.size());
        verify(calls, never()).save(any());

        assertThat(guard.reserveService(athlete, "day-close").refused()).as("la chiusura delle 20").isFalse();
        assertThat(guard.reserveService(athlete, "exercise-load").refused()).isFalse();
    }

    @Test
    @DisplayName("la notte prende al più il 30% del tetto di piattaforma")
    void theNightTakesAShareOfThePlatform() {
        when(calls.countWithPrefixAcrossAllUsers(any(Instant.class), eq(AiBudgetGuard.SERVICE_PREFIX + "%")))
                .thenReturn(30L);                       // 30% of 100

        assertThat(guard.reserveService(athlete, "insight").refused()).isTrue();
        assertThat(refusals("service_share")).isEqualTo(1);

        when(calls.countWithPrefixAcrossAllUsers(any(Instant.class), eq(AiBudgetGuard.SERVICE_PREFIX + "%")))
                .thenReturn(29L);
        assertThat(guard.reserveService(athlete, "insight").refused()).isFalse();
    }

    @Test
    @DisplayName("i due punti in un'etichetta nominano una corsia, o la riga non si scrive")
    void aColonNamesALane() {
        assertThatThrownBy(() -> guard.recordCall(athlete, "gym:feedback"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> guard.reserve(athlete, "gym:feedback"))
                .as("prima del try, che lo racconterebbe come un registro giù")
                .isInstanceOf(IllegalArgumentException.class);

        guard.recordCall(athlete, "chat");
        guard.recordCall(athlete, AiBudgetGuard.SERVICE_PREFIX + "insight");
    }

    @Test
    @DisplayName("ogni corsia piena arriva al contatore dei rifiuti")
    void everyFullLaneIsCounted() {
        // Ogni secchio vuotato un minuto fa (04/11): più chiamate di quante ne tenga di fila.
        TestLedger.on(calls).called(athlete, AiBudgetGuard.PHOTO_PREFIX + "chat", 5)
                .called(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run", 16)
                .called(athlete, AiBudgetGuard.NOTES_PREFIX + "self-report", 30);

        assertThat(guard.reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "chat").refused()).isTrue();
        assertThat(guard.reserveAdvice(athlete, AiBudgetGuard.ADVICE_PREFIX + "box-run").refused()).isTrue();
        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();

        assertThat(refusals("photos_day_reached")).as("le foto del giorno: dal 24/11 non un secchio").isEqualTo(1);
        assertThat(refusals("advice_cap")).isEqualTo(1);
        assertThat(refusals("note_cap")).as("la corsia delle note mordeva con il contatore fermo").isEqualTo(1);
    }
}
