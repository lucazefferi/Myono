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
import java.util.List;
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
    @DisplayName("la spunta ha il numero della settimana scritta, e uno sport senza sedute non ne ha una: mai «0 volte a settimana»")
    void theTickCountsWhatWasWritten() {
        PlanBookService.Request oneDay = request(PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(1), List.of(), null, null), null, null);
        PlanChange asked = new PlanChange(null, 4, Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 3), null, null, null, false, null);
        PlanChange said = PlanFromAnswers.asWritten(asked, oneDay);
        assertThat(said.times()).isEqualTo(Map.of(SportType.STRENGTH, 1));
        assertThat(said.total()).isEqualTo(1);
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

    private static PlanBookService.Request request(PlanAnswers answers, AthleteEventView date, BigDecimal ran) {
        return PlanFromAnswers.requestOf(answers, List.of(new AthleteDiscipline(SportType.RUNNING, null, null),
                new AthleteDiscipline(SportType.STRENGTH, null, null)), date, null, ran, TODAY, null);
    }

    /** The sessions of each sport, whether they are one or more. */
    private static Map<SportType, Integer> mix(PlanAnswers answers, AthleteEventView date) {
        PlanBookService.Request asked = request(answers, date, null);
        return asked.mix().isMixed() ? asked.mix().parts().stream()
                .collect(java.util.stream.Collectors.toMap(DisciplineMix.Part::sport, DisciplineMix.Part::times))
                : Map.of(asked.discipline(), (int) asked.daysPerWeek());
    }
}
