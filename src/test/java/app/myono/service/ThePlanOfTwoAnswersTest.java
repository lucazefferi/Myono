package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWishes;
import app.myono.dto.ProposedWeek;
import app.myono.model.EventKind;
import app.myono.model.PlanRace;
import app.myono.model.PlanReason;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.WeekProgressRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What the two answers of «Nuovo piano» become (28/12, {@link PlanFromAnswers}): the race, its sports, its days, its kilometres. */
class ThePlanOfTwoAnswersTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    @Test
    @DisplayName("«Diventare più forte» has the gym, also for a profile that only runs; not beside a sport that lifts, nor over a choice")
    void whoWantsToBeStrongerLifts() {
        PlanAnswers stronger = PlanAnswers.none(ATHLETE).because(PlanReason.STRONGER);
        assertThat(PlanFromAnswers.trainedFor(stronger, only(SportType.RUNNING), null).sports())
                .containsExactlyInAnyOrder(SportType.RUNNING, SportType.STRENGTH);
        assertThat(PlanFromAnswers.trainedFor(stronger, only(SportType.HYROX), null).sports()).containsExactly(SportType.HYROX);
        assertThat(PlanFromAnswers.trainedFor(stronger.on(List.of(DayOfWeek.MONDAY), List.of(SportType.RUNNING), null, null),
                only(SportType.RUNNING, SportType.STRENGTH), null).sports()).as("chosen in «Cambia»").containsExactly(SportType.RUNNING);
        assertThat(PlanFromAnswers.trainedFor(PlanAnswers.none(ATHLETE).because(PlanReason.FIT), only(SportType.RUNNING), null).sports())
                .containsExactly(SportType.RUNNING);
    }

    private static List<AthleteDiscipline> only(SportType... sports) {
        return Arrays.stream(sports).map(sport -> new AthleteDiscipline(sport, null, null, null)).toList();
    }

    @Test
    @DisplayName("una gara di corsa si prepara correndo, anche con uno sport scritto a mano, un giorno solo o segnata in calendario")
    void aRaceThatIsRunIsRun() {
        PlanAnswers football = towards(PlanRace.KM10, null).on(days(4), List.of(SportType.RUNNING, SportType.OTHER), "Calcio", null);
        assertThat(PlanFromAnswers.trainedFor(football, List.of(), null).sports()).containsExactly(SportType.RUNNING);
        PlanAnswers byHand = towards(PlanRace.OTHER, "Corsa di Natale").on(days(3), List.of(SportType.OTHER), "Calcio", null);
        assertThat(PlanFromAnswers.trainedFor(byHand, List.of(), null).written()).isNull();

        assertThat(mix(towards(PlanRace.KM5, null).on(days(1), List.of(), null, null), null)).as("con un giorno solo si corre")
                .isEqualTo(Map.of(SportType.RUNNING, 1));
        AthleteEventView genoa = race("10 km di Genova", SportType.RUNNING);
        assertThat(mix(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, genoa.id()).on(days(1), List.of(), null, null), genoa))
                .as("e così verso una segnata in calendario").isEqualTo(Map.of(SportType.RUNNING, 1));
        assertThat(mix(PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(1), List.of(), null, null), null))
                .as("senza una gara il giorno solo è della palestra").isEqualTo(Map.of(SportType.STRENGTH, 1));
    }

    @Test
    @DisplayName("mezze e maratone si riconoscono anche dagli altri nomi; un half ironman, un'ultra e un trail no")
    void theNamesOfAHalfAndAMarathon() {
        for (String half : List.of("Maratonina di Prato", "Rome Half", "Stramilano Half", "21 km di Roma", "Mezza di Milano", "RomaOstia Half Marathon")) {
            assertThat(PlanFromAnswers.goalOf(half, SportType.RUNNING)).as(half).isEqualTo(RaceGoal.HALF_MARATHON);
        }
        assertThat(PlanFromAnswers.goalOf("Roma 42,195", SportType.RUNNING)).isEqualTo(RaceGoal.MARATHON);
        for (String other : List.of("Half Ironman Pescara", "Ultramaratona del Gargano", "10 km di Genova", "Half")) {
            assertThat(PlanFromAnswers.goalOf(other, null)).as(other).isNull();
        }
        assertThat(PlanFromAnswers.goalOf("Trail 21 km", SportType.TRAIL)).isNull();
        assertThat(PlanFromAnswers.goalOf(towards(PlanRace.OTHER, "Trail 21 km"), null)).as("scritta a mano").isNull();
    }

    @Test
    @DisplayName("«Cambia» offre solo gli sport che quel piano può tenere: per una gara di corsa due, per una con il suo sport nessuno")
    void onlyTheSportsThePlanCanTake() {
        AthleteEventView trail = race("Trail del Conero", SportType.TRAIL);
        assertThat(PlanFromAnswers.choicesFor(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, trail.id()), trail)).isEmpty();
        assertThat(PlanFromAnswers.choicesFor(towards(PlanRace.HALF, null), null)).isEmpty();
        assertThat(PlanFromAnswers.choicesFor(towards(PlanRace.KM5, null), null)).containsExactly(SportType.RUNNING, SportType.STRENGTH);
        assertThat(PlanFromAnswers.choicesFor(PlanAnswers.none(ATHLETE).because(PlanReason.FIT), null)).isEqualTo(SportType.declarable());
    }

    @Test
    @DisplayName("le schede dell'atleta hanno le loro palestre: tre su due, invece di un rifiuto che la pagina non sa risolvere")
    void theirCardsHaveTheirSessions() {
        List<UUID> three = Stream.generate(UUID::randomUUID).limit(3).toList();
        PlanAnswers answers = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(3), List.of(), null, three);
        assertThat(mix(answers, null)).isEqualTo(Map.of(SportType.RUNNING, 1, SportType.STRENGTH, 2));
        assertThat(mix(answers.on(days(3), List.of(), null, three.subList(0, 1)), null)).as("una sola non sposta niente")
                .isEqualTo(Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 1));
    }

    @Test
    @DisplayName("la spunta ha il numero della settimana che si vede, e uno sport senza sedute non ne ha una: mai «0 volte a settimana»")
    void theTickCountsWhatWasWritten() {
        PlanChange asked = new PlanChange(null, 4, Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 3), null, null, null, false, null);
        PlanChange said = PlanFromAnswers.asWritten(asked, week(Map.of(DayOfWeek.MONDAY, SportType.STRENGTH), false));
        assertThat(said.times()).isEqualTo(Map.of(SportType.STRENGTH, 1));
        assertThat(said.total()).isEqualTo(1);
    }

    /** The review of 28/12: eleven sentences of the proposal were not true of the rows under them. One rule: the week shown decides. */
    @Test
    @DisplayName("una regola ha la spunta solo se la settimana che si vede la tiene: il giorno con una seduta, lo sport nel suo giorno, mai, leggero, a giorni alterni")
    void aRuleIsTickedWhenTheWeekKeepsIt() {
        PlanWishes rules = new PlanWishes(Set.of(DayOfWeek.TUESDAY), Map.of(DayOfWeek.FRIDAY, SportType.RUNNING), Set.of(DayOfWeek.MONDAY), true,
                false, Map.of(DayOfWeek.SUNDAY, Set.of(SportType.STRENGTH)), List.of(PlanWishes.HardRun.THRESHOLD));
        PlanChange change = new PlanChange(Set.of(DayOfWeek.SATURDAY), null, null, null, null, null, false, null);
        ProposedWeek kept = week(Map.of(DayOfWeek.MONDAY, SportType.STRENGTH, DayOfWeek.FRIDAY, SportType.RUNNING, DayOfWeek.SATURDAY,
                SportType.STRENGTH, DayOfWeek.SUNDAY, SportType.RUNNING), false);
        assertThat(PlanNoteSaid.of(rules, change, kept, Set.of(PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.HILLS), Locale.ITALIAN))
                .hasSize(7).allMatch(PlanNoteSaid::held);
        ProposedWeek other = week(Map.of(DayOfWeek.MONDAY, SportType.STRENGTH, DayOfWeek.SUNDAY, SportType.STRENGTH), true);
        assertThat(PlanNoteSaid.of(rules, change, other, Set.of(PlanWishes.HardRun.HILLS), Locale.ITALIAN)).filteredOn(PlanNoteSaid::held)
                .extracting(PlanNoteSaid::key).as("un giorno tolto è tolto; il resto resta in elenco e lo dice")
                .containsExactly("trainingPlan.note.rule.off");
    }

    @Test
    @DisplayName("un giorno senza nessuno degli sport del piano è un giorno libero; se così non ne resta uno, valgono i giorni toccati")
    void aDayWithoutItsSportsIsOff() {
        PlanWishes rules = new PlanWishes(Set.of(), Map.of(), Set.of(DayOfWeek.WEDNESDAY), false, false,
                Map.of(DayOfWeek.WEDNESDAY, Set.of(SportType.RUNNING, SportType.STRENGTH), DayOfWeek.MONDAY, Set.of(SportType.RUNNING)), List.of());
        PlanAnswers three = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(3), List.of(), null, null);
        PlanNoteReader.Read read = PlanFromAnswers.takenBy(new PlanNoteReader.Read(rules, PlanChange.NONE, false, null),
                PlanFromAnswers.trainedFor(three, BOTH, null), null, false);
        assertThat(read.left()).as("capito tutto").isFalse();
        assertThat(read.wishes().off()).containsExactly(DayOfWeek.WEDNESDAY);
        assertThat(read.wishes().never()).containsOnlyKeys(DayOfWeek.MONDAY);
        assertThat(read.wishes().easy()).isEmpty();
        PlanAnswers said = three.then("mercoledì niente corsa e niente palestra", rules, PlanChange.NONE);
        assertThat(request(said, null, null).daysOff()).contains(DayOfWeek.WEDNESDAY).doesNotContain(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        PlanAnswers one = said.on(List.of(DayOfWeek.MONDAY), List.of(SportType.RUNNING), null, null);
        assertThat(mix(one, null)).isEqualTo(Map.of(SportType.RUNNING, 1));
    }

    @Test
    @DisplayName("uno sport dato a un giorno c'è, anche se i giorni sono pochi; da solo nel piano, «una volta» è una volta")
    void aSportAskedForIsThere() {
        PlanAnswers sunday = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(List.of(DayOfWeek.SUNDAY), List.of(), null, null)
                .then("domenica corsa", new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()), PlanChange.NONE);
        assertThat(mix(sunday, null)).isEqualTo(Map.of(SportType.RUNNING, 1));
        PlanAnswers runs = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(3), List.of(SportType.RUNNING), null, null)
                .then("corri una volta", PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.RUNNING, 1), null, null, null, false, null));
        assertThat(request(runs, null, null).daysOff()).as("un giorno solo, o il piano ne scrive due").hasSize(6).doesNotContain(DayOfWeek.FRIDAY);
    }

    @Test
    @DisplayName("con le sole schede dell'atleta le parole sulla palestra non cambiano niente, e non hanno una spunta")
    void theirOwnCardsAreNotRewritten() {
        PlanChange words = new PlanChange(null, null, null, 45, null, null, true, null);
        PlanAnswers mine = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(2), List.of(), null, List.of(UUID.randomUUID()));
        PlanNoteReader.Read read = new PlanNoteReader.Read(PlanWishes.NONE, words, false, null);
        assertThat(PlanFromAnswers.withoutTheGym(read, request(mine, null, null)).nothing()).isTrue();
        assertThat(PlanFromAnswers.withoutTheGym(read, request(mine.on(days(2), List.of(), null, null), null, null))).isEqualTo(read);
    }

    @Test
    @DisplayName("rifatti i giorni, una regola su un giorno che non c'è più se ne va con lui; e una data del calendario è un altro piano")
    void aRuleGoesWithItsDay() {
        PlanWishes rules = new PlanWishes(Set.of(), Map.of(DayOfWeek.FRIDAY, SportType.RUNNING), Set.of(DayOfWeek.MONDAY), true, false,
                Map.of(DayOfWeek.WEDNESDAY, Set.of(SportType.STRENGTH)), List.of());
        PlanAnswers said = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(3), List.of(), null, null).then("…", rules,
                new PlanChange(Set.of(DayOfWeek.SATURDAY), null, null, 45, null, null, true, null));
        PlanWishes left = said.on(List.of(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), List.of(), null, null).wishes();
        assertThat(left.easy()).containsExactly(DayOfWeek.MONDAY);
        assertThat(left.apart()).isTrue();
        assertThat(left.sports()).isEmpty();
        assertThat(left.never()).isEmpty();
        PlanAnswers back = said.forTheDate(PlanReason.BACK, UUID.randomUUID());
        assertThat(back.days()).as("i giorni sono suoi, e lo seguono").containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY);
        assertThat(back.wishes()).isEqualTo(PlanWishes.NONE);
        assertThat(back.change()).isEqualTo(PlanChange.NONE);
        assertThat(back.gymWords()).isNull();
    }

    /** MODULO-CORSA: a marathon asks a longest run of 28-35 km, and from 20 km a week it stopped at 13. */
    @Test
    @DisplayName("il blocco di una gara parte dai chilometri del profilo, poi da quelli delle ultime settimane se sono di più")
    void theKilometresOfTheBlock() {
        PlanAnswers marathon = towards(PlanRace.MARATHON, null).on(days(4), List.of(), null, null);
        assertThat(request(marathon, null, null).baselineKm()).isEqualByComparingTo("20");
        assertThat(request(marathon, null, BigDecimal.valueOf(42)).baselineKm()).isEqualByComparingTo("42");
        assertThat(request(marathon, null, BigDecimal.valueOf(6)).baselineKm()).as("un telefono collegato ieri ne sa una parte")
                .isEqualByComparingTo("20");
        List<AthleteDiscipline> said = List.of(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("35"), 4));
        assertThat(PlanFromAnswers.requestOf(marathon, said, null, null, BigDecimal.valueOf(42), TODAY, null).baselineKm())
                .as("detto nel profilo").isEqualByComparingTo("35");
    }

    @Test
    @DisplayName("i chilometri delle ultime quattro settimane sono la loro media, e niente per chi non ha corso")
    void theAverageOfFourWeeks() {
        WeekProgressRepository weeks = mock(WeekProgressRepository.class);
        ZoneId rome = ZoneId.of("Europe/Rome");
        AthleteNow now = new AthleteNow(rome, TODAY, LocalTime.NOON);
        RecentRuns runs = new RecentRuns(weeks);
        assertThat(runs.weeklyKm(ATHLETE, now)).isNull();
        when(weeks.since(any(), any(), any())).thenReturn(Map.of(SportType.RUNNING, new WeekProgressRepository.WeekTotals(12, 168_400, Set.of())));
        assertThat(runs.weeklyKm(ATHLETE, now)).isEqualByComparingTo("42");
        verify(weeks, org.mockito.Mockito.atLeastOnce()).since(eq(ATHLETE),
                eq(TODAY.minusWeeks(4).atStartOfDay(rome).toInstant()), eq(rome));
    }

    private static PlanAnswers towards(PlanRace race, String name) {
        return PlanAnswers.none(ATHLETE).because(PlanReason.RACE).towards(race, name, 3, null);
    }

    private static AthleteEventView race(String title, SportType sport) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(90), EventKind.RACE, title, null, sport, 90, null, null, null, false);
    }

    private static List<DayOfWeek> days(int many) {
        return List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY).subList(0, many);
    }

    private static final List<AthleteDiscipline> BOTH = List.of(new AthleteDiscipline(SportType.RUNNING, null, null),
            new AthleteDiscipline(SportType.STRENGTH, null, null));

    private static PlanBookService.Request request(PlanAnswers answers, AthleteEventView date, BigDecimal ran) {
        return PlanFromAnswers.requestOf(answers, BOTH, date, null, ran, TODAY, null);
    }

    /** A week as the proposal shows it, with one session on some of its days. */
    private static ProposedWeek week(Map<DayOfWeek, SportType> sessions, boolean hard) {
        return new ProposedWeek(Stream.of(DayOfWeek.values()).map(day -> new ProposedWeek.Day(TODAY.with(day), !sessions.containsKey(day) ? List.of()
                : List.of(new ProposedWeek.Session(sessions.get(day), "x", null, null, null, null, null, null, null, hard)))).toList());
    }

    /** The sessions of each sport, whether they are one or more. */
    private static Map<SportType, Integer> mix(PlanAnswers answers, AthleteEventView date) {
        PlanBookService.Request asked = request(answers, date, null);
        return asked.mix().isMixed() ? asked.mix().parts().stream()
                .collect(java.util.stream.Collectors.toMap(DisciplineMix.Part::sport, DisciplineMix.Part::times))
                : Map.of(asked.discipline(), (int) asked.daysPerWeek());
    }
}
