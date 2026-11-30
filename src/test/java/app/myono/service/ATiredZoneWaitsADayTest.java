package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SessionKind;
import app.myono.model.SorenessArea;
import app.myono.model.SportType;

/**
 * M3 (DA-FARE §49, 01/11): la stanchezza delle zone vale anche il giorno dopo. Davide: <i>«testa stanca per tutto il giorno
 * dopo salvo diverse comunicazioni da utente o da check-up»</i>. Fino al 01/11 i DOMS del check-up contavano solo per oggi,
 * nel controllo del mattino, e «Riorganizza» o gli orari lasciavano il giorno dopo una corsa sulle gambe di oggi.
 */
class ATiredZoneWaitsADayTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static WeekRearranger.Session run(LocalDate day) {
        return new WeekRearranger.Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, day,
                new BigDecimal("8"), true);
    }

    private static WeekRearranger.Ask ask(Map<LocalDate, Set<SessionLoads.Region>> tired) {
        return new WeekRearranger.Ask(MONDAY, MONDAY.plusDays(6), Set.of(), Map.of(), Map.of(), Map.of()).withTired(tired);
    }

    @Test
    @DisplayName("gambe stanche lunedì: la corsa di martedì va in un giorno libero; senza DOMS resta dov'è")
    void theRunWaitsForTheLegs() {
        WeekRearranger.Session tuesday = run(MONDAY.plusDays(1));
        List<WeekRearranger.Session> week = List.of(tuesday, run(MONDAY.plusDays(4)));
        Map<LocalDate, Set<SessionLoads.Region>> legs = WeekRearrangementService.tiredDays(Optional.of(
                new PainAdaptation.Sore(EnumSet.of(SorenessArea.LEGS), 4, MONDAY)), MONDAY);

        WeekRearranger.Plan tired = WeekRearranger.rearrange(week, List.of(), WeekRearranger.Habits.none(), ask(legs));
        assertThat(tired.changes()).singleElement().satisfies(change -> {
            assertThat(change.op()).isEqualTo(WeekRearranger.Op.MOVE);
            assertThat(change.session().id()).isEqualTo(tuesday.id());
            assertThat(change.to()).as("non lunedì né martedì, e non accanto a venerdì").isAfter(MONDAY.plusDays(1));
        });

        assertThat(WeekRearranger.rearrange(week, List.of(), WeekRearranger.Habits.none(), ask(Map.of())).changes())
                .as("senza DOMS non si muove niente").isEmpty();
    }

    @Test
    @DisplayName("i DOMS valgono finché, scendendo di un punto al giorno, sono da 3 in su, nel loro distretto; senza DOMS niente")
    void theTiredDays() {
        assertThat(WeekRearrangementService.tiredDays(Optional.of(new PainAdaptation.Sore(
                EnumSet.of(SorenessArea.SHOULDERS, SorenessArea.CALVES), 4, MONDAY)), MONDAY))
                .as("4 lunedì, 3 martedì, 2 mercoledì: si torna normali (30/11)").containsOnlyKeys(MONDAY, MONDAY.plusDays(1))
                .containsEntry(MONDAY.plusDays(1), EnumSet.of(SessionLoads.Region.UPPER, SessionLoads.Region.LOWER));
        assertThat(WeekRearrangementService.tiredDays(Optional.empty(), MONDAY)).isEmpty();
        assertThat(WeekRearrangementService.tiredDays(Optional.of(new PainAdaptation.Sore(EnumSet.of(SorenessArea.LEGS), 5,
                MONDAY)), MONDAY)).as("un 5 conta tre giorni").containsOnlyKeys(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(2));
    }

    @Test
    @DisplayName("il busto stanco sposta il nuoto, non la corsa")
    void theUpperMovesTheSwim() {
        WeekRearranger.Session swim = new WeekRearranger.Session(UUID.randomUUID(), SportType.SWIMMING,
                SessionKind.EASY_RUN, MONDAY.plusDays(1), null, true);
        Map<LocalDate, Set<SessionLoads.Region>> upper = Map.of(MONDAY, Set.of(SessionLoads.Region.UPPER),
                MONDAY.plusDays(1), Set.of(SessionLoads.Region.UPPER));
        assertThat(WeekRearranger.rearrange(List.of(swim), List.of(), WeekRearranger.Habits.none(), ask(upper)).changes())
                .singleElement().satisfies(change -> assertThat(change.session().id()).isEqualTo(swim.id()));
        assertThat(WeekRearranger.rearrange(List.of(run(MONDAY.plusDays(1))), List.of(), WeekRearranger.Habits.none(),
                ask(upper)).changes()).as("la corsa non carica il busto").isEmpty();
    }
}
