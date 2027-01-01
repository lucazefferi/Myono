package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Experience;
import app.myono.model.GymSplit;
import app.myono.dto.CatalogExercise;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.RaceCourse;
import app.myono.dto.RaceAnswer;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanGymCard;
import app.myono.dto.PlanWishes;
import app.myono.dto.TextLimits;
import app.myono.model.EventKind;
import app.myono.model.GymPlace;
import app.myono.model.RaceDistance;
import app.myono.model.PlanReason;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;
import app.myono.service.PlanFeatures;

/**
 * «Nuovo piano» asks three things (28/12, Davide: <i>«troppo macchinoso»</i>, <i>«dobbiamo snellire al massimo»</i>): why the
 * athlete trains, what this plan trains (29/12) and which days they have, with the race after the first for who prepares one.
 * Every answer is kept as it is given, and
 * a refusal goes back to the page that asks it.
 */
class ANewPlanAsksWhyAndWhenTest {

    private final NewPlanForTests plan = new NewPlanForTests();

    private PlanAnswers kept() {
        return NewPlanController.answersOf(plan.session, NewPlanForTests.ATHLETE);
    }

    private static AthleteEventView date(EventKind kind, String title, SportType sport, int daysAway) {
        return new AthleteEventView(UUID.randomUUID(), NewPlanForTests.TODAY.plusDays(daysAway), kind, title, null, sport, daysAway, null, false);
    }

    /** «Indietro» is the page before, with its answer: every page is an address of its own (28/12, from the testers). */
    @Test
    @DisplayName("perché, gli sport, il principale con le sedute, da quanto, le schede, il risultato: ognuna ha la sua risposta quando si torna, e «Indietro» è quella prima")
    void thePagesAndTheirAnswers() {
        assertThat(plan.because("STRONGER")).isEqualTo("redirect:/piani/nuovo/discipline");
        ExtendedModelMap what = new ExtendedModelMap();
        assertThat(plan.sports(what)).isEqualTo("training/plan-sports");
        assertThat(what).containsEntry("backTo", "/piani/nuovo").containsEntry("backExact", true)
                .containsEntry("stepNumber", 2).containsEntry("stepCount", 6)
                .as("si parte da quelli del profilo").containsEntry("ticked", List.of(SportType.RUNNING, SportType.STRENGTH));
        assertThat(plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/principale");

        ExtendedModelMap main = main();
        assertThat(main).containsEntry("backTo", "/piani/nuovo/discipline").containsEntry("stepNumber", 3)
                .as("chi non ha detto il livello parte da quattro").containsEntry("sessions", 4);
        assertThat(main.get("sports")).asList().extracting("sport", "chosen", "weeks").as("la settimana di ogni scelta la scrive il server")
                .contains(tuple(SportType.STRENGTH, true, "1=STRENGTH:1;2=STRENGTH:1,RUNNING:1;3=STRENGTH:2,RUNNING:1;4=STRENGTH:2,RUNNING:2;"
                        + "5=STRENGTH:3,RUNNING:2;6=STRENGTH:3,RUNNING:3"));
        assertThat(mainIs("RUNNING", "5")).isEqualTo("redirect:/piani/nuovo/livello");
        assertThat(main()).containsEntry("sessions", 5);

        ExtendedModelMap years = years();
        assertThat(years).containsEntry("backTo", "/piani/nuovo/principale").containsEntry("runs", true).containsEntry("km", 20);
        assertThat(practised("18", "RUNNING", "ONE_TO_TWO", "STRENGTH", "TWO_TO_FOUR")).isEqualTo("redirect:/piani/nuovo/palestra");
        assertThat(years()).containsEntry("km", 18);

        ExtendedModelMap gym = gym();
        assertThat(gym).containsEntry("backTo", "/piani/nuovo/livello").containsEntry("gymLength", null).containsEntry("gymDivided", null);
        assertThat(gym.get("gymSplitChoices")).asList().filteredOn("possible", false).extracting("split")
                .as("con due palestre niente tre giornate e niente un muscolo al giorno")
                .containsExactlyInAnyOrder(GymSplit.PUSH_PULL_LEGS, GymSplit.BY_MUSCLE_GROUP);
        assertThat(plan.questions.lifting(List.of("CHEST", "PIZZA", "BICEPS"), "75", "upper_lower", plan.session, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/come");
        ExtendedModelMap result = new ExtendedModelMap();
        plan.questions.how(plan.session, result, new RedirectAttributesModelMap());
        assertThat(result).containsEntry("backTo", "/piani/nuovo/palestra").containsEntry("stepNumber", 6).containsEntry("stepCount", 6);

        assertThat(plan.said("", new RedirectAttributesModelMap())).as("si può saltare").isEqualTo("redirect:/piani/proposta");
        PlanBookService.Request asked = plan.request();
        assertThat(asked.mix().column()).isEqualTo("RUNNING:3,STRENGTH:2");
        assertThat(asked.daysOff()).as("nessun giorno da scegliere: li sceglie Myono").isEmpty();
        assertThat(asked.baselineKm()).isEqualByComparingTo("18");
        assertThat(asked.weeks()).isEqualTo(12);
        assertThat(asked.gym().asked().muscles()).containsExactlyInAnyOrder(CatalogExercise.Muscle.CHEST, CatalogExercise.Muscle.BICEPS);
        assertThat(asked.gym().asked().minutes()).isEqualTo(75);
        assertThat(asked.gym().asked().split()).isEqualTo(GymSplit.UPPER_LOWER);
        assertThat(asked.gym().days()).as("le schede le scrive Myono").isEqualTo(app.myono.dto.GymDays.NONE);
        ExtendedModelMap why = new ExtendedModelMap();
        plan.questions.why(null, null, Locale.ITALIAN, plan.session, why, new RedirectAttributesModelMap());
        assertThat(((PlanAnswers) why.get("answers")).reason()).as("la risposta di prima c'è ancora").isEqualTo(PlanReason.STRONGER);
        assertThat(why).as("alla prima pagina si torna da dove si era").containsEntry("backExact", false);
    }

    private ExtendedModelMap main() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.main(plan.session, model, new RedirectAttributesModelMap())).isEqualTo("training/plan-main");
        return model;
    }

    private String mainIs(String sport, String sessions) {
        return plan.questions.mainIs(sport, sessions, plan.session, new RedirectAttributesModelMap());
    }

    private ExtendedModelMap years() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.years(plan.session, model, new RedirectAttributesModelMap())).isEqualTo("training/plan-years");
        return model;
    }

    /** @param said a sport and its years, a sport and its years */
    private String practised(String km, String... said) {
        java.util.Map<String, String> typed = new java.util.HashMap<>();
        for (int i = 0; i < said.length; i += 2) {
            typed.put("da-" + said[i], said[i + 1]);
        }
        return plan.questions.practised(typed, km, plan.session, new RedirectAttributesModelMap());
    }

    private ExtendedModelMap gym() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.gym(plan.session, model, new RedirectAttributesModelMap())).isEqualTo("training/plan-gym");
        return model;
    }

    @Test
    @DisplayName("da quanto ti alleni: va nel profilo sport per sport, uno senza risposta si chiede, e chi ha appena iniziato resta tale")
    void theYearsGoToTheProfile() {
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(SportType.RUNNING, null,
                null, app.myono.dto.AthleteDiscipline.Level.NOTHING_DECLARED.practisedFor(Experience.JUST_STARTED))));
        plan.because("FIT");
        plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap());
        assertThat(years().get("sports")).asList().extracting("sport", "said").containsExactlyInAnyOrder(
                tuple(SportType.RUNNING, Experience.UNDER_A_YEAR), tuple(SportType.STRENGTH, null));
        assertThat(practised(null, "RUNNING", "UNDER_A_YEAR")).isEqualTo("redirect:/piani/nuovo/livello");
        verify(plan.users, never()).saysHowLong(any(), any());
        practised("900", "RUNNING", "UNDER_A_YEAR", "STRENGTH", "OVER_FIVE");
        verify(plan.users).saysHowLong(NewPlanForTests.ATHLETE, java.util.Map.of(SportType.STRENGTH, Experience.OVER_FIVE));
        assertThat(kept().shape().km()).as("entro il massimo della pagina").isEqualTo(NewPlanController.MOST_KM);
    }

    @Test
    @DisplayName("la tessera Calisthenics è la palestra con la sbarra, per questo piano; e chi la fa nel profilo può scegliere la palestra")
    void calisthenicsIsAGymAtTheBar() {
        plan.because("FIT");
        plan.training(List.of("RUNNING", "calisthenics"), null, new RedirectAttributesModelMap());
        ExtendedModelMap what = new ExtendedModelMap();
        plan.sports(what);
        assertThat(what).containsEntry("bodyweight", true).containsEntry("ticked", List.of(SportType.RUNNING, SportType.STRENGTH));
        assertThat(main().get("sports")).asList().extracting("key").containsExactlyInAnyOrder("running", "calisthenics");
        plan.said("", new RedirectAttributesModelMap());
        assertThat(plan.request().gym().asked().place()).isEqualTo(GymPlace.CALISTHENICS);

        when(plan.users.trainingPlaceOf(NewPlanForTests.ATHLETE)).thenReturn(GymPlace.CALISTHENICS);
        plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap());
        plan.said("", new RedirectAttributesModelMap());
        assertThat(plan.request().gym().asked().place()).isEqualTo(GymPlace.FULL_GYM);
    }

    @Test
    @DisplayName("prima di «Per cosa ti vuoi allenare?» ogni pagina torna a quella domanda")
    void withoutAReasonThereIsNoPlan() {
        NewPlanForTests fresh = new NewPlanForTests();
        assertThat(fresh.questions.main(fresh.session, new ExtendedModelMap(), new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo");
        assertThat(fresh.questions.years(fresh.session, new ExtendedModelMap(), new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo");
        assertThat(fresh.questions.gym(fresh.session, new ExtendedModelMap(), new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo");
        assertThat(fresh.because("PIZZA")).isEqualTo("redirect:/piani/nuovo");
    }

    @Test
    @DisplayName("gli sport scelti valgono per questo piano: quelli del profilo restano del profilo, uno scritto a mano è il suo piano")
    void theSportsAreThisPlans() {
        plan.because("FIT");
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING", "STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).as("gli stessi del profilo: uno aggiunto dopo entra nel prossimo piano").isEmpty();

        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).containsExactly(SportType.RUNNING);
        assertThat(plan.request().discipline()).isEqualTo(SportType.RUNNING);

        plan.on(List.of("MONDAY", "THURSDAY"), List.of("OTHER"), "Calcio", null, new RedirectAttributesModelMap());
        assertThat(plan.request().sportName()).isEqualTo("Calcio");
        assertThat(plan.request().discipline()).isNull();

        plan.on(List.of("MONDAY", "THURSDAY"), List.of("OTHER"), "Trail running", null, new RedirectAttributesModelMap());
        assertThat(plan.request().discipline()).as("scritto come uno dei nostri: è quello").isEqualTo(SportType.TRAIL);

        plan.on(List.of("MONDAY", "THURSDAY"), List.of("STRENGTH", "RUNNING"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().mix().column()).isEqualTo("RUNNING:1,STRENGTH:1");

        RedirectAttributesModelMap unnamed = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING", "OTHER"), "  ", null, unnamed)).isEqualTo("redirect:/piani/nuovo/discipline");
        assertThat(NewPlanForTests.flash(unnamed)).as("«Altro» senza un nome non è uno sport, e si dice")
                .containsEntry("planError", "plan.sports.error.name");
        RedirectAttributesModelMap none = new RedirectAttributesModelMap();
        assertThat(plan.training(null, null, none)).as("nessuno sport non è una risposta: valevano quelli del profilo, in silenzio")
                .isEqualTo("redirect:/piani/nuovo/discipline");
        assertThat(NewPlanForTests.flash(none)).containsEntry("planError", "plan.sports.error.none");
        assertThat(kept().days()).as("i giorni restano").hasSize(2);
        assertThat(kept().sports()).as("e gli sport di prima").containsExactlyInAnyOrder(SportType.STRENGTH, SportType.RUNNING);
    }

    /** Davide, 29/12: <i>«posso fare palestra, corsa e trail ma volere un piano solo per corsa e trail, o solo palestra e trail»</i>. */
    @Test
    @DisplayName("chi fa palestra, corsa e trail può volere un piano di corsa e trail, o di palestra e trail: il trail resta trail")
    void aPlanForSomeOfTheirSports() {
        plan.trains(SportType.STRENGTH, SportType.RUNNING, SportType.TRAIL);
        List<String> four = List.of("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY");
        plan.because("FIT");
        plan.on(four, List.of("RUNNING", "TRAIL"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().mix().column()).isEqualTo("RUNNING:2,TRAIL:2");
        ExtendedModelMap again = new ExtendedModelMap();
        plan.sports(again);
        assertThat(again).containsEntry("ticked", List.of(SportType.RUNNING, SportType.TRAIL));

        plan.on(four, List.of("STRENGTH", "TRAIL"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().mix().column()).isEqualTo("TRAIL:2,STRENGTH:2");
    }

    /** Who wants to get stronger and only runs has the gym ticked, and can take it away: the plan put it back. */
    @Test
    @DisplayName("«Diventare più forte» propone la palestra a chi corre soltanto, e se la toglie resta tolta")
    void theGymOfWhoWantsToBeStrongerCanBeTakenAway() {
        plan.trains(SportType.RUNNING);
        plan.because("STRONGER");
        ExtendedModelMap what = new ExtendedModelMap();
        plan.sports(what);
        assertThat(what).containsEntry("ticked", List.of(SportType.RUNNING, SportType.STRENGTH));
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().discipline()).isEqualTo(SportType.RUNNING);
        assertThat(plan.request().mix().isMixed()).isFalse();
    }

    /** The review of 28/12: the ticks of a 10 km, kept by the browser, came back on the plan of who only goes to the gym. */
    @Test
    @DisplayName("la pagina degli sport ha un'altra versione quando ne mostra altri: le spunte tenute dal browser sono della gara")
    void theVersionFollowsTheSportsDrawn() {
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(SportType.STRENGTH, null, null)));
        plan.because("RACE");
        plan.runs("KM10", null, "3", null);
        String race = sportsVersion();
        assertThat(sportsVersion()).as("la stessa pagina, la stessa versione").isEqualTo(race);
        plan.because("FIT");
        String gym = sportsVersion();
        assertThat(gym).isNotEqualTo(race);
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(java.util.stream.Stream.of(SportType.RUNNING, SportType.STRENGTH)
                .map(sport -> new app.myono.dto.AthleteDiscipline(sport, null, null)).toList());
        assertThat(sportsVersion()).as("uno sport aggiunto nel profilo si vede").isNotEqualTo(gym);
    }

    @Test
    @DisplayName("verso 10 km la corsa c'è già e resta, con la palestra o senza; una gara di trail è la sua, con le corse e la palestra")
    void theRacesOwnSportStays() {
        plan.because("RACE");
        plan.runs("KM10", null, "3", null);
        ExtendedModelMap what = new ExtendedModelMap();
        plan.sports(what);
        assertThat(what).containsEntry("stepNumber", 4).containsEntry("stepCount", 7).containsEntry("backTo", "/piani/nuovo/gara/quando")
                .containsEntry("ofTheRace", SportType.RUNNING).containsEntry("canWriteSport", false);
        assertThat(plan.on(List.of("MONDAY", "THURSDAY"), List.of(), null, null, new RedirectAttributesModelMap()))
                .as("la sua tessera è ferma e il browser non la manda").isEqualTo("redirect:/piani/proposta");
        assertThat(plan.request().discipline()).isEqualTo(SportType.RUNNING);
        assertThat(plan.request().mix().isMixed()).as("palestra tolta").isFalse();

        AthleteEventView trail = date(EventKind.RACE, "Trail del Conero", SportType.TRAIL, 90);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(trail.id()), any())).thenReturn(Optional.of(trail));
        plan.because("RACE");
        assertThat(tapped(trail.id().toString())).isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(plan.race("TRAIL", null, null, null, null, null, new RedirectAttributesModelMap()))
                .as("il giorno è già in calendario").isEqualTo("redirect:/piani/nuovo/discipline");
        ExtendedModelMap itsOwn = new ExtendedModelMap();
        plan.sports(itsOwn);
        assertThat(itsOwn).containsEntry("ofTheRace", SportType.TRAIL)
                .containsEntry("sportChoices", List.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH));
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().mix().column()).isEqualTo("TRAIL:1,STRENGTH:1");
    }

    /** The case the version was written for: «sabato sì» under the proposal, «Indietro», and the browser unticked the Saturday. */
    @Test
    @DisplayName("un giorno aggiunto con «Cambia» o un'altra gara sono un'altra pagina: il browser non rimette le risposte di prima")
    void theVersionFollowsEveryAnswer() {
        plan.because("FIT");
        plan.on("MONDAY", "THURSDAY");
        String before = versionDrawn();
        mainIs("STRENGTH", "5");
        assertThat(versionDrawn()).as("le sedute").isNotEqualTo(before);

        plan.because("RACE");
        Set<String> races = new HashSet<>();
        races.add(kindVersion());
        for (List<String> said : List.of(List.of("RUNNING", "KM10", "", "", ""), List.of("RUNNING", "HALF", "", "", ""),
                List.of("RUNNING", "OTHER", "15", "", ""), List.of("TRAIL", "", "15", "", ""), List.of("TRAIL", "", "15", "900", ""),
                List.of("TRAIL", "", "15", "900", "Tanta discesa"))) {
            plan.race(said.get(0), null, said.get(1), said.get(2), said.get(3), said.get(4), new RedirectAttributesModelMap());
            assertThat(races.add(kindVersion())).as("un'altra versione per %s", said).isTrue();
        }
        Set<String> dates = new HashSet<>();
        dates.add(dateVersion());
        for (List<String> said : List.of(List.of("", "", "3", ""), List.of("Corsa di Natale", "", "3", ""),
                List.of("Corsa di Natale", "Prato", "3", ""), List.of("Corsa di Natale", "Prato", "6", ""),
                List.of("Corsa di Natale", "Prato", "giorno", "2027-04-11"), List.of("Corsa di Natale", "Prato", "giorno", "2027-04-18"))) {
            plan.date(said.get(0), said.get(1), said.get(2), said.get(3), new RedirectAttributesModelMap());
            assertThat(dates.add(dateVersion())).as("un'altra versione per %s", said).isTrue();
        }
        assertThat(races.add(kindVersion()) || dates.add(dateVersion())).as("la stessa pagina, la stessa versione").isFalse();
    }

    private String sportsVersion() {
        ExtendedModelMap model = new ExtendedModelMap();
        plan.sports(model);
        return (String) model.get("version");
    }

    private String kindVersion() {
        return (String) kind().get("version");
    }

    private String dateVersion() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.date(Locale.ITALIAN, plan.session, model)).isEqualTo("training/plan-race-date");
        return (String) model.get("version");
    }

    /** «Che gara è?» as it opens. */
    private ExtendedModelMap kind() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.kind(plan.session, model, new RedirectAttributesModelMap())).isEqualTo("training/plan-race-kind");
        return model;
    }

    private String yearsOf(String km) {
        return plan.questions.practised(java.util.Map.of("da-RUNNING", "ONE_TO_TWO", "da-STRENGTH", "ONE_TO_TWO"), km, plan.session, new RedirectAttributesModelMap());
    }

    private List<String> ways(ExtendedModelMap model) {
        assertThat(plan.questions.target(Locale.ITALIAN, plan.session, model, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-race-target");
        return ((List<?>) model.get("ways")).stream().map(NewPlanController.RaceWay.class::cast).map(NewPlanController.RaceWay::key).toList();
    }

    private String aimed(String way) {
        return plan.questions.aimed(way, plan.session, new RedirectAttributesModelMap());
    }

    @Test
    @DisplayName("un tempo che non ci sta entro la gara: dopo i chilometri la pagina lo dice, e il piano prende quello scelto")
    void aTimeThatIsTooMuch() {
        plan.runsAKilometreIn(270);
        plan.because("RACE");
        assertThat(plan.raceIn("KM10", "veloce")).as("non è un tempo").isEqualTo("redirect:" + NewPlanController.RACE_KIND);
        plan.raceIn("KM10", "45:00");
        assertThat(kind().get("race")).extracting("targetS").isEqualTo(2700);
        plan.date(null, null, "2", null, new RedirectAttributesModelMap());
        assertThat(yearsOf("20")).isEqualTo("redirect:" + NewPlanController.RACE_TARGET);
        assertThat(ways(new ExtendedModelMap())).containsExactly("tempo", "giorno");
        assertThat(aimed("corta")).as("non era fra le scelte").isEqualTo("redirect:" + NewPlanController.RACE_TARGET);
        assertThat(aimed("tempo")).isEqualTo("redirect:" + NewPlanController.WORDS);
        assertThat(kind().get("race")).extracting("targetS").satisfies(time -> assertThat((int) time).isGreaterThan(2700));
        assertThat(yearsOf("20")).as("adesso ci sta").isEqualTo("redirect:" + NewPlanController.WORDS);
    }

    @Test
    @DisplayName("una gara troppo lunga per la data: si tiene, si sposta o si accorcia; una del calendario si può solo tenere")
    void aRaceThatIsTooLong() {
        plan.runsAKilometreIn(270);
        plan.because("RACE");
        plan.raceIn("HALF", null);
        plan.date(null, null, "2", null, new RedirectAttributesModelMap());
        assertThat(yearsOf("8")).isEqualTo("redirect:" + NewPlanController.RACE_TARGET);
        assertThat(ways(new ExtendedModelMap())).containsExactly("gara", "giorno", "corta");
        aimed("giorno");
        assertThat(yearsOf("8")).as("la domenica nuova basta").isNotEqualTo("redirect:" + NewPlanController.RACE_TARGET);
    }

    private String which(ExtendedModelMap model) {
        return plan.questions.race(plan.session, model, new RedirectAttributesModelMap());
    }

    private String versionDrawn() {
        ExtendedModelMap model = new ExtendedModelMap();
        plan.questions.main(plan.session, model, new RedirectAttributesModelMap());
        return (String) model.get("version");
    }

    @Test
    @DisplayName("quello che si scrive entra nella sessione tagliato alla sua misura, non come lo manda il browser")
    void whatIsKeptIsClipped() {
        plan.because("RACE");
        String long5000 = "x".repeat(5000);
        plan.race("OTHER", long5000, null, null, null, long5000, new RedirectAttributesModelMap());
        plan.date(long5000, long5000, "3", null, new RedirectAttributesModelMap());
        assertThat(kept().race().sportName()).hasSize(TextLimits.TRAINING_PLAN_SPORT);
        assertThat(kept().race().details()).hasSize(TextLimits.EVENT_NOTE);
        assertThat(kept().race().name()).hasSize(TextLimits.EVENT_TITLE);
        assertThat(kept().race().place()).hasSize(TextLimits.EVENT_PLACE);
        plan.because("FIT");
        plan.on(List.of("MONDAY"), List.of("OTHER"), "y".repeat(5000), null, new RedirectAttributesModelMap());
        assertThat(kept().sportName()).hasSize(TextLimits.TRAINING_PLAN_SPORT);
        plan.counting(List.of("MONDAY"));
        understands(app.myono.dto.GymDays.NONE);
        plan.said("z".repeat(5000), new RedirectAttributesModelMap());
        assertThat(kept().said()).hasSize(TextLimits.PLAN_NOTE);
    }

    /** Davide, 29/12: <i>«chiedermi espressamente che tipo di gara è, sport, eventuale distanza, data, luogo … a step per schermate»</i>. */
    @Test
    @DisplayName("una gara: che gara è, poi quando e dove, poi i giorni; una maratona è il suo blocco, dai chilometri e dal passo del profilo")
    void aRaceIsAskedInBetween() {
        assertThat(plan.because("RACE")).isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(which(new ExtendedModelMap())).as("niente in calendario: non c'è un elenco da mostrare")
                .isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(kind()).containsEntry("stepNumber", 2).containsEntry("stepCount", 7).containsEntry("backTo", "/piani/nuovo");
        assertThat(plan.questions.date(Locale.ITALIAN, plan.session, new ExtendedModelMap())).as("prima si dice che gara è")
                .isEqualTo("redirect:/piani/nuovo/gara/tipo");

        assertThat(plan.race("RUNNING", null, "MARATHON", null, null, "Piatta", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/gara/quando");
        ExtendedModelMap when = new ExtendedModelMap();
        plan.questions.date(Locale.ITALIAN, plan.session, when);
        assertThat(when.get("months")).as("ogni «Fra N mesi» con la sua domenica, la stessa del piano")
                .isEqualTo(java.util.Map.of(2, LocalDate.of(2027, 2, 28), 3, LocalDate.of(2027, 3, 28), 6, LocalDate.of(2027, 7, 4)));
        assertThat((AthleteEventView) when.get("raceCard")).as("la gara com'è, prima di dire quando")
                .extracting(AthleteEventView::eventOn, AthleteEventView::sport, AthleteEventView::course)
                .containsExactly(null, SportType.RUNNING, new RaceCourse(new BigDecimal("42.195"), null, null));
        assertThat(when.get("monthNames")).asString().startsWith("GEN FEB").endsWith("NOV DIC");
        assertThat(when).containsEntry("stepNumber", 3).containsEntry("stepCount", 5).containsEntry("backTo", "/piani/nuovo/gara/tipo");
        assertThat(plan.date("Maratona di Roma", "Roma", "3", null, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo/livello");
        ExtendedModelMap days = new ExtendedModelMap();
        plan.questions.years(plan.session, days, new RedirectAttributesModelMap());
        assertThat(days).containsEntry("stepNumber", 4).as("una maratona ha il suo blocco: cosa allenare non si chiede")
                .containsEntry("backTo", "/piani/nuovo/gara/quando");
        assertThat(plan.sports(new ExtendedModelMap())).isEqualTo("redirect:/piani/nuovo/principale");
        assertThat(plan.questions.main(plan.session, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .as("quante volte lo dice la gara").isEqualTo("redirect:/piani/nuovo/livello");
        assertThat(plan.training(List.of("CROSSFIT"), null, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo/principale");
        assertThat(kept().sports()).isEmpty();
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        PlanBookService.Request asked = plan.request();
        assertThat(asked.goal()).isEqualTo(RaceGoal.MARATHON);
        assertThat(asked.raceOn()).as("fra tre mesi, di domenica").isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(asked.raceOn().getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(asked.daysPerWeek()).isEqualTo((short) 3);
        assertThat(asked.baselineKm()).isPositive();
        assertThat(asked.pace()).isPositive();
        assertThat(asked.raceName()).isEqualTo("Maratona di Roma");
        assertThat(asked.race().course()).as("per la data in calendario").isEqualTo(new RaceCourse(new BigDecimal("42.195"), null, "Roma"));
        assertThat(asked.race().details()).as("per il coach che rilegge il piano").isEqualTo("Piatta");
    }

    /** What was typed is there again with its sentence: the rule of 28/12 for every step. */
    @Test
    @DisplayName("quello che manca alla gara si dice, con quello che era già scritto: lo sport, il suo nome, la distanza, i numeri, il giorno")
    void whatTheRaceLacksIsSaid() {
        plan.because("RACE");
        assertThat(kindRefused(null, null, null, null, null)).isEqualTo("plan.race.error.sport");
        assertThat(kindRefused("SWIMMING", null, null, null, null)).as("non è fra quelle che si offrono").isEqualTo("plan.race.error.sport");
        assertThat(kindRefused("OTHER", "  ", null, null, null)).isEqualTo("plan.race.error.sportName");
        assertThat(kindRefused("RUNNING", null, null, null, null)).isEqualTo("plan.race.error.distance");
        assertThat(kindRefused("RUNNING", null, "OTHER", null, null)).as("«Altra distanza» senza i chilometri").isEqualTo("plan.race.error.km");
        assertThat(kindRefused("TRAIL", null, null, "tanti", null)).isEqualTo("plan.race.error.km");
        assertThat(kindRefused("TRAIL", null, null, "21", "novecento")).isEqualTo("plan.race.error.km");
        assertThat(kept().race().sport()).as("lo sport toccato resta").isEqualTo(SportType.TRAIL);
        assertThat(kindRefused("TRAIL", null, null, "21,5", "900")).isNull();
        assertThat(kept().race().course()).isEqualTo(new RaceCourse(new BigDecimal("21.5"), 900, null));
        assertThat(kindRefused("HYROX", null, "HALF", "21,5", "900")).as("Hyrox è lungo sempre uguale").isNull();
        assertThat(kept().race().course().isEmpty()).isTrue();
        assertThat(kindRefused("OTHER", "Corsa a ostacoli", null, null, null)).isNull();
        assertThat(kept().race().sport()).as("scritto come uno dei nostri: è quello").isEqualTo(SportType.OCR);

        assertThat(dateRefused(null, null)).isEqualTo("plan.race.error.when");
        assertThat(dateRefused("giorno", null)).isEqualTo("plan.race.error.day");
        assertThat(dateRefused("giorno", "2026-12-28")).as("oggi non è una gara da preparare").isEqualTo("plan.race.error.day");
        assertThat(dateRefused("giorno", "2031-01-01")).isEqualTo("plan.race.error.day");
        assertThat(kept().race().name()).as("il nome scritto resta").isEqualTo("Corsa dei tre laghi");
        assertThat(dateRefused("giorno", "2027-04-11")).isNull();
        assertThat(kept().race().on()).isEqualTo(LocalDate.of(2027, 4, 11));
        assertThat(dateRefused("6", null)).isNull();
        assertThat(kept().race().on()).as("«Fra 6 mesi» prende il posto del giorno").isNull();
    }

    private String kindRefused(String sport, String written, String distance, String km, String climb) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        String to = plan.race(sport, written, distance, km, climb, null, redirect);
        Object why = NewPlanForTests.flash(redirect).get("planError");
        assertThat(to).isEqualTo(why != null ? "redirect:/piani/nuovo/gara/tipo" : "redirect:/piani/nuovo/gara/quando");
        return (String) why;
    }

    private String dateRefused(String when, String day) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        String to = plan.date("Corsa dei tre laghi", null, when, day, redirect);
        Object why = NewPlanForTests.flash(redirect).get("planError");
        assertThat(to).as("un OCR è il suo piano: cosa allenare non si chiede")
                .isEqualTo(why != null ? "redirect:/piani/nuovo/gara/quando" : "redirect:/piani/nuovo/livello");
        return (String) why;
    }

    @Test
    @DisplayName("una gara di uno sport scritto a mano è il piano di quello sport, con il suo nome in calendario")
    void aRaceOfASportOfTheirs() {
        plan.because("RACE");
        plan.race("OTHER", "Duathlon", null, "30", null, "5 di corsa, 20 di bici, 5 di corsa", new RedirectAttributesModelMap());
        assertThat(plan.date(null, "Pescara", "3", null, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo/livello");
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().sportName()).isEqualTo("Duathlon");
        assertThat(plan.request().raceName()).isEqualTo("Duathlon");
        assertThat(plan.request().race().course()).isEqualTo(new RaceCourse(BigDecimal.valueOf(30), null, "Pescara"));
    }

    @Test
    @DisplayName("una gara già in calendario è un tocco: il piano è per lei, e un'altra data o quella di un altro atleta no")
    void aMarkedRaceIsOneTap() {
        AthleteEventView half = date(EventKind.RACE, "Mezza di Firenze", SportType.RUNNING, 90);
        AthleteEventView back = date(EventKind.RETURN, "Rientro", SportType.RUNNING, 20);
        when(plan.events.between(eq(NewPlanForTests.ATHLETE), any(), any())).thenReturn(List.of(half, back));
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(half.id()), any())).thenReturn(Optional.of(half));
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(back.id()), any())).thenReturn(Optional.of(back));
        plan.because("RACE");
        ExtendedModelMap page = new ExtendedModelMap();
        assertThat(which(page)).isEqualTo("training/plan-race");
        assertThat(page).containsEntry("stepNumber", 2).containsEntry("backTo", "/piani/nuovo");
        assertThat(page.get("races")).as("le date che si preparano, non un rientro").isEqualTo(List.of(half));

        assertThat(tapped(half.id().toString())).isEqualTo("redirect:/piani/nuovo/gara/tipo");
        ExtendedModelMap itsKind = kind();
        assertThat(itsKind).containsEntry("backTo", "/piani/nuovo/gara").containsEntry("stepNumber", 3).containsEntry("stepCount", 5);
        RaceAnswer known = (RaceAnswer) itsKind.get("race");
        assertThat(known.sport()).as("quello che la data dice già").isEqualTo(SportType.RUNNING);
        assertThat(known.distance()).as("il nome la dice: una mezza").isEqualTo(RaceDistance.HALF);
        assertThat(plan.questions.date(Locale.ITALIAN, plan.session, new ExtendedModelMap())).as("il suo giorno è in calendario")
                .isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(plan.race("RUNNING", null, "HALF", null, null, "Tanti ponti", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/livello");
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().eventId()).isEqualTo(half.id());
        assertThat(plan.request().goal()).isEqualTo(RaceGoal.HALF_MARATHON);
        assertThat(plan.request().race().details()).isEqualTo("Tanti ponti");
        assertThat(plan.request().raceName()).as("è già segnata: non se ne segna un'altra").isNull();

        assertThat(tapped(back.id().toString())).isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(tapped(UUID.randomUUID().toString())).as("un id che non è suo").isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(tapped(half.id().toString())).isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(kept().race().details()).as("toccata di nuovo tiene quello che era stato detto").isEqualTo("Tanti ponti");
    }

    /** «Indietro» and another answer: without it the plan would end on the race of before, or a gym plan stay bound to it. */
    @Test
    @DisplayName("tornati indietro, un'altra gara o un'altra ragione lascia quella toccata prima; e una gara passata non si prepara più")
    void anotherAnswerLeavesTheRaceOfBefore() {
        AthleteEventView half = date(EventKind.RACE, "Mezza di Firenze", SportType.RUNNING, 90);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(half.id()), any())).thenReturn(Optional.of(half));
        plan.because("RACE");
        tapped(half.id().toString());
        plan.race("RUNNING", null, "HALF", null, null, null, new RedirectAttributesModelMap());
        plan.on("TUESDAY", "SUNDAY");
        assertThat(plan.request().eventId()).isEqualTo(half.id());
        assertThat(tapped(NewPlanController.ANOTHER)).isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(kept().race()).as("e quello che diceva la mezza se ne va").isEqualTo(RaceAnswer.NONE);
        plan.runs("OTHER", "Corsa dei tre laghi", "3", null);
        plan.on("TUESDAY", "SUNDAY");
        assertThat(plan.request().eventId()).as("il piano è per la gara scritta").isNull();
        assertThat(plan.request().raceName()).isEqualTo("Corsa dei tre laghi");

        tapped(half.id().toString());
        plan.because("STRONGER");
        plan.on("TUESDAY", "SUNDAY");
        assertThat(plan.request().eventId()).as("per diventare più forte non c'è una gara").isNull();

        plan.because("RACE");
        tapped(half.id().toString());
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(half.id()), any()))
                .thenReturn(Optional.of(date(EventKind.RACE, "Mezza di Firenze", SportType.RUNNING, -1)));
        RedirectAttributesModelMap past = new RedirectAttributesModelMap();
        assertThat(plan.questions.main(plan.session, new ExtendedModelMap(), past)).isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(NewPlanForTests.flash(past)).containsEntry("planError", "trainingPlan.error.event");
        assertThat(which(new ExtendedModelMap())).as("non c'è più: si dice qual è quella nuova").isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(kept().eventId()).isNull();
    }

    /** The marathon that started from 20 km a week and stopped at a long run of 13: the kilometres run never reached the plan. */
    @Test
    @DisplayName("i chilometri corsi e il posto dove si allena arrivano al piano senza chiederli")
    void whatIsKnownIsNotAsked() {
        when(plan.runs.weeklyKm(eq(NewPlanForTests.ATHLETE), any())).thenReturn(BigDecimal.valueOf(42));
        when(plan.users.trainingPlaceOf(NewPlanForTests.ATHLETE)).thenReturn(GymPlace.HOME_DUMBBELLS);
        plan.because("RACE");
        plan.runs("MARATHON", null, "6", null);
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().baselineKm()).isEqualByComparingTo("42");
        plan.because("FIT");
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().gym().asked().place()).isEqualTo(GymPlace.HOME_DUMBBELLS);
        assertThat(plan.request().baselineKm()).as("fuori da un blocco verso una gara i chilometri li ha il profilo").isNull();
    }

    private String tapped(String race) {
        return plan.tapped(race, new RedirectAttributesModelMap());
    }

    @Test
    @DisplayName("da una data del calendario «perché» è già risposto: una gara, o un rientro; un id che non è suo no")
    void aDateOfTheCalendarAnswersTheFirst() {
        AthleteEventView healed = date(EventKind.SURGERY, "Operazione", SportType.RUNNING, 30);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(healed.id()), any())).thenReturn(Optional.of(healed));
        assertThat(opened(healed.id().toString(), null)).isEqualTo("redirect:/piani/nuovo/discipline");
        assertThat(kept().reason()).isEqualTo(PlanReason.HEALED);
        AthleteEventView trail = date(EventKind.RACE, "Trail del Conero", SportType.TRAIL, 90);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(trail.id()), any())).thenReturn(Optional.of(trail));
        assertThat(opened(trail.id().toString(), null)).as("di una gara si chiede com'è fatta").isEqualTo("redirect:/piani/nuovo/gara/tipo");
        assertThat(kept().race().sport()).isEqualTo(SportType.TRAIL);
        assertThat(opened(UUID.randomUUID().toString(), null)).isEqualTo("training/plan-why");
    }

    private String opened(String event, List<String> cards) {
        return plan.questions.why(event, cards, Locale.ITALIAN, plan.session, new ExtendedModelMap(),
                new RedirectAttributesModelMap());
    }

    private void understands(app.myono.dto.GymDays gym) {
        when(plan.reader.read(any(), any(), any())).thenReturn(new app.myono.service.PlanNoteReader.Read(PlanWishes.NONE,
                new PlanChange(gym.days(), null, null, null, null, null, false, null, gym), false, null));
    }

    private UUID aCardOfTheirs(String name) {
        UUID id = UUID.randomUUID();
        when(plan.book.gymCards(eq(NewPlanForTests.ATHLETE), any())).thenReturn(List.of(
                new PlanGymCard(id, name, "Gambe · Forza", "6 esercizi", 0, PlanGymCard.Origin.MINE, null, List.of(), null)));
        when(plan.book.gymCardNames(NewPlanForTests.ATHLETE)).thenReturn(java.util.Map.of(name, id));
        return id;
    }

    @Test
    @DisplayName("le schede dell'atleta: la pastiglia c'è se ne ha e il piano ha la palestra; e dalla proposta si torna a dove si è risposto")
    void theirOwnCardsAreOneTapAway() {
        plan.because("FIT");
        plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap());
        assertThat(result()).containsEntry("hasCards", false);
        assertThat(plan.questions.cards(Locale.ITALIAN, plan.session, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .as("senza schede non c'è una pagina delle schede").isEqualTo("redirect:/piani/nuovo/come");
        aCardOfTheirs("Gambe");
        assertThat(result()).containsEntry("hasCards", true);
        plan.said(null, new RedirectAttributesModelMap());
        ExtendedModelMap proposal = new ExtendedModelMap();
        plan.runTheJobs();
        plan.page(proposal);
        assertThat(proposal).containsEntry("backTo", "/piani/nuovo/come");
        plan.training(List.of("RUNNING"), null, new RedirectAttributesModelMap());
        assertThat(result()).as("un piano di sola corsa non ha schede di palestra").containsEntry("hasCards", false);
    }

    private ExtendedModelMap result() {
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(plan.questions.how(plan.session, model, new RedirectAttributesModelMap())).isEqualTo("training/plan-words");
        return model;
    }

    @Test
    @DisplayName("«Te lo dico io»: le parole si leggono una volta, valgono per il piano, e si rileggono solo se cambiano loro o i giorni")
    void theWeekInTheirWords() {
        UUID legs = aCardOfTheirs("Gambe");
        plan.because("FIT");
        plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap());
        plan.counting(List.of("MONDAY", "THURSDAY"));
        app.myono.dto.GymDays gym = new app.myono.dto.GymDays(java.util.Map.of(DayOfWeek.MONDAY, legs), java.util.Map.of(DayOfWeek.FRIDAY, "schiena"), null);
        understands(gym);
        assertThat(plan.said("lunedì gambe, venerdì schiena", new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/proposta");
        assertThat(plan.request().gym().days()).isEqualTo(gym);
        assertThat(plan.request().gym().asked().days()).isEqualTo(java.util.Map.of(DayOfWeek.FRIDAY, "schiena"));
        assertThat(plan.request().daysOff()).as("il venerdì detto a parole c'è").doesNotContain(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
        org.mockito.ArgumentCaptor<app.myono.service.PlanNoteReader.Now> now = org.mockito.ArgumentCaptor.forClass(app.myono.service.PlanNoteReader.Now.class);
        verify(plan.reader).read(eq(NewPlanForTests.ATHLETE), now.capture(), eq("lunedì gambe, venerdì schiena"));
        assertThat(now.getValue().cards()).as("chi legge conosce i nomi delle schede").containsEntry("Gambe", legs);

        plan.said("lunedì gambe, venerdì schiena", new RedirectAttributesModelMap());
        verify(plan.reader, org.mockito.Mockito.times(1)).read(any(), any(), any());
        ExtendedModelMap again = new ExtendedModelMap();
        plan.questions.how(plan.session, again, new RedirectAttributesModelMap());
        assertThat(again).containsEntry("said", "lunedì gambe, venerdì schiena").containsEntry("hasCards", true);
        plan.counting(List.of("MONDAY", "SATURDAY"));
        plan.said("lunedì gambe, venerdì schiena", new RedirectAttributesModelMap());
        verify(plan.reader, org.mockito.Mockito.times(2)).read(any(), any(), any());
    }

    @Test
    @DisplayName("parole che non si riescono a leggere: si torna alla casella con dentro quello che si era scritto, e nessun piano si scrive al posto loro")
    void wordsThatCannotBeRead() {
        plan.because("FIT");
        plan.counting(List.of("MONDAY", "THURSDAY"));
        when(plan.reader.read(any(), any(), any())).thenReturn(new app.myono.service.PlanNoteReader.Read(PlanWishes.NONE, PlanChange.NONE, false, "trainingPlan.note.unread"));
        RedirectAttributesModelMap unread = new RedirectAttributesModelMap();
        assertThat(plan.said("lunedì petto", unread)).isEqualTo("redirect:/piani/nuovo/come");
        assertThat(NewPlanForTests.flash(unread)).containsEntry("planError", "trainingPlan.note.unread").containsEntry("planWords", "lunedì petto");
        verify(plan.proposals, never()).tried(any(), any());
        assertThat(kept().split()).isNull();
    }

    @Test
    @DisplayName("le schede sui loro giorni: un giorno senza scheda è di Myono, uno fuori dal piano o un valore rotto si ignorano, e altre schede tengono il resto")
    void theCardsOnTheirDays() {
        UUID legs = aCardOfTheirs("Gambe");
        plan.because("FIT");
        plan.training(List.of("STRENGTH"), null, new RedirectAttributesModelMap());
        plan.counting(List.of("MONDAY", "WEDNESDAY", "FRIDAY"));
        assertThat(plan.questions.onTheirDays(List.of("MONDAY:" + legs, "WEDNESDAY:", "FRIDAY:" + legs, "SUNDAY:" + legs, "PIZZA", "MONDAY:boh"), plan.session,
                new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/proposta");
        assertThat(plan.request().gym().days().cards()).isEqualTo(java.util.Map.of(DayOfWeek.MONDAY, legs, DayOfWeek.FRIDAY, legs));
        ExtendedModelMap page = new ExtendedModelMap();
        assertThat(plan.questions.cards(Locale.ITALIAN, plan.session, page, new RedirectAttributesModelMap())).isEqualTo("training/plan-cards");
        assertThat(page.get("cardDays")).asList().extracting("id", "card.id").containsExactly(tuple("MONDAY", legs), tuple("WEDNESDAY", null), tuple("FRIDAY", legs));

        plan.session.setAttribute(NewPlanController.ANSWERS, kept().then("più corte", PlanWishes.NONE, new PlanChange(null, null, null, 45, null, null, false, null)));
        plan.questions.onTheirDays(List.of("MONDAY:" + legs), plan.session, new RedirectAttributesModelMap());
        assertThat(plan.request().gym().days().cards()).containsOnlyKeys(DayOfWeek.MONDAY);
        assertThat(plan.request().gym().asked().minutes()).as("quello chiesto sotto la proposta resta").isEqualTo(45);
    }

    /** «Mettila anche in calendario» with no plan for the gym (03/11): the cards just made are the plan's. */
    @Test
    @DisplayName("dalla creazione guidata: la palestra, e solo le sue schede già scelte")
    void theGuidedCardsAreAlreadyChosen() {
        UUID mine = UUID.randomUUID();
        when(plan.book.gymCards(eq(NewPlanForTests.ATHLETE), any())).thenReturn(List.of(
                new PlanGymCard(mine, "Spinta", "Spinta · Massa", "6 esercizi", 0, PlanGymCard.Origin.APP, null, List.of(), null)));
        assertThat(NewPlanController.withTheCards(List.of(mine))).isEqualTo("/piani/nuovo?scheda=" + mine);
        assertThat(opened(null, List.of(mine.toString(), UUID.randomUUID().toString()))).isEqualTo("redirect:/piani/nuovo/discipline");
        assertThat(kept().cards()).as("un id che non è suo non si spunta").containsExactly(mine);
        assertThat(kept().sports()).containsExactly(SportType.STRENGTH);
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("STRENGTH"), null, List.of(mine.toString()), new RedirectAttributesModelMap());
        assertThat(plan.request().gym().days().cards()).isEqualTo(java.util.Map.of(DayOfWeek.MONDAY, mine));
        plan.session.setAttribute(NewPlanController.ANSWERS, kept().then("giovedì no, sabato sì",
                new app.myono.dto.PlanWishes(java.util.Set.of(DayOfWeek.THURSDAY), java.util.Map.of(), java.util.Set.of()),
                new PlanChange(Set.of(DayOfWeek.SATURDAY), null, null, null, null, null, false, null)));
        opened(null, List.of(mine.toString()));
        assertThat(kept().days()).as("i giorni sono quelli del piano che si vedeva").containsExactly(DayOfWeek.MONDAY, DayOfWeek.SATURDAY);
    }

    @Test
    @DisplayName("un piano verso una gara è del Pro, detto al primo tocco; un altro blocco aperto si chiede dove si è risposto")
    void whatThePlanCannotTakeIsSaidWhereItIsAsked() {
        when(plan.features.allows(NewPlanForTests.ATHLETE, PlanFeatures.Feature.RACE_PLANS)).thenReturn(false);
        RedirectAttributesModelMap pro = new RedirectAttributesModelMap();
        assertThat(plan.questions.because("RACE", plan.session, pro)).isEqualTo("redirect:/piani/nuovo");
        assertThat(NewPlanForTests.flash(pro)).containsEntry("planError", "plan.feature.racePlans");

        plan.because("FIT");
        plan.answers(new PlanBookService.Outcome(null, null, new app.myono.dto.PlanCard(UUID.randomUUID(), "Maratona di Roma",
                List.of("race"), null, null, "28 set", "21 mar", true, true, false, false, 1, 25, List.of())));
        RedirectAttributesModelMap asks = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of("MONDAY"), null, null, null, asks)).isEqualTo("redirect:/piani/nuovo/come");
        assertThat(NewPlanForTests.flash(asks)).containsKey("conflict");
        plan.questions.withTheOther("unisci", plan.session, new RedirectAttributesModelMap());
        assertThat(plan.request().choice()).isEqualTo(PlanBookService.Choice.MERGE);

        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.tooMany", null));
        RedirectAttributesModelMap full = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of("MONDAY"), null, null, null, full)).isEqualTo("redirect:/piani/nuovo/come");
        assertThat(NewPlanForTests.flash(full)).as("il tetto dice il suo numero").containsEntry("planErrorArg", PlanBookService.MOST_OPEN);
    }

    /** Every refusal the service can give, read from its source: a new one without a page would end on the days in silence. */
    @Test
    @DisplayName("ogni rifiuto del servizio dei piani ha la pagina della sua domanda")
    void everyRefusalHasItsPage() throws IOException {
        PlanAnswers race = PlanAnswers.none(NewPlanForTests.ATHLETE).because(PlanReason.RACE);
        PlanAnswers fit = PlanAnswers.none(NewPlanForTests.ATHLETE).because(PlanReason.FIT);
        assertThat(NewPlanController.pageOf("trainingPlan.error.purpose", race)).isEqualTo(NewPlanController.WHY);
        assertThat(NewPlanController.pageOf("plan.race.error.when", race)).isEqualTo(NewPlanController.RACE_DATE);
        assertThat(NewPlanController.pageOf("plan.race.error.km", race)).isEqualTo(NewPlanController.RACE_KIND);
        PlanAnswers marked = PlanAnswers.none(NewPlanForTests.ATHLETE).forTheDate(PlanReason.RACE, UUID.randomUUID(), null);
        assertThat(NewPlanController.pageOf("plan.race.error.tooClose", marked)).as("il suo giorno è in calendario: si dice quale gara")
                .isEqualTo(NewPlanController.RACE);
        assertThat(NewPlanController.pageOf("plan.sports.error.none", fit)).isEqualTo(NewPlanController.SPORTS);
        assertThat(NewPlanController.pageOf("trainingPlan.error.event", fit)).as("un rientro che non c'è più").isEqualTo(NewPlanController.WHY);
        List<String> aboutTheRace = List.of("trainingPlan.error.event", "trainingPlan.error.raceDate", "trainingPlan.error.duration",
                "trainingPlan.error.notOpened");
        Pattern keys = Pattern.compile("\"((?:trainingPlan|event)\\.error\\.[a-zA-Z.]+)\"");
        List<String> all = keys.matcher(Files.readString(Path.of("src/main/java/app/myono/service/PlanBookService.java"),
                StandardCharsets.UTF_8)).results().map(found -> found.group(1)).distinct().toList();
        assertThat(all).as("le chiavi trovate").contains("trainingPlan.error.purpose", "trainingPlan.error.cards");
        for (String key : all) {
            assertThat(NewPlanController.pageOf(key, race)).as(key).isEqualTo(
                    "trainingPlan.error.purpose".equals(key) ? NewPlanController.WHY
                            : aboutTheRace.contains(key) ? NewPlanController.RACE_DATE : NewPlanController.WORDS);
        }
    }

    /** The review of 28/12: a 10 km drew two of three sports, and sending the page as it was took the third off the next plan. */
    @Test
    @DisplayName("gli sport rimandati com'erano non sono una scelta, e una gara troppo vicina si dice sulla sua pagina")
    void whatWasNotTouchedIsNotAnswered() {
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(java.util.stream.Stream
                .of(SportType.RUNNING, SportType.STRENGTH, SportType.CROSSFIT)
                .map(sport -> new app.myono.dto.AthleteDiscipline(sport, null, null)).toList());
        plan.because("RACE");
        plan.runs("KM10", null, "3", null);
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING", "STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).isEmpty();
        plan.because("FIT");
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("CROSSFIT", "RUNNING", "STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).as("e CrossFit è ancora lì").isEmpty();
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).containsExactly(SportType.RUNNING);

        plan.because("RACE");
        plan.runs("KM10", null, "3", null);
        plan.answers(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 0, 0, 0));
        RedirectAttributesModelMap close = new RedirectAttributesModelMap();
        plan.on(List.of("MONDAY"), null, null, null, close);
        assertThat(NewPlanForTests.flash(close)).containsEntry("planError", "plan.race.error.tooClose");
    }

    @Test
    @DisplayName("le risposte di un altro atleta, nella stessa sessione, non sono di nessuno")
    void anotherAthletesAnswersAreNobodys() {
        plan.because("STRONGER");
        plan.signedIn(UUID.randomUUID());
        ExtendedModelMap why = new ExtendedModelMap();
        plan.questions.why(null, null, Locale.ITALIAN, plan.session, why, new RedirectAttributesModelMap());
        assertThat(((PlanAnswers) why.get("answers")).reason()).isNull();
    }
}
