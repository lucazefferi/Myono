package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.WeekRearranger.Ask;
import app.myono.service.WeekRearranger.Habits;
import app.myono.service.WeekRearranger.Plan;
import app.myono.service.WeekRearranger.Session;

/**
 * Una ricerca della settimana intera alla volta, in tutto il processo, e chi non ha il turno cerca corto (14/11).
 *
 * <p>La misura che l'ha decisa è la prima prova: una settimana patologica - venti sedute da fare, quattro discipline,
 * due giorni tolti, «mai due uguali di fila» - arriva al tetto di {@link WeekRearranger#MOST_NODES} nodi in circa mezzo
 * secondo di CPU su questo banco (500-630 ms il 14/11, e 60 ms la ricerca corta; 8 sedute 7-40 ms, 14 sedute 65 ms, 16 sedute
 * 230-370 ms), e una richiesta di «Ripianifica la settimana» ne fa fino a tre. Ben oltre i 100 ms in cui un turno non
 * serve, quindi il turno.
 * La prova non fissa i millisecondi, che dipendono dalla macchina: fissa che la ricerca corta costi molto meno di quella
 * intera, e che trovi comunque una settimana.
 */
class TheWeekSearchTakesItsTurnTest {

    private static final LocalDate MON = LocalDate.of(2026, 9, 21);

    private boolean held;

    @AfterEach
    void giveBack() {
        if (held) {
            WeekRearranger.giveBackTheTurn();
            held = false;
        }
        assertThat(WeekRearranger.freeTurns()).as("la prova lascia il turno come l'ha trovato")
                .isEqualTo(WeekRearranger.SEARCHES_AT_ONCE);
    }

    /** Venti sedute da fare su una settimana con due giorni tolti: la settimana che porta la ricerca al tetto. */
    private static List<Session> aPathologicalWeek() {
        SportType[] sports = {SportType.RUNNING, SportType.STRENGTH, SportType.CYCLING, SportType.SWIMMING};
        List<Session> week = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            SportType sport = sports[i % 4];
            SessionKind kind = sport == SportType.RUNNING
                    ? (i % 8 == 0 ? SessionKind.QUALITY : SessionKind.EASY_RUN)
                    : (sport == SportType.STRENGTH ? SessionKind.STRENGTH : null);
            week.add(new Session(UUID.randomUUID(), sport, kind, MON.plusDays(i % 7),
                    sport == SportType.STRENGTH ? null : new BigDecimal("8"), true));
        }
        return week;
    }

    private static Ask twoDaysOff() {
        return new Ask(MON, MON.plusDays(6), Set.of(MON.plusDays(2), MON.plusDays(4)), null, null);
    }

    private static Plan search() {
        return WeekRearranger.rearrange(aPathologicalWeek(), List.of(), Habits.none().alikeApart(true), twoDaysOff());
    }

    @Test
    @DisplayName("la settimana patologica: la ricerca intera costa, quella corta no, e trovano tutte e due una settimana")
    void theWorstWeekIsMeasured() throws Exception {
        // Il tempo di CPU del thread, non dell'orologio: l'attesa del turno non ne consuma.
        java.lang.management.ThreadMXBean cpu = java.lang.management.ManagementFactory.getThreadMXBean();
        search();
        long whole = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long started = cpu.getCurrentThreadCpuTime();
            assertThat(search().found()).isTrue();
            whole = Math.min(whole, cpu.getCurrentThreadCpuTime() - started);
        }

        assertThat(WeekRearranger.holdTheTurn()).isTrue();
        held = true;
        long[] shortOne = {Long.MAX_VALUE};
        Plan[] plan = {null};
        CompletableFuture.runAsync(() -> {
            long started = cpu.getCurrentThreadCpuTime();
            plan[0] = search();
            shortOne[0] = cpu.getCurrentThreadCpuTime() - started;
        }).get(30, TimeUnit.SECONDS);

        System.out.printf("Settimana patologica: ricerca intera %d ms di CPU, corta %d ms%n",
                TimeUnit.NANOSECONDS.toMillis(whole), TimeUnit.NANOSECONDS.toMillis(shortOne[0]));
        assertThat(plan[0].found()).as("anche la ricerca corta trova una settimana").isTrue();
        assertThat(shortOne[0]).as("la ricerca corta costa una frazione di quella intera")
                .isLessThan(whole / 5);
    }

    @Test
    @DisplayName("con il turno preso, un'altra ricerca aspetta il suo tempo e poi cerca corta")
    void theSecondWaitsAndIsShortened() throws Exception {
        assertThat(WeekRearranger.holdTheTurn()).isTrue();
        held = true;
        long before = WeekRearranger.shortenedSearches();

        long started = System.nanoTime();
        Plan plan = CompletableFuture.supplyAsync(TheWeekSearchTakesItsTurnTest::search).get(30, TimeUnit.SECONDS);
        long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertThat(waited).as("ha aspettato il turno prima di accontentarsi")
                .isGreaterThanOrEqualTo(WeekRearranger.SEARCH_WAIT_MS - 50L);
        assertThat(WeekRearranger.shortenedSearches()).as("ed è stata fatta corta").isEqualTo(before + 1);
        assertThat(plan.found()).isTrue();
    }

    @Test
    @DisplayName("un turno che si libera mentre aspetta: la ricerca è intera")
    void aTurnThatComesBackInTimeIsTaken() throws Exception {
        assertThat(WeekRearranger.holdTheTurn()).isTrue();
        held = true;
        long before = WeekRearranger.shortenedSearches();

        CompletableFuture<Plan> other = CompletableFuture.supplyAsync(TheWeekSearchTakesItsTurnTest::search);
        Thread.sleep(100);
        WeekRearranger.giveBackTheTurn();
        held = false;

        assertThat(other.get(30, TimeUnit.SECONDS).found()).isTrue();
        assertThat(WeekRearranger.shortenedSearches()).isEqualTo(before);
    }

    @Test
    @DisplayName("una ricerca che solleva restituisce il turno")
    void aFailingSearchGivesTheTurnBack() {
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> WeekRearranger.rearrange(null, List.of(), Habits.none(), twoDaysOff()))
                    .isInstanceOf(NullPointerException.class);
        }
        assertThat(WeekRearranger.freeTurns()).isEqualTo(WeekRearranger.SEARCHES_AT_ONCE);
        long before = WeekRearranger.shortenedSearches();
        assertThat(search().found()).isTrue();
        assertThat(WeekRearranger.shortenedSearches()).as("e la ricerca dopo ha il suo turno").isEqualTo(before);
    }
}
