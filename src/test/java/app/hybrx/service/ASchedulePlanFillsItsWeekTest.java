package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.SportType;
import app.hybrx.service.SchedulePlanService.Entry;

/**
 * <b>Un piano di schede prende i giorni della sua settimana tipo, e salta quelli occupati</b> (DA-FARE §37 L2, decisioni
 * 5, 7 e 9 dell'08/10): la settimana ripetuta dalla prima all'ultima, due schede in un giorno, il giorno occupato
 * saltato e contato, il tetto delle sedute aperte, la gara senza seduta, la settimana prima di scarico e i due giorni
 * facili. Le regole sono in {@link ScheduleWeeks}, {@link LoadGrowth} e {@link SchedulePlanService}, senza database.
 */
class ASchedulePlanFillsItsWeekTest {

    /** Un lunedi'. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 12);

    private static final TrainingPlanView LEGS = schedule("Gambe", SportType.STRENGTH);
    private static final TrainingPlanView INTERVALS = schedule("Ripetute 6×1000", SportType.RUNNING);
    private static final TrainingPlanView LONG = schedule("Lungo lento", SportType.RUNNING);

    private static TrainingPlanView schedule(String name, SportType sport) {
        return new TrainingPlanView(UUID.randomUUID(), name, null, List.of(), 0, sport, List.of());
    }

    private static final List<ScheduleWeeks.Day> WEEK = List.of(
            new ScheduleWeeks.Day(DayOfWeek.MONDAY, 1, LEGS),
            new ScheduleWeeks.Day(DayOfWeek.TUESDAY, 1, INTERVALS),
            new ScheduleWeeks.Day(DayOfWeek.TUESDAY, 2, LEGS),
            new ScheduleWeeks.Day(DayOfWeek.SATURDAY, 1, LONG));

    @Test
    @DisplayName("quattro settimane: la settimana tipo ripetuta, due schede il martedi', le settimane contate")
    void theWeekRepeats() {
        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(WEEK, MONDAY, MONDAY, MONDAY.plusWeeks(4).minusDays(1), null,
                Set.of(), Set.of(), 200, 0);

        assertThat(weeks.slots()).hasSize(16);
        assertThat(weeks.slots()).filteredOn(slot -> slot.on().equals(MONDAY.plusDays(1)))
                .extracting(slot -> slot.schedule().name()).containsExactly("Ripetute 6×1000", "Gambe");
        assertThat(weeks.slots().get(weeks.slots().size() - 1).week()).isEqualTo(4);
        assertThat(weeks.slots()).allMatch(slot -> slot.raceDay() == LoadGrowth.RaceDay.NORMAL);
        assertThat(weeks.busy()).isZero();
        assertThat(weeks.capped()).isZero();
    }

    @Test
    @DisplayName("un giorno occupato si salta e si conta, anche con due schede; un posto gia' scritto non si riscrive")
    void aTakenDayIsSkipped() {
        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(WEEK, MONDAY, MONDAY, MONDAY.plusDays(6), null,
                Set.of(MONDAY.plusDays(1)), Set.of(new ScheduleWeeks.Kept(MONDAY, LEGS.id())), 200, 0);

        assertThat(weeks.slots()).extracting(ScheduleWeeks.Slot::on).containsExactly(MONDAY.plusDays(5));
        assertThat(weeks.busy()).as("le due schede del martedi'").isEqualTo(2);
    }

    @Test
    @DisplayName("oltre il tetto delle sedute aperte le schede restano fuori, contate a parte")
    void theCapHolds() {
        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(WEEK, MONDAY, MONDAY, MONDAY.plusWeeks(4).minusDays(1), null,
                Set.of(), Set.of(), 5, 0);

        assertThat(weeks.slots()).hasSize(5);
        assertThat(weeks.capped()).isEqualTo(11);
    }

    @Test
    @DisplayName("le settimane in pausa non contano per il carico: dopo due settimane ferme si riprende dalla stessa")
    void thePausedWeeksDoNotCount() {
        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(WEEK, MONDAY, MONDAY.plusWeeks(4), MONDAY.plusWeeks(5).minusDays(1),
                null, Set.of(), Set.of(), 200, 2);
        assertThat(weeks.slots()).extracting(ScheduleWeeks.Slot::week).containsOnly(3);
    }

    @Test
    @DisplayName("verso una gara: il giorno della gara vuoto, la settimana prima di scarico, i due giorni prima facili")
    void theRaceWeekTapers() {
        LocalDate race = MONDAY.plusWeeks(1).plusDays(6);
        List<ScheduleWeeks.Day> everyDay = java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> new ScheduleWeeks.Day(day, 1, LONG)).toList();
        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(everyDay, MONDAY, MONDAY, race, race, Set.of(), Set.of(), 200, 0);

        assertThat(weeks.slots()).extracting(ScheduleWeeks.Slot::on).doesNotContain(race).hasSize(13);
        assertThat(weeks.slots()).filteredOn(slot -> slot.raceDay() == LoadGrowth.RaceDay.EASY)
                .extracting(ScheduleWeeks.Slot::on).containsExactly(race.minusDays(2), race.minusDays(1));
        assertThat(weeks.slots()).filteredOn(slot -> slot.raceDay() == LoadGrowth.RaceDay.TAPER)
                .extracting(ScheduleWeeks.Slot::on).first().isEqualTo(race.minusDays(6));
        assertThat(LoadGrowth.raceFactor(LoadGrowth.RaceDay.TAPER)).isEqualTo(PlanWriter.DELOAD);
        assertThat(LoadGrowth.raceFactor(LoadGrowth.RaceDay.EASY)).isEqualTo(0.5);
        assertThat(LoadGrowth.grow(SportType.RUNNING, 16000, null, LoadGrowth.raceFactor(LoadGrowth.RaceDay.EASY))
                .metres()).isEqualTo(8000);
    }

    @Test
    @DisplayName("il piano comincia lunedi' (oggi, se e' lunedi'); con una gara finisce li', con le settimane scelte o meno")
    void thePlanStartsOnAMonday() {
        LocalDate wednesday = MONDAY.plusDays(2);
        assertThat(SchedulePlanService.startOf(MONDAY, 8, null)).isEqualTo(MONDAY);
        assertThat(SchedulePlanService.startOf(wednesday, 8, null)).isEqualTo(MONDAY.plusWeeks(1));

        // Come nel mock 3: otto settimane che finiscono con la gara, sabato 12 dicembre, dal lunedi' 19 ottobre.
        LocalDate milan = LocalDate.of(2026, 12, 12);
        assertThat(SchedulePlanService.startOf(LocalDate.of(2026, 10, 1), 8, milan))
                .isEqualTo(LocalDate.of(2026, 10, 19));
        assertThat(SchedulePlanService.startOf(wednesday, 12, MONDAY.plusWeeks(3).plusDays(5)))
                .as("una gara piu' vicina delle settimane scelte: si parte lunedi' prossimo").isEqualTo(MONDAY.plusWeeks(1));
        assertThat(SchedulePlanService.startOf(wednesday, 8, wednesday.plusDays(3)))
                .as("una gara questa settimana: si parte oggi").isEqualTo(wednesday);
    }

    @Test
    @DisplayName("la settimana tipo: al piu' due schede per giorno, mai la stessa due volte, al piu' quattordici")
    void theWeekHasItsLimits() {
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        UUID three = UUID.randomUUID();
        assertThat(SchedulePlanService.refusalOf(List.of(new Entry(DayOfWeek.MONDAY, one),
                new Entry(DayOfWeek.MONDAY, two)))).isNull();
        assertThat(SchedulePlanService.refusalOf(List.of(new Entry(DayOfWeek.MONDAY, one),
                new Entry(DayOfWeek.MONDAY, two), new Entry(DayOfWeek.MONDAY, three))))
                .isEqualTo("schedulePlan.error.dayFull");
        assertThat(SchedulePlanService.refusalOf(List.of(new Entry(DayOfWeek.MONDAY, one),
                new Entry(DayOfWeek.MONDAY, one)))).isEqualTo("schedulePlan.error.twice");
        assertThat(SchedulePlanService.refusalOf(java.util.Collections.nCopies(15,
                new Entry(DayOfWeek.MONDAY, one)))).isEqualTo("schedulePlan.error.tooMany");
        assertThat(Entry.parse("FRIDAY:" + one)).isEqualTo(new Entry(DayOfWeek.FRIDAY, one));
        assertThat(Entry.parse("VENERDI:" + one)).isNull();
        assertThat(Entry.parse("FRIDAY:non-un-id")).isNull();
    }
}
