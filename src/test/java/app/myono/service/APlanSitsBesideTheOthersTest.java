package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineMix;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * «Mettile lo stesso» (30/11, Luca, sulla proposta che diceva «Non posso mettere nessuna delle 24 sedute: in quei giorni hai
 * già altri allenamenti»: «più che un vietare metterei un alert [...] magari l'utente voleva creare due piani»). Le sedute
 * di un altro piano non chiudono il giorno: stanno accanto ({@link MixedWeeks.Extras#beside}), non contano fra quelle del
 * piano nuovo, e pesano sulle sue regole di carico. Due sedute dure nello stesso giorno la ricerca le evita sempre; dove non
 * può, la seduta del piano nuovo c'è se l'atleta l'ha approvato ({@link MixedWeeks.Extras#hardBesideOk}, «le chiede
 * all'atleta», Luca, 30/11), e se no salta, con il suo giorno. Senza la scelta, come fino ad allora, il giorno occupato resta
 * fuori.
 */
class APlanSitsBesideTheOthersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static PlanWriter.Spec spec(SportType sport, int times, Set<DayOfWeek> off, Set<LocalDate> taken) {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, sport, null, MONDAY, MONDAY, MONDAY.plusWeeks(4).minusDays(1),
                null, times, off, taken, new BigDecimal("25"), 330, false);
    }

    /** Una palestra pesante di un altro piano, ogni settimana, nel giorno detto. */
    private static List<PlanWriter.Session> otherGyms(DayOfWeek... days) {
        List<PlanWriter.Session> out = new ArrayList<>();
        for (int w = 0; w < 4; w++) {
            for (DayOfWeek day : days) {
                out.add(new PlanWriter.Session(MONDAY.plusWeeks(w).with(day), SportType.STRENGTH, null,
                        MixedWeeks.workoutOf(SportType.STRENGTH, null), null, null, List.of(), SessionLoads.Load.UNKNOWN,
                        null));
            }
        }
        return out;
    }

    private static List<PlanWriter.Session> placed(List<MixedWeeks.Week> weeks) {
        return weeks.stream().flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::session).toList();
    }

    @Test
    @DisplayName("una corsa accanto alla palestra di un altro piano: i giorni si usano, mai una corsa dura nel giorno della palestra")
    void aRunPlanBesideAGymPlan() {
        Set<DayOfWeek> off = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        List<PlanWriter.Session> gyms = otherGyms(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        Set<LocalDate> gymDays = new java.util.HashSet<>();
        gyms.forEach(one -> gymDays.add(one.day()));
        DisciplineMix running = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.RUNNING, 3)));

        assertThat(placed(MixedWeeks.write(spec(SportType.RUNNING, 3, off, gymDays), running)))
                .as("senza la scelta, come prima: i tre giorni sono dell'altro piano, e non entra niente").isEmpty();

        List<PlanWriter.Session> beside = placed(MixedWeeks.write(spec(SportType.RUNNING, 3, off, Set.of()), running,
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, gyms)));
        assertThat(beside).as("con la scelta le corse entrano nei giorni della palestra").isNotEmpty()
                .allSatisfy(one -> assertThat(gymDays).contains(one.day()))
                .as("mai una seduta dura nel giorno di una palestra pesante").noneMatch(one -> one.workout().hard());
    }

    @Test
    @DisplayName("con tutti i giorni liberi, il giorno della palestra d'altri non prende una seduta dura, e il giorno dopo non le ripetute")
    void theOtherGymWeighsOnTheRules() {
        List<PlanWriter.Session> gyms = otherGyms(DayOfWeek.MONDAY);
        DisciplineMix running = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.RUNNING, 4)));
        List<PlanWriter.Session> runs = placed(MixedWeeks.write(spec(SportType.RUNNING, 4, Set.of(), Set.of()), running,
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, gyms)));

        assertThat(runs).as("quattro corse a settimana per quattro settimane: nessuna salta").hasSize(16);
        assertThat(runs).filteredOn(one -> one.day().getDayOfWeek() == DayOfWeek.MONDAY)
                .as("il lunedì della palestra pesante niente di duro").noneMatch(one -> one.workout().hard());
        assertThat(runs).filteredOn(one -> one.day().getDayOfWeek() == DayOfWeek.TUESDAY)
                .as("il martedì dopo le gambe pesanti niente che voglia le gambe fresche")
                .noneMatch(one -> MixedWeeks.WANTS_FRESH_LEGS.contains(one.workout()));
    }

    @Test
    @DisplayName("due dure insieme dove non c'è un altro modo: con il sì ci sono e si dicono, senza saltano e si dice il giorno")
    void twoHardTogetherOnlyWhenApproved() {
        Set<DayOfWeek> off = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        List<PlanWriter.Session> gyms = otherGyms(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        Set<LocalDate> gymDays = new java.util.HashSet<>();
        gyms.forEach(one -> gymDays.add(one.day()));
        DisciplineMix gym = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.STRENGTH, 3)));

        List<MixedWeeks.Week> without = MixedWeeks.write(spec(SportType.STRENGTH, 3, off, Set.of()), gym,
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, gyms, false));
        List<LocalDate> skipped = without.stream().flatMap(week -> week.hardSkipped().stream()).toList();
        assertThat(skipped).as("senza il sì le dure saltano, e i loro giorni si dicono").isNotEmpty()
                .allSatisfy(day -> assertThat(gymDays).contains(day));
        assertThat(without.stream().flatMap(week -> week.sessions().stream()))
                .as("e nessuna è accanto a una dura").noneMatch(MixedWeeks.Placed::hardBeside);

        List<MixedWeeks.Week> with = MixedWeeks.write(spec(SportType.STRENGTH, 3, off, Set.of()), gym,
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, gyms, true));
        List<MixedWeeks.Placed> together = with.stream().flatMap(week -> week.sessions().stream())
                .filter(MixedWeeks.Placed::hardBeside).toList();
        assertThat(together).as("con il sì le stesse ci sono, segnate").isNotEmpty()
                .allSatisfy(one -> assertThat(one.session().workout().hard()).isTrue());
        assertThat(together.stream().map(one -> one.session().day()).toList())
                .as("quante ne saltavano senza il sì, in giorni di una dura d'altri: un test saltato torna la settimana dopo, e sposta il giro")
                .hasSameSizeAs(skipped).allSatisfy(day -> assertThat(gymDays).contains(day));
        assertThat(with.stream().flatMap(week -> week.hardSkipped().stream())).as("e niente salta").isEmpty();
    }

    /**
     * Una seduta scritta da un piano sa se è dura (V265): una palestra del generatore senza scheda ha il tipo STRENGTH,
     * pesante o leggera, e si leggeva sempre pesante - accanto a lei nessuna dura, e la pagina avrebbe detto «due dure
     * insieme» dove non ce n'erano.
     */
    @Test
    @DisplayName("una palestra senza scheda contata leggera dal suo piano si legge leggera; senza il segno, come prima, pesante")
    void aLightGymIsReadLight() {
        app.myono.model.PlannedSession light = new app.myono.model.PlannedSession(java.util.UUID.randomUUID());
        light.describe(SportType.STRENGTH, MONDAY, null, null, null, "Forza");
        light.classify(app.myono.model.SessionKind.STRENGTH);
        assertThat(PlanCalendar.workoutOf(light).hard()).as("senza il segno, come fino a qui").isTrue();
        light.markHard(false);
        assertThat(PlanCalendar.workoutOf(light).hard()).as("contata leggera dal piano che l'ha scritta").isFalse();
        light.markHard(true);
        assertThat(PlanCalendar.workoutOf(light).hard()).isTrue();
    }

    /**
     * Revisione del 30/11: una seduta spostata a mano da una settimana che la riscrittura non scrive più (passata) contava là,
     * e le saltate risultavano meno di quelle vere. Non conta in nessuna: là non c'è niente da togliere, qui è in più.
     */
    @Test
    @DisplayName("spostata a mano da una settimana passata: non conta in nessuna, e la settimana dove sta scrive tutte le sue")
    void aSessionMovedFromAPastWeekCountsNowhere() {
        LocalDate writeFrom = MONDAY.plusWeeks(1);
        PlanWriter.Spec base = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, writeFrom,
                MONDAY.plusWeeks(4).minusDays(1), null, 3, Set.of(), Set.of(), new BigDecimal("25"), 330, false);
        DisciplineMix running = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.RUNNING, 3)));
        PlanWriter.Session moved = new PlanWriter.Session(writeFrom.plusDays(1), SportType.RUNNING,
                app.myono.model.SessionKind.LONG_RUN, PlanWriter.Workout.RUN_LONG, null, null, List.of(), null, null);
        List<MixedWeeks.Week> weeks = MixedWeeks.write(base, running, new MixedWeeks.Extras(List.of(), false, List.of(),
                null, false, List.of(), false, List.of(new MixedWeeks.Kept(moved, MONDAY.plusDays(6)))));
        assertThat(weeks.stream().mapToInt(MixedWeeks.Week::kept).sum()).as("non conta in nessuna settimana").isZero();
        assertThat(weeks.get(1).sessions()).as("la sua settimana scrive le sue tre, accanto").hasSize(3)
                .noneMatch(one -> one.session().day().equals(moved.day()));
    }

    @Test
    @DisplayName("una palestra accanto a una palestra pesante d'altri: la dura del piano nuovo non entra, e lo si conta")
    void twoHardOnOneDayNever() {
        Set<DayOfWeek> off = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        List<PlanWriter.Session> gyms = otherGyms(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        DisciplineMix gym = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.STRENGTH, 3)));
        List<PlanWriter.Session> mine = placed(MixedWeeks.write(spec(SportType.STRENGTH, 3, off, Set.of()), gym,
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, gyms)));
        assertThat(mine).as("niente di duro accanto alle palestre pesanti").noneMatch(one -> one.workout().hard());
    }
}
