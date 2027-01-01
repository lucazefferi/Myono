package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineMix;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * Un piano di più discipline si incastra con le regole (31/10, Luca: *«il piano deve incastrare tutti con logica, mai
 * ripetute dopo squat pesanti, mai nuoto intenso dopo upper body pesante ecc»*): ogni disciplina con le sue volte, una
 * seduta al giorno, mai nei giorni «no», e le regole di carico fra un giorno e il dopo, su ogni settimana.
 */
class AMixedPlanFitsTogetherTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static PlanWriter.Spec spec(Set<DayOfWeek> off) {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, off, Set.of(), new BigDecimal("25"), 330, false);
    }

    private static final DisciplineMix MIX = DisciplineMix.read("RUNNING:2,STRENGTH:2,SWIMMING:1");

    @Test
    @DisplayName("corsa 2, palestra 2, nuoto 1 senza il fine settimana: le volte di ognuna, una al giorno, mai sabato e domenica")
    void everyDisciplineGetsItsTimes() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)), MIX);

        assertThat(weeks).hasSize(8);
        for (MixedWeeks.Week week : weeks) {
            List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
            Map<SportType, Long> bySport = sessions.stream()
                    .collect(Collectors.groupingBy(PlanWriter.Session::sport, Collectors.counting()));
            assertThat(bySport).as("settimana " + week.number())
                    .containsEntry(SportType.RUNNING, 2L).containsEntry(SportType.STRENGTH, 2L)
                    .containsEntry(SportType.SWIMMING, 1L);
            assertThat(sessions).extracting(PlanWriter.Session::day).doesNotHaveDuplicates()
                    .noneMatch(day -> day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY);
        }
    }

    @Test
    @DisplayName("mai ripetute o lungo il giorno dopo gambe pesanti, mai nuoto intenso dopo la palestra pesante sopra")
    void theLoadRulesHold() {
        for (Set<DayOfWeek> off : List.of(EnumSet.noneOf(DayOfWeek.class), EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
            for (MixedWeeks.Week week : MixedWeeks.write(spec(off), MIX)) {
                List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
                for (PlanWriter.Session before : sessions) {
                    for (PlanWriter.Session after : sessions) {
                        if (!after.day().equals(before.day().plusDays(1))) {
                            continue;
                        }
                        assertThat(MixedWeeks.HEAVY_LEGS.contains(before.workout())
                                && MixedWeeks.WANTS_FRESH_LEGS.contains(after.workout()))
                                .as(off + " settimana " + week.number() + ": " + before.workout() + " poi " + after.workout())
                                .isFalse();
                        assertThat(MixedWeeks.HEAVY_UPPER.contains(before.workout())
                                && MixedWeeks.INTENSE_SWIM.contains(after.workout()))
                                .as(off + " settimana " + week.number() + ": " + before.workout() + " poi " + after.workout())
                                .isFalse();
                    }
                }
            }
        }
    }

    /**
     * La conciliazione delle sedute pesanti (16/12, Luca: «squat oggi e ripetute domani, ma anche per braccia tipo dorsali pesanti
     * oggi e calisthenics o crossfit con sbarra domani»): con corsa, palestra e CrossFit insieme, su ogni settimana, mai gambe
     * pesanti prima di una corsa dura o lunga, e mai busto pesante prima del WOD.
     */
    @Test
    @DisplayName("corsa, palestra e CrossFit: mai corsa dura dopo gambe pesanti, mai WOD dopo dorsali pesanti")
    void theHeavyDaysAreKeptApartForLegsAndArms() {
        DisciplineMix mix = DisciplineMix.read("RUNNING:2,STRENGTH:2,CROSSFIT:1");
        for (Set<DayOfWeek> off : List.of(EnumSet.noneOf(DayOfWeek.class), EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
            for (MixedWeeks.Week week : MixedWeeks.write(spec(off), mix)) {
                List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
                for (PlanWriter.Session before : sessions) {
                    for (PlanWriter.Session after : sessions) {
                        if (!after.day().equals(before.day().plusDays(1))) {
                            continue;
                        }
                        String pair = off + " settimana " + week.number() + ": " + before.workout() + " poi " + after.workout();
                        assertThat(MixedWeeks.legsHeavy(before) && MixedWeeks.WANTS_FRESH_LEGS.contains(after.workout()))
                                .as(pair).isFalse();
                        assertThat(MixedWeeks.upperHeavy(before) && MixedWeeks.WANTS_FRESH_UPPER.contains(after.workout()))
                                .as(pair).isFalse();
                    }
                }
            }
        }
    }

    private static List<MixedWeeks.Week> withTheirSport(SportLoad read) {
        return withTheirSport(read, EnumSet.noneOf(DayOfWeek.class));
    }

    private static List<MixedWeeks.Week> withTheirSport(SportLoad read, Set<DayOfWeek> off) {
        return MixedWeeks.write(spec(off), DisciplineMix.read("STRENGTH:3,OTHER:2"),
                new MixedWeeks.Extras(List.of(), false, List.of(), null, false, List.of(), false, List.of(), null,
                        read == null ? null : new MixedWeeks.OwnSport(read.inAPlan(), 90)));
    }

    @Test
    @DisplayName("uno sport scritto a mano sta nella settimana: due volte, con la sua durata, e mai gambe pesanti il giorno prima")
    void theirSportKeepsItsLegsFresh() {
        SportLoad football = new SportLoad(SessionLoads.Intensity.MODERATE, SessionLoads.Intensity.LIGHT, null, true, SportLoad.Effort.VIGOROUS);
        for (Set<DayOfWeek> off : List.of(EnumSet.noneOf(DayOfWeek.class), EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), EnumSet.of(DayOfWeek.WEDNESDAY, DayOfWeek.SUNDAY))) {
            PlanWriter.Session before = null;
            for (MixedWeeks.Week week : withTheirSport(football, off)) {
                List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session)
                        .sorted(java.util.Comparator.comparing(PlanWriter.Session::day)).toList();
                assertThat(sessions.stream().filter(one -> one.sport() == SportType.OTHER)).hasSize(2)
                        .allMatch(one -> one.minutes() == 90 && MixedWeeks.hard(one));
                for (PlanWriter.Session one : sessions) {
                    if (before != null && one.sport() == SportType.OTHER && one.day().equals(before.day().plusDays(1))) {
                        assertThat(MixedWeeks.legsHeavy(before)).as(off + " settimana " + week.number() + ": " + before.workout()).isFalse();
                    }
                    before = one;
                }
            }
        }
    }

    @Test
    @DisplayName("quanto pesa uno sport lo dice la lettura del suo nome: l'arrampicata vuole le braccia fresche, lo yoga niente, e senza lettura pesa")
    void theReadingDecidesWhatItCosts() {
        PlanWriter.Session legs = gym(PlanWriter.Workout.GYM_HEAVY_LOWER);
        PlanWriter.Session arms = gym(PlanWriter.Workout.GYM_HEAVY_UPPER);
        PlanWriter.Session climbing = their(new SportLoad(SessionLoads.Intensity.LIGHT, SessionLoads.Intensity.MODERATE, null, true, SportLoad.Effort.VIGOROUS));
        PlanWriter.Session yoga = their(new SportLoad(SessionLoads.Intensity.LIGHT, null, null, false, SportLoad.Effort.LIGHT));
        assertThat(MixedWeeks.clashCost(arms, climbing)).isGreaterThanOrEqualTo(MixedWeeks.FRESH_UPPER_AFTER_HEAVY);
        assertThat(MixedWeeks.clashCost(legs, climbing)).isLessThan(MixedWeeks.FRESH_LEGS_AFTER_SOME);
        assertThat(MixedWeeks.clashCost(legs, yoga)).isZero();
        assertThat(MixedWeeks.clashCost(legs, their(null))).isGreaterThanOrEqualTo(MixedWeeks.FRESH_LEGS_AFTER_HEAVY);
    }

    private static PlanWriter.Session gym(PlanWriter.Workout workout) {
        return new PlanWriter.Session(MONDAY, SportType.STRENGTH, workout.kind(), workout, null, 60, List.of());
    }

    private static PlanWriter.Session their(SportLoad read) {
        return withTheirSport(read).get(1).sessions().stream().map(MixedWeeks.Placed::session).filter(one -> one.sport() == SportType.OTHER)
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("con tutti i giorni liberi e quattro sedute, un riposo fra due sedute dove ci sta")
    void restDaysBetweenWhenThereIsRoom() {
        DisciplineMix four = DisciplineMix.read("RUNNING:2,STRENGTH:2");
        for (MixedWeeks.Week week : MixedWeeks.write(spec(Set.of()), four)) {
            assertThat(week.sessions()).extracting(placed -> placed.session().day().getDayOfWeek())
                    .as("settimana " + week.number())
                    .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
        }
    }

    @Test
    @DisplayName("ogni seduta dice perché sta lì quando c'è un perché, con una chiave delle due lingue")
    void theWhyIsAKey() {
        List<String> whys = MixedWeeks.write(spec(Set.of()), MIX).stream()
                .flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::why)
                .filter(java.util.Objects::nonNull).distinct().toList();
        assertThat(whys).isNotEmpty().allMatch(key -> key.startsWith("mixedPlan.why."));
        var bundle = AStaleYesNeverReachesTheModelTest.bundle();
        for (String key : whys) {
            assertThat(bundle.getMessage(key, null, java.util.Locale.ITALIAN)).as(key).isNotBlank();
        }
    }

    /**
     * La palestra pesante divisa (31/10, Luca: «la palestra pesante va divisa»): con due palestre a settimana una è di gambe e
     * una di busto, e nessuna settimana ha lo stesso distretto pesante due giorni di fila. Con una palestra sola resta intera.
     */
    @Test
    @DisplayName("due palestre: una pesante di gambe e una di busto, mai lo stesso distretto pesante due giorni di fila")
    void theHeavyGymIsSplit() {
        for (MixedWeeks.Week week : MixedWeeks.write(spec(Set.of()), MIX)) {
            List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
            List<PlanWriter.Workout> gym = sessions.stream().filter(one -> one.sport() == SportType.STRENGTH)
                    .map(PlanWriter.Session::workout).toList();
            if (gym.contains(PlanWriter.Workout.GYM_HEAVY_LOWER)) {
                assertThat(gym).as("settimana " + week.number()).contains(PlanWriter.Workout.GYM_HEAVY_UPPER)
                        .doesNotContain(PlanWriter.Workout.GYM_HEAVY);
            }
            for (PlanWriter.Session before : sessions) {
                for (PlanWriter.Session after : sessions) {
                    if (after.day().equals(before.day().plusDays(1))) {
                        assertThat(MixedWeeks.HEAVY_LEGS.contains(before.workout())
                                && MixedWeeks.HEAVY_LEGS.contains(after.workout())).isFalse();
                        assertThat(MixedWeeks.HEAVY_UPPER.contains(before.workout())
                                && MixedWeeks.HEAVY_UPPER.contains(after.workout())).isFalse();
                    }
                }
            }
        }
        assertThat(MixedWeeks.write(spec(Set.of()), MIX).stream().flatMap(week -> week.sessions().stream())
                .map(placed -> placed.session().workout())).as("almeno una settimana di carico divide")
                .contains(PlanWriter.Workout.GYM_HEAVY_LOWER, PlanWriter.Workout.GYM_HEAVY_UPPER);

        List<PlanWriter.Session> one = MixedWeeks.split(List.of(new PlanWriter.Session(MONDAY, SportType.STRENGTH,
                app.myono.model.SessionKind.STRENGTH, PlanWriter.Workout.GYM_HEAVY, null, 60, List.of(60, 4))));
        assertThat(one).extracting(PlanWriter.Session::workout).as("una palestra sola resta intera")
                .containsExactly(PlanWriter.Workout.GYM_HEAVY);
    }

    // ---------- le sedute scritte a mano (02/11, DA-FARE §65 passo 2) ----------

    /**
     * Davide, 06/11, con «Quando approvo io» e quattro schede total body: <i>«ha inserito due palestre consecutive senza
     * chiedermi permesso»</i>. Con il no, due palestre medie o pesanti sugli stessi muscoli non stanno in giorni di fila,
     * nemmeno fra la domenica e il lunedì dopo, quando c'è posto per alternarle: tre palestre in sei o sette giorni. Con il
     * peso di prima lo stesso piano ne aveva fino a sei coppie, e senza la domenica contro il lunedì una a settimana.
     */
    @Test
    @DisplayName("con il no: palestre total body mai uguali in giorni di fila, nemmeno fra domenica e lunedì, dove c'è posto")
    void noTwoGymsInARowWithoutTheYes() {
        List<MixedWeeks.Card> cards = List.of(
                new MixedWeeks.Card(java.util.UUID.randomUUID(), SessionLoads.Load.UNKNOWN, true, 2, 20),
                new MixedWeeks.Card(java.util.UUID.randomUUID(), SessionLoads.Load.UNKNOWN, true, 2, 20),
                new MixedWeeks.Card(java.util.UUID.randomUUID(), SessionLoads.Load.UNKNOWN, true, 2, 20));
        List<Set<DayOfWeek>> offs = new java.util.ArrayList<>(List.of(EnumSet.noneOf(DayOfWeek.class)));
        for (DayOfWeek day : DayOfWeek.values()) {
            offs.add(EnumSet.of(day));
        }
        for (String mix : List.of("RUNNING:3,STRENGTH:3", "RUNNING:4,STRENGTH:3", "RUNNING:2,STRENGTH:3")) {
            for (Set<DayOfWeek> off : offs) {
                PlanWriter.Spec base = spec(off);
                PlanWriter.Spec plan = new PlanWriter.Spec(base.purpose(), base.discipline(), base.family(),
                        base.planStart(), base.writeFrom(), base.end(), base.raceDay(), 6, base.unavailable(), Set.of(),
                        base.weeklyKm(), base.flatPace(), base.novice());
                List<PlanWriter.Session> all = MixedWeeks.write(plan, DisciplineMix.read(mix),
                        new MixedWeeks.Extras(List.of(), false, cards, null, true)).stream()
                        .flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::session).toList();
                for (PlanWriter.Session one : all) {
                    for (PlanWriter.Session next : all) {
                        if (next.day().equals(one.day().plusDays(1))) {
                            assertThat(MixedWeeks.alikeAgain(one, next))
                                    .as("%s senza %s: palestre uguali il %s e il giorno dopo", mix, off, one.day())
                                    .isFalse();
                        }
                    }
                }
            }
        }
    }

    private static PlanWriter.Session handWritten(LocalDate day, SportType sport, SessionLoads.Load load) {
        return new PlanWriter.Session(day, sport, null, MixedWeeks.workoutOf(sport, null), null, null, List.of(), load,
                null);
    }

    private static PlanWriter.Spec takenOn(LocalDate... days) {
        PlanWriter.Spec base = spec(Set.of());
        return new PlanWriter.Spec(base.purpose(), base.discipline(), base.family(), base.planStart(), base.writeFrom(),
                base.end(), base.raceDay(), base.sessionsPerWeek(), base.unavailable(), Set.of(days), base.weeklyKm(),
                base.flatPace(), base.novice());
    }

    /**
     * Luca, 02/11: «Le sedute scritte a mano devono contare come piano»; quella settimana il piano ne mette di meno, le lascia
     * sul loro giorno, e non le scrive.
     */
    @Test
    @DisplayName("una corsa scritta a mano il sabato della prima settimana: quella settimana il piano scrive una corsa in meno, mai il sabato")
    void aHandWrittenRunCountsAndStays() {
        LocalDate saturday = MONDAY.plusDays(5);
        DisciplineMix running = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.RUNNING, 3)));
        List<MixedWeeks.Week> weeks = MixedWeeks.write(takenOn(saturday), running,
                new MixedWeeks.Extras(List.of(handWritten(saturday, SportType.RUNNING, null)), false, List.of()));

        assertThat(weeks.get(0).counted()).isEqualTo(1);
        assertThat(weeks.get(0).sessions()).as("la settimana con la corsa dell'atleta").hasSize(2)
                .noneMatch(placed -> placed.session().day().equals(saturday));
        assertThat(weeks.subList(1, weeks.size())).as("le altre settimane le hanno tutte")
                .allSatisfy(week -> assertThat(week.sessions()).hasSize(3))
                .allSatisfy(week -> assertThat(week.counted()).isZero());
    }

    @Test
    @DisplayName("due palestre a settimana e una palestra scritta a mano senza scheda il martedì: il mercoledì niente ripetute né lungo")
    void aHandWrittenGymIsSeenByTheRules() {
        LocalDate tuesday = MONDAY.plusDays(1);
        List<MixedWeeks.Week> weeks = MixedWeeks.write(takenOn(tuesday), MIX,
                new MixedWeeks.Extras(List.of(handWritten(tuesday, SportType.STRENGTH, SessionLoads.Load.UNKNOWN)), false, List.of()));

        List<PlanWriter.Session> first = weeks.get(0).sessions().stream().map(MixedWeeks.Placed::session).toList();
        assertThat(weeks.get(0).counted()).isEqualTo(1);
        assertThat(first.stream().filter(one -> one.sport() == SportType.STRENGTH)).as("una palestra in meno").hasSize(1);
        assertThat(first).filteredOn(one -> one.day().equals(tuesday.plusDays(1)))
                .noneMatch(one -> MixedWeeks.WANTS_FRESH_LEGS.contains(one.workout()));
    }

    /**
     * Luca, 02/11: «Due sedute medie sullo stesso distretto possono stare in giorni vicini? Sì, ma solo se [...] l'utente ha
     * scelto che due discipline uguali possono stare in due giorni consecutivi».
     */
    @Test
    @DisplayName("una palestra media di gambe scritta a mano: un'altra palestra di gambe il giorno dopo solo con il sì dell'atleta")
    void twoMediumGymDaysInARowOnlyWithTheYes() {
        SessionLoads.Load mediumLegs = new SessionLoads.Load(Map.of(SessionLoads.Region.LOWER, SessionLoads.Intensity.MODERATE),
                Map.of(), List.of(), true);
        PlanWriter.Session mine = handWritten(MONDAY.plusDays(2), SportType.STRENGTH, mediumLegs);
        assertThat(MixedWeeks.alikeAgain(mine, new PlanWriter.Session(MONDAY.plusDays(3), SportType.STRENGTH,
                app.myono.model.SessionKind.STRENGTH, PlanWriter.Workout.GYM_VOLUME, null, 55, List.of(55, 3))))
                .as("una palestra di volume carica le gambe anche lei").isTrue();
        assertThat(MixedWeeks.alikeAgain(mine, handWritten(MONDAY.plusDays(3), SportType.RUNNING, null)))
                .as("solo fra due palestre").isFalse();
        assertThat(MixedWeeks.alikeAgain(handWritten(MONDAY.plusDays(2), SportType.STRENGTH, SessionLoads.Load.UNKNOWN),
                handWritten(MONDAY.plusDays(3), SportType.STRENGTH, mediumLegs)))
                .as("una palestra senza scheda, o con esercizi non ancora letti, vale pesante finché non si sa").isTrue();

        PlanWriter.Session[] week = new PlanWriter.Session[8];
        week[3] = mine;
        week[4] = new PlanWriter.Session(MONDAY.plusDays(3), SportType.STRENGTH, app.myono.model.SessionKind.STRENGTH,
                PlanWriter.Workout.GYM_VOLUME, null, 55, List.of(55, 3));
        assertThat(MixedWeeks.cost(week, false, false) - MixedWeeks.cost(week, true, false))
                .as("senza il sì, il costo della regola dell'atleta").isEqualTo(MixedWeeks.ALIKE_REGION_AGAIN);

        DisciplineMix gym = new DisciplineMix(List.of(new DisciplineMix.Part(SportType.STRENGTH, 3)));
        for (MixedWeeks.Week one : MixedWeeks.write(takenOn(MONDAY.plusDays(2)), gym,
                new MixedWeeks.Extras(List.of(mine), false, List.of()))) {
            if (one.number() > 1) {
                break;
            }
            assertThat(one.sessions()).extracting(placed -> placed.session().day())
                    .as("senza il sì, nessuna palestra media o pesante attaccata a quella dell'atleta")
                    .doesNotContain(MONDAY.plusDays(1), MONDAY.plusDays(3));
        }
    }

    @Test
    @DisplayName("la prima settimana di un piano misto: il test di ogni disciplina e' la sua prima seduta")
    void everyDisciplineOpensWithItsTest() {
        for (Set<DayOfWeek> off : List.of(Set.<DayOfWeek>of(), EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))) {
            MixedWeeks.Week first = MixedWeeks.write(spec(off), MIX).get(0);
            List<PlanWriter.Session> sessions = first.sessions().stream().map(MixedWeeks.Placed::session)
                    .sorted(java.util.Comparator.comparing(PlanWriter.Session::day)).toList();
            for (SportType sport : List.of(SportType.RUNNING, SportType.STRENGTH, SportType.SWIMMING)) {
                PlanWriter.Session opening = sessions.stream().filter(one -> one.sport() == sport).findFirst().orElseThrow();
                assertThat(PlanTests.Test.is(opening.workout())).as("%s senza %s: la prima seduta e' %s", sport, off,
                        opening.workout()).isTrue();
            }
        }
    }
}
