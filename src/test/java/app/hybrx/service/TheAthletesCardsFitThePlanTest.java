package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DisciplineMix;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Le schede di palestra dell'atleta dentro un piano scritto da Hybrx (02/11, Luca: *«se l'utente crea un piano di
 * allenamento per la palestra e ha già le sue schede di palestra, deve chiedergli [...] se vuole usare le schede che ha già
 * presenti salvate»*; `docs/lavoro/DA-FARE.md` §65 passo 3): prendono il posto delle palestre del generatore, la pesante il
 * giorno pesante, ruotano quando sono più delle palestre, e lo scarico si dice.
 */
class TheAthletesCardsFitThePlanTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static final SessionLoads.Load HEAVY_LEGS = new SessionLoads.Load(
            Map.of(SessionLoads.Region.LOWER, SessionLoads.Intensity.HEAVY), Map.of(), List.of(), true);
    private static final SessionLoads.Load LIGHT_PUSH = new SessionLoads.Load(
            Map.of(SessionLoads.Region.UPPER, SessionLoads.Intensity.LIGHT), Map.of(), List.of(), true);

    private static PlanWriter.Spec spec() {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, Set.of(), Set.of(), new BigDecimal("25"), 330, false);
    }

    private static MixedWeeks.Card card(SessionLoads.Load load, boolean heavy, int areas, int sets) {
        return new MixedWeeks.Card(UUID.randomUUID(), load, heavy, areas, sets);
    }

    private static PlanWriter.Session generated(PlanWriter.Workout workout) {
        return new PlanWriter.Session(MONDAY, SportType.STRENGTH, SessionKind.STRENGTH, workout, null, 55, List.of(55, 3));
    }

    @Test
    @DisplayName("tre palestre e due schede dell'atleta: le sue al posto di due, la pesante al posto della pesante, mai divise")
    void theAthletesCardsTakeTheGymDays() {
        MixedWeeks.Card legs = card(HEAVY_LEGS, true, 1, 18);
        MixedWeeks.Card push = card(LIGHT_PUSH, false, 0, 15);
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), DisciplineMix.read("RUNNING:2,STRENGTH:3"),
                new MixedWeeks.Extras(List.of(), false, List.of(push, legs)));

        int full = 0;
        for (MixedWeeks.Week week : weeks) {
            List<PlanWriter.Session> all = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
            List<PlanWriter.Session> gym = all.stream().filter(one -> one.sport() == SportType.STRENGTH).toList();
            if (gym.size() < 3) {
                continue;
            }
            full++;
            assertThat(gym).filteredOn(one -> one.scheduleId() != null).as("settimana " + week.number())
                    .extracting(PlanWriter.Session::scheduleId).containsExactlyInAnyOrder(legs.id(), push.id());
            assertThat(gym).filteredOn(one -> legs.id().equals(one.scheduleId()))
                    .extracting(PlanWriter.Session::workout).containsExactly(PlanWriter.Workout.GYM_HEAVY);
            assertThat(gym).extracting(PlanWriter.Session::workout).as("una scheda non si divide")
                    .doesNotContain(PlanWriter.Workout.GYM_HEAVY_LOWER, PlanWriter.Workout.GYM_HEAVY_UPPER);
            for (PlanWriter.Session before : all) {
                for (PlanWriter.Session after : all) {
                    if (after.day().equals(before.day().plusDays(1))) {
                        assertThat(MixedWeeks.legsHeavy(before) && MixedWeeks.WANTS_FRESH_LEGS.contains(after.workout()))
                                .as("settimana " + week.number() + ": la scheda di gambe e poi " + after.workout())
                                .isFalse();
                    }
                }
            }
        }
        assertThat(full).as("le settimane di carico hanno tutte e tre le palestre").isPositive();
    }

    @Test
    @DisplayName("due schede pesanti: il giorno pesante a quella con più distretti doppi, poi a quella con più serie")
    void theHeavierCardTakesTheHeavyDay() {
        List<PlanWriter.Session> week = List.of(generated(PlanWriter.Workout.GYM_VOLUME),
                generated(PlanWriter.Workout.GYM_HEAVY));
        MixedWeeks.Card one = card(HEAVY_LEGS, true, 1, 30);
        MixedWeeks.Card two = card(HEAVY_LEGS, true, 2, 10);
        assertThat(MixedWeeks.withCards(week, List.of(one, two), 2, 0).get(1).scheduleId())
                .as("più distretti doppi").isEqualTo(two.id());
        MixedWeeks.Card more = card(HEAVY_LEGS, true, 1, 31);
        assertThat(MixedWeeks.withCards(week, List.of(one, more), 2, 0).get(1).scheduleId())
                .as("a parità, più serie").isEqualTo(more.id());
        MixedWeeks.Card light = card(LIGHT_PUSH, false, 0, 40);
        assertThat(MixedWeeks.withCards(week, List.of(light, one), 2, 0).get(1).scheduleId())
                .as("la pesante prima di una con più serie").isEqualTo(one.id());
        assertThat(MixedWeeks.withCards(week, List.of(light), 2, 0)).as("una scheda sola: l'altra palestra resta di Hybrx")
                .filteredOn(session -> session.scheduleId() == null).hasSize(1);
    }

    @Test
    @DisplayName("quattro schede per tre palestre: la settimana A le prime tre, la B la quarta e le prime due, e si alterna")
    void moreCardsThanGymDaysAlternate() {
        List<MixedWeeks.Card> four = List.of(card(LIGHT_PUSH, false, 0, 1), card(LIGHT_PUSH, false, 0, 2),
                card(LIGHT_PUSH, false, 0, 3), card(LIGHT_PUSH, false, 0, 4));
        assertThat(MixedWeeks.rotation(four, 3, 0)).containsExactly(four.get(0), four.get(1), four.get(2));
        assertThat(MixedWeeks.rotation(four, 3, 1)).containsExactly(four.get(3), four.get(0), four.get(1));
        assertThat(MixedWeeks.rotation(four, 3, 2)).isEqualTo(MixedWeeks.rotation(four, 3, 0));
        assertThat(MixedWeeks.rotation(four.subList(0, 2), 3, 1)).as("poche: tutte, ogni settimana")
                .containsExactly(four.get(0), four.get(1));
    }

    @Test
    @DisplayName("la settimana di scarico è detta, come lo scarico del piano: con le schede dell'atleta i carichi al 70%")
    void theDeloadWeekIsMarked() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), DisciplineMix.read("RUNNING:2,STRENGTH:2"),
                new MixedWeeks.Extras(List.of(), false, List.of(card(HEAVY_LEGS, true, 1, 18))));
        assertThat(weeks).extracting(MixedWeeks.Week::deload).as("otto settimane per migliorare: lo scarico c'è")
                .contains(true, false);
        List<PlanWriter.Week> plain = PlanWriter.writeFor(new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING,
                null, MONDAY, MONDAY, MONDAY.plusWeeks(8).minusDays(1), null, 2, Set.of(), Set.of(), new BigDecimal("25"),
                330, false), 2);
        for (int w = 0; w < weeks.size(); w++) {
            assertThat(weeks.get(w).deload()).as("settimana " + (w + 1)).isEqualTo(
                    plain.get(w).load() == PlanWriter.Load.DELOAD || plain.get(w).load() == PlanWriter.Load.DELOAD_TEST);
        }
        assertThat(LoadProgression.LIGHTER_WEEK).as("il tracker le fa al 70%").isEqualByComparingTo("0.70");
    }

    @Test
    @DisplayName("con le schede dell'atleta il test di forza resta: le schede prendono le altre palestre")
    void theStrengthTestStaysBesideTheCards() {
        MixedWeeks.Card legs = card(HEAVY_LEGS, true, 1, 18);
        MixedWeeks.Card push = card(LIGHT_PUSH, false, 0, 15);
        MixedWeeks.Week first = MixedWeeks.write(spec(), DisciplineMix.read("RUNNING:2,STRENGTH:3"),
                new MixedWeeks.Extras(List.of(), false, List.of(push, legs))).get(0);
        assertThat(first.sessions()).extracting(placed -> placed.session().workout())
                .contains(PlanWriter.Workout.GYM_TEST);
        assertThat(MixedWeeks.withCards(List.of(generated(PlanWriter.Workout.GYM_TEST)), List.of(legs), 1, 0))
                .extracting(PlanWriter.Session::workout).as("una scheda non prende il posto del test")
                .containsExactly(PlanWriter.Workout.GYM_TEST);
    }
}

