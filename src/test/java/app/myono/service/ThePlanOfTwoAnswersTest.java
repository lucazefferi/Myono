package app.myono.service;

import app.myono.dto.RaceAnswer;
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
import app.myono.dto.GymBrief;
import app.myono.dto.GymDays;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanShape;
import app.myono.dto.PlanSplit;
import app.myono.dto.PlanWishes;
import app.myono.dto.ProposedWeek;
import app.myono.dto.TextLimits;
import app.myono.model.EventKind;
import app.myono.model.Experience;
import app.myono.model.GymPlace;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceDistance;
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
        PlanAnswers football = towards(RaceDistance.KM10, null).on(days(4), List.of(SportType.RUNNING, SportType.OTHER), "Calcio", null);
        assertThat(PlanFromAnswers.trainedFor(football, List.of(), null).sports()).containsExactly(SportType.RUNNING);
        PlanAnswers byHand = towards(RaceDistance.OTHER, "Corsa di Natale").on(days(3), List.of(SportType.OTHER), "Calcio", null);
        assertThat(PlanFromAnswers.trainedFor(byHand, List.of(), null).written()).isNull();

        assertThat(mix(towards(RaceDistance.KM5, null).on(days(1), List.of(), null, null), null)).as("con un giorno solo si corre")
                .isEqualTo(Map.of(SportType.RUNNING, 1));
        AthleteEventView genoa = race("10 km di Genova", SportType.RUNNING);
        assertThat(mix(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, genoa.id(), PlanFromAnswers.raceOf(genoa)).on(days(1), List.of(), null, null), genoa))
                .as("e così verso una segnata in calendario").isEqualTo(Map.of(SportType.RUNNING, 1));
        assertThat(mix(PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(1), List.of(), null, null), null))
                .as("senza una gara, una seduta sola è dello sport principale").isEqualTo(Map.of(SportType.RUNNING, 1));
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
        assertThat(PlanFromAnswers.goalOf(towards(RaceDistance.OTHER, "Trail 21 km"), null)).as("scritta a mano").isNull();
    }

    @Test
    @DisplayName("si possono scegliere solo gli sport che quel piano può tenere: per una gara che si corre tre, per una con il suo sport nessuno")
    void onlyTheSportsThePlanCanTake() {
        List<SportType> runsAndGym = List.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH);
        AthleteEventView trail = race("Trail del Conero", SportType.TRAIL);
        assertThat(PlanFromAnswers.choicesFor(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, trail.id(), PlanFromAnswers.raceOf(trail)), trail))
                .as("un trail si corre: le corse e la palestra").isEqualTo(runsAndGym);
        AthleteEventView crossfit = race("Open", SportType.CROSSFIT);
        assertThat(PlanFromAnswers.choicesFor(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, crossfit.id(), PlanFromAnswers.raceOf(crossfit)), crossfit)).isEmpty();
        assertThat(PlanFromAnswers.choicesFor(towards(RaceDistance.HALF, null), null)).isEmpty();
        assertThat(PlanFromAnswers.choicesFor(towards(RaceDistance.KM5, null), null)).isEqualTo(runsAndGym);
        assertThat(PlanFromAnswers.choicesFor(PlanAnswers.none(ATHLETE).because(PlanReason.FIT), null)).isEqualTo(SportType.declarable());
    }

    @Test
    @DisplayName("le schede dell'atleta hanno le loro palestre: tre su due, invece di un rifiuto che la pagina non sa risolvere")
    void theirCardsHaveTheirSessions() {
        List<UUID> three = Stream.generate(UUID::randomUUID).limit(3).toList();
        PlanAnswers answers = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(3), List.of(), null, null);
        assertThat(mix(answers.dividedBy(PlanSplit.WORDS, "le mie tre", new GymDays(null, null, three)), null))
                .isEqualTo(Map.of(SportType.RUNNING, 1, SportType.STRENGTH, 2));
        assertThat(mix(answers.dividedBy(PlanSplit.WORDS, "la mia", new GymDays(null, null, three.subList(0, 1))), null))
                .as("una sola non sposta niente").isEqualTo(Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 1));
        Map<DayOfWeek, UUID> twice = Map.of(days(3).get(0), three.get(0), days(3).get(1), three.get(0));
        assertThat(mix(answers.dividedBy(PlanSplit.CARDS, null, new GymDays(twice, null, null)), null))
                .as("la stessa scheda in due giorni sono due palestre").isEqualTo(Map.of(SportType.RUNNING, 1, SportType.STRENGTH, 2));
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
        PlanAnswers mine = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(2), List.of(), null, null)
                .dividedBy(PlanSplit.CARDS, null, new GymDays(Map.of(days(2).get(0), UUID.randomUUID()), null, null));
        PlanNoteReader.Read read = new PlanNoteReader.Read(PlanWishes.NONE, words, false, null);
        assertThat(PlanFromAnswers.withoutTheGym(read, request(mine, null, null)).nothing()).isTrue();
        assertThat(PlanFromAnswers.withoutTheGym(read, request(mine.dividedBy(PlanSplit.MYONO, null, GymDays.NONE), null, null))).isEqualTo(read);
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
        PlanAnswers back = said.forTheDate(PlanReason.BACK, UUID.randomUUID(), null);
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
        PlanAnswers marathon = towards(RaceDistance.MARATHON, null).on(days(4), List.of(), null, null);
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

    /** A second «Cambia qualcosa» must not undo the first in silence: the last word wins only where they disagree. */
    @Test
    @DisplayName("una seconda richiesta tiene tutto quello che chiedeva la prima: le regole, i numeri, il posto e le parole sulla palestra")
    void theSecondWordsJoinTheFirst() {
        PlanWishes rules = new PlanWishes(Set.of(DayOfWeek.WEDNESDAY), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of(DayOfWeek.MONDAY), true,
                true, Map.of(DayOfWeek.FRIDAY, Set.of(SportType.STRENGTH)), List.of(PlanWishes.HardRun.THRESHOLD));
        PlanChange change = new PlanChange(Set.of(DayOfWeek.SATURDAY), 4, Map.of(SportType.RUNNING, 2), 45, 8, GymPlace.BODYWEIGHT, true, 40);
        PlanAnswers both = fit(4).then("niente panca", rules, change).then("una palestra", PlanWishes.NONE, times(SportType.STRENGTH, 1));
        assertThat(both.wishes()).isEqualTo(rules);
        assertThat(both.change()).isEqualTo(new PlanChange(Set.of(DayOfWeek.SATURDAY), 4, Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 1),
                45, 8, GymPlace.BODYWEIGHT, true, 40));
        assertThat(both.gymWords()).as("la seconda non parlava delle schede").isEqualTo("niente panca");
        PlanChange gym = new PlanChange(null, null, null, null, null, null, true, null);
        assertThat(both.then("più petto", PlanWishes.NONE, gym).gymWords()).as("chi scrive le schede legge tutte e due")
                .contains("niente panca", "più petto");
        PlanAnswers longer = both.then("x".repeat(2 * TextLimits.GYM_PREFERENCES), PlanWishes.NONE, gym);
        assertThat(longer.then("più petto", PlanWishes.NONE, gym).gymWords())
                .as("troppo lunghe, cadono le più vecchie").hasSize(2 * TextLimits.GYM_PREFERENCES).endsWith("più petto");
    }

    @Test
    @DisplayName("«anzi, il mercoledì posso»: l'ultima parola ridà un giorno tolto, uno sport vietato, un giorno in più, e un numero che non basta")
    void theLastWordGivesBack() {
        DayOfWeek wednesday = DayOfWeek.WEDNESDAY;
        PlanAnswers without = fit(4).then("mercoledì no", new PlanWishes(Set.of(wednesday), Map.of(), Set.of()), PlanChange.NONE);
        assertThat(without.then("anzi, il mercoledì posso", PlanWishes.NONE, on(wednesday)).trainable()).contains(wednesday);
        PlanWishes runs = new PlanWishes(Set.of(), Map.of(wednesday, SportType.RUNNING), Set.of());
        PlanWishes neverRuns = new PlanWishes(Set.of(), Map.of(), Set.of(), false, false, Map.of(wednesday, Set.of(SportType.RUNNING)));
        assertThat(without.then("mercoledì corsa", runs, PlanChange.NONE).wishes()).as("uno sport in quel giorno lo ridà").isEqualTo(runs);
        assertThat(fit(4).then("mai corsa", neverRuns, PlanChange.NONE).then("mercoledì corsa", runs, PlanChange.NONE).wishes()).isEqualTo(runs);
        assertThat(fit(4).then("mercoledì corsa", runs, PlanChange.NONE).then("mai corsa", neverRuns, PlanChange.NONE).wishes())
                .isEqualTo(neverRuns);
        PlanAnswers saturday = fit(4).then("sabato sì", PlanWishes.NONE, on(DayOfWeek.SATURDAY)).then("sabato no",
                new PlanWishes(Set.of(DayOfWeek.SATURDAY), Map.of(), Set.of()), PlanChange.NONE);
        assertThat(saturday.change().on()).isEmpty();
        PlanAnswers more = fit(4).then("tre allenamenti", PlanWishes.NONE, new PlanChange(null, 3, null, null, null, null, false, null))
                .then("corri quattro volte", PlanWishes.NONE, times(SportType.RUNNING, 4));
        assertThat(mix(more, null)).as("quattro corse non stanno in tre allenamenti: vale il quattro").isEqualTo(Map.of(SportType.RUNNING, 4));
    }

    @Test
    @DisplayName("cambiati gli sport sulla pagina dei giorni, le volte chieste per quelli di prima non contano più")
    void theTimesGoWithTheirSports() {
        PlanAnswers runs = fit(4).then("corri tre volte", PlanWishes.NONE, times(SportType.RUNNING, 3));
        assertThat(mix(runs, null)).containsEntry(SportType.RUNNING, 3);
        assertThat(mix(runs.on(days(4), List.of(SportType.RUNNING, SportType.STRENGTH, SportType.WALKING), null, null), null))
                .isEqualTo(Map.of(SportType.RUNNING, 2, SportType.STRENGTH, 1, SportType.WALKING, 1));
        PlanAnswers football = fit(4).on(days(4), List.of(SportType.OTHER), "Calcio", null)
                .then("tre volte", PlanWishes.NONE, times(SportType.OTHER, 3));
        assertThat(request(football, null, null).daysPerWeek()).isEqualTo((short) 3);
        assertThat(request(football.on(days(4), List.of(SportType.OTHER), "Padel", null), null, null).daysPerWeek())
                .as("un altro sport scritto a mano ha le sue due").isEqualTo((short) 2);
    }

    /** What the seventeen steps asked comes from the profile: read wrong, it is a plan written for somebody else. */
    @Test
    @DisplayName("il livello, il passo e il posto del profilo fanno il piano: le sedute, i minuti in palestra e con che cosa; le parole vincono sul posto")
    void whatTheProfileSaysMakesThePlan() {
        AthleteDiscipline newLifter = level(SportType.STRENGTH, Experience.JUST_STARTED, null);
        List<AthleteDiscipline> runner = List.of(newLifter, level(SportType.RUNNING, Experience.TWO_TO_FOUR, 285));
        PlanAnswers onlyRuns = fit(1).on(List.of(DayOfWeek.values()), List.of(SportType.RUNNING), null, null);
        assertThat(known(onlyRuns, runner, null).daysPerWeek()).as("il livello della corsa, non quello della palestra").isEqualTo((short) 5);
        assertThat(known(onlyRuns, List.of(level(SportType.SWIMMING, Experience.OVER_FIVE, null), newLifter), null).daysPerWeek())
                .as("mai fatta: come lo sport che pratica da meno").isEqualTo((short) 3);

        GymBrief starting = known(fit(4), runner, GymPlace.HOME_DUMBBELLS).gym().asked();
        assertThat(starting.minutes()).as("chi inizia in palestra ha sedute più corte")
                .isLessThan(known(fit(4), List.of(level(SportType.STRENGTH, Experience.TWO_TO_FOUR, null)), null).gym().asked().minutes());
        assertThat(starting.place()).isEqualTo(GymPlace.HOME_DUMBBELLS);
        PlanAnswers bodyweight = fit(4).then("a corpo libero", PlanWishes.NONE,
                new PlanChange(null, null, null, null, null, GymPlace.BODYWEIGHT, false, null));
        assertThat(known(bodyweight, runner, GymPlace.HOME_DUMBBELLS).gym().asked().place()).isEqualTo(GymPlace.BODYWEIGHT);

        PlanAnswers marathon = towards(RaceDistance.MARATHON, null).on(List.of(DayOfWeek.values()), List.of(), null, null);
        assertThat(known(marathon, runner, null).pace()).as("il chilometro secco del profilo").isEqualTo((short) 285);
        assertThat(known(marathon, runner, null).daysPerWeek()).as("MODULO-CORSA §1: da due a quattro anni, cinque").isEqualTo((short) 5);
        assertThat(known(marathon, List.of(level(SportType.RUNNING, Experience.JUST_STARTED, null)), null).daysPerWeek())
                .as("chi comincia ne ha tre, anche verso una maratona").isEqualTo((short) 3);
    }

    @Test
    @DisplayName("ogni ragione chiede il suo piano: lo scopo, la gara con il suo nome, le settimane, la partenza")
    void everyReasonAsksItsPlan() {
        PlanBookService.Request tenKm = request(towards(RaceDistance.KM10, null).on(days(3), List.of(), null, null), null, null);
        assertThat(tenKm.purposes()).containsExactly(PlanPurpose.RACE);
        assertThat(tenKm.raceName()).as("senza un nome suo lo dà chi la segna in calendario, dalla sua distanza").isNull();
        assertThat(tenKm.race().course().km()).isEqualByComparingTo("10");
        assertThat(tenKm.race().sport()).isEqualTo(SportType.RUNNING);
        assertThat(tenKm.weeks()).as("finisce il giorno della gara").isNull();
        PlanBookService.Request lakes = request(towards(RaceDistance.OTHER, "Corsa dei tre laghi").on(days(3), List.of(), null, null), null, null);
        assertThat(lakes.raceName()).isEqualTo("Corsa dei tre laghi");
        PlanBookService.Request leaner = request(fit(3).because(PlanReason.LEANER).then("dalla prossima settimana",
                new PlanWishes(Set.of(), Map.of(), Set.of(), false, true), PlanChange.NONE), null, null);
        assertThat(leaner.purposes()).containsExactly(PlanPurpose.IMPROVE_SPORT);
        assertThat(leaner.weeks()).isPositive();
        assertThat(leaner.fromNextWeek()).isTrue();
        assertThat(tenKm.fromNextWeek()).isFalse();
        AthleteEventView healed = new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(20), EventKind.SURGERY, "Operazione", null, null, 20, null, false);
        assertThat(request(fit(3).forTheDate(PlanReason.HEALED, healed.id(), null), healed, null).purposes()).containsExactly(PlanPurpose.INJURY_RETURN);
    }

    @Test
    @DisplayName("cosa allena un piano: lo sport della gara, quello scritto a mano nel profilo, l'OCR da solo, il trail anche accanto ad altri")
    void whatEachPlanTrains() {
        AthleteEventView trail = race("Trail del Conero", SportType.TRAIL);
        assertThat(PlanFromAnswers.trainedFor(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, trail.id(), PlanFromAnswers.raceOf(trail)), BOTH, trail).sports())
                .as("il trail della gara, con la palestra e la corsa del profilo").containsExactly(SportType.TRAIL, SportType.RUNNING, SportType.STRENGTH);
        List<AthleteDiscipline> football = List.of(BOTH.get(0), new AthleteDiscipline(SportType.OTHER, null, null, null, "Calcio"));
        assertThat(PlanFromAnswers.trainedFor(fit(3), football, null)).as("accanto alla corsa del profilo, non al suo posto")
                .isEqualTo(new PlanFromAnswers.Trained(List.of(SportType.RUNNING, SportType.OTHER), "Calcio"));
        assertThat(PlanFromAnswers.trainedFor(fit(3), football.subList(1, 2), null).alone()).as("da solo: corsa e palestra le mette Myono").isTrue();
        assertThat(PlanFromAnswers.trainedFor(chosen(SportType.RUNNING, SportType.OCR), BOTH, null).sports()).containsExactly(SportType.OCR);
        assertThat(PlanFromAnswers.trainedFor(chosen(SportType.TRAIL, SportType.STRENGTH), BOTH, null).sports())
                .containsExactly(SportType.TRAIL, SportType.STRENGTH);
        assertThat(PlanFromAnswers.trainedFor(chosen(SportType.TRAIL), BOTH, null).sports()).containsExactly(SportType.TRAIL);
        PlanAnswers marathon = towards(RaceDistance.MARATHON, null).on(days(3), List.of(), null, null);
        assertThat(PlanFromAnswers.leftOut(PlanFromAnswers.trainedFor(marathon, BOTH, null), request(marathon, null, null)))
                .as("il blocco di una maratona ha già la sua palestra: niente «non ci stanno tutti e due»").isEmpty();
    }

    @Test
    @DisplayName("«Altro» accanto ad altri sport ha la sua parte della settimana, anche da principale, e il piano ne tiene il nome")
    void aSportOfTheirsSharesTheWeek() {
        PlanAnswers three = fit(4).on(List.of(DayOfWeek.values()), List.of(SportType.STRENGTH, SportType.OTHER), "Calcio", null);
        PlanBookService.Request gymFirst = PlanFromAnswers.requestOf(three.shaped(three.shape().of(SportType.STRENGTH, 5)), BOTH, null,
                null, null, TODAY, null);
        assertThat(gymFirst.mix().column()).isEqualTo("STRENGTH:3,OTHER:2");
        assertThat(gymFirst.discipline()).isEqualTo(SportType.STRENGTH);
        assertThat(gymFirst.sportName()).isEqualTo("Calcio");
        PlanBookService.Request footballFirst = PlanFromAnswers.requestOf(three.shaped(three.shape().of(SportType.OTHER, 5)), BOTH, null,
                null, null, TODAY, null);
        assertThat(footballFirst.mix().column()).isEqualTo("OTHER:3,STRENGTH:2");
        assertThat(footballFirst.discipline()).as("il piano porta il nome dello sport scritto").isNull();
        assertThat(DisciplineMix.read("OTHER:3,STRENGTH:2").total()).isEqualTo(5);
        PlanAnswers obstacles = fit(4).on(days(4), List.of(SportType.OCR, SportType.OTHER), "Calcio", null);
        assertThat(PlanFromAnswers.trainedFor(obstacles, BOTH, null).alone()).as("l'OCR non divide la settimana").isTrue();
    }

    @Test
    @DisplayName("uno sport scritto a mano tiene i giorni liberi e la partenza; le regole sulle corse e sulla palestra accanto restano fuori, e si dice")
    void aSportOfTheirsKeepsItsDays() {
        PlanWishes rules = new PlanWishes(Set.of(DayOfWeek.WEDNESDAY), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of(DayOfWeek.MONDAY), true, true);
        PlanAnswers football = fit(4).on(days(4), List.of(SportType.OTHER), "Calcio", null).then("…", rules, PlanChange.NONE);
        PlanNoteReader.Read taken = PlanFromAnswers.takenBy(football, new PlanFromAnswers.Trained(List.of(), "Calcio"), null);
        assertThat(taken.wishes()).isEqualTo(new PlanWishes(Set.of(DayOfWeek.WEDNESDAY), Map.of(), Set.of(), false, true));
        assertThat(taken.left()).isTrue();
        assertThat(request(football, null, null).daysOff()).contains(DayOfWeek.WEDNESDAY).doesNotContain(DayOfWeek.MONDAY);
    }

    @Test
    @DisplayName("un allenamento solo a settimana cade nel giorno che ha nominato, non nell'ultimo che ha")
    void theOneWorkoutIsOnTheDayNamed() {
        PlanAnswers one = fit(3).then("un allenamento, il mercoledì corsa",
                new PlanWishes(Set.of(), Map.of(DayOfWeek.WEDNESDAY, SportType.RUNNING), Set.of()),
                new PlanChange(null, 1, null, null, null, null, false, null));
        assertThat(request(one, null, null).daysOff()).hasSize(6).doesNotContain(DayOfWeek.WEDNESDAY);
    }

    private static PlanAnswers fit(int days) {
        return PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(days(days), List.of(), null, null);
    }

    private static PlanAnswers chosen(SportType... sports) {
        return fit(3).on(days(3), List.of(sports), null, null);
    }

    private static PlanChange times(SportType sport, int times) {
        return new PlanChange(null, null, Map.of(sport, times), null, null, null, false, null);
    }

    private static PlanChange on(DayOfWeek day) {
        return new PlanChange(Set.of(day), null, null, null, null, null, false, null);
    }

    private static AthleteDiscipline level(SportType sport, Experience years, Integer flatKilometre) {
        return new AthleteDiscipline(sport, null, null,
                new AthleteDiscipline.Level(null, flatKilometre, null, null, null, null, null, null, null, years));
    }

    /** The plan of these answers for an athlete with this profile. */
    private static PlanBookService.Request known(PlanAnswers answers, List<AthleteDiscipline> mine, GymPlace place) {
        return PlanFromAnswers.requestOf(counted(answers), mine, null, place, null, TODAY, null);
    }

    /** As many sessions as the days of these tests, as «Sedute a settimana» would say; seven are «no number said». */
    private static PlanAnswers counted(PlanAnswers said) {
        Integer sessions = said.days().isEmpty() || said.days().size() > PlanShape.MOST ? null : said.days().size();
        return new PlanAnswers(said.userId(), said.reason(), said.race(), said.eventId(), said.days(), said.sports(), said.sportName(),
                said.cards(), said.split(), said.said(), said.gymDays(), said.gymWords(), said.wishes(), said.change(),
                said.shape().of(said.shape().main(), sessions));
    }

    private static PlanAnswers towards(RaceDistance race, String name) {
        return towards(RaceAnswer.NONE.is(SportType.RUNNING, null, race, race.km() == null ? BigDecimal.valueOf(15) : null, null, null)
                .at(name, null, 3, null));
    }

    private static PlanAnswers towards(RaceAnswer race) {
        return PlanAnswers.none(ATHLETE).because(PlanReason.RACE).towards(race);
    }

    private static AthleteEventView race(String title, SportType sport) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(90), EventKind.RACE, title, null, sport, 90, null, false);
    }

    private static List<DayOfWeek> days(int many) {
        return List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY).subList(0, many);
    }

    private static final List<AthleteDiscipline> BOTH = List.of(new AthleteDiscipline(SportType.RUNNING, null, null),
            new AthleteDiscipline(SportType.STRENGTH, null, null));

    private static PlanBookService.Request request(PlanAnswers answers, AthleteEventView date, BigDecimal ran) {
        return PlanFromAnswers.requestOf(counted(answers), BOTH, date, null, ran, TODAY, null);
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
