package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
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

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanGymCard;
import app.myono.dto.PlanWishes;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekdayChoice;
import app.myono.model.EventKind;
import app.myono.model.GymPlace;
import app.myono.model.PlanRace;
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
        return new AthleteEventView(UUID.randomUUID(), NewPlanForTests.TODAY.plusDays(daysAway), kind, title, null, sport, daysAway,
                null, null, null, false);
    }

    /** «Indietro» is the page before, with its answer: every page is an address of its own (28/12, from the testers). */
    @Test
    @DisplayName("tre pagine: perché, cosa e i giorni; ognuna ha la sua risposta quando si torna, e «Indietro» è quella prima")
    void threePagesAndTheirAnswers() {
        assertThat(plan.because("STRONGER")).isEqualTo("redirect:/piani/nuovo/discipline");
        ExtendedModelMap what = new ExtendedModelMap();
        assertThat(plan.sports(what)).isEqualTo("training/plan-sports");
        assertThat(what).containsEntry("backTo", "/piani/nuovo").containsEntry("backExact", true)
                .containsEntry("stepNumber", 2).containsEntry("stepCount", 3)
                .as("si parte da quelli del profilo").containsEntry("ticked", List.of(SportType.RUNNING, SportType.STRENGTH));
        assertThat(plan.training(List.of("RUNNING", "STRENGTH"), null, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/giorni");
        ExtendedModelMap days = new ExtendedModelMap();
        assertThat(plan.questions.days(Locale.ITALIAN, plan.session, days, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-days");
        assertThat(days).containsEntry("backTo", "/piani/nuovo/discipline").containsEntry("backExact", true)
                .containsEntry("stepNumber", 3).containsEntry("stepCount", 3);
        assertThat(days.get("chosenDays")).as("nessun giorno spuntato al posto suo (Luca, 25/11)").isEqualTo(List.of());

        assertThat(plan.on("MONDAY", "THURSDAY")).isEqualTo("redirect:/piani/proposta");
        ExtendedModelMap why = new ExtendedModelMap();
        plan.questions.why(null, null, Locale.ITALIAN, plan.session, why, new RedirectAttributesModelMap());
        assertThat(((PlanAnswers) why.get("answers")).reason()).as("la risposta di prima c'è ancora").isEqualTo(PlanReason.STRONGER);
        assertThat(why).as("alla prima pagina si torna da dove si era").containsEntry("backExact", false);
        ExtendedModelMap again = new ExtendedModelMap();
        plan.questions.days(Locale.ITALIAN, plan.session, again, new RedirectAttributesModelMap());
        assertThat(again.get("chosenDays")).isEqualTo(List.of("MONDAY", "THURSDAY"));
    }

    @Test
    @DisplayName("i giorni toccati sono quelli del piano, gli altri riposi; una casella che non è un giorno si ignora")
    void theDaysTappedAreThePlans() {
        plan.because("FIT");
        plan.on("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY", "PIZZA");
        PlanBookService.Request asked = plan.request();
        assertThat(asked.daysOff()).containsExactlyInAnyOrder(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY);
        assertThat(asked.daysPerWeek()).isEqualTo((short) 4);
        assertThat(asked.mix().column()).as("corsa e palestra del profilo, divise da Myono").isEqualTo("RUNNING:2,STRENGTH:2");
        assertThat(asked.weeks()).isEqualTo(12);
        assertThat(asked.gym().cards()).as("le schede le scrive Myono").isEmpty();
    }

    @Test
    @DisplayName("nessun giorno: la frase, e nessun piano; prima di «Perché ti alleni?» si torna a quella domanda")
    void withoutADayThereIsNoPlan() {
        plan.because("FIT");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of(), null, null, null, refused)).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(NewPlanForTests.flash(refused)).containsEntry("planError", "trainingPlan.error.noDays");
        verify(plan.proposals, never()).outcomeOf(any(), any());

        NewPlanForTests fresh = new NewPlanForTests();
        assertThat(fresh.questions.days(Locale.ITALIAN, fresh.session, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo");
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
    @DisplayName("la pagina dei giorni e quella degli sport hanno un'altra versione quando mostrano altri sport: le spunte tenute dal browser sono della gara")
    void theVersionFollowsTheSportsDrawn() {
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(SportType.STRENGTH, null, null)));
        plan.because("RACE");
        plan.questions.towards(null, "KM10", null, "3", null, plan.session, new RedirectAttributesModelMap());
        String race = versionDrawn();
        String raceSports = sportsVersion();
        assertThat(versionDrawn()).as("la stessa pagina, la stessa versione").isEqualTo(race);
        plan.because("FIT");
        String gym = versionDrawn();
        assertThat(gym).isNotEqualTo(race);
        assertThat(sportsVersion()).isNotEqualTo(raceSports).isEqualTo(sportsVersion());
        when(plan.users.getDisciplines(NewPlanForTests.ATHLETE)).thenReturn(java.util.stream.Stream.of(SportType.RUNNING, SportType.STRENGTH)
                .map(sport -> new app.myono.dto.AthleteDiscipline(sport, null, null)).toList());
        assertThat(versionDrawn()).as("uno sport aggiunto nel profilo si vede").isNotEqualTo(gym);
    }

    @Test
    @DisplayName("verso 10 km la corsa c'è già e resta, con la palestra o senza; una gara di trail è la sua, con le corse e la palestra")
    void theRacesOwnSportStays() {
        plan.because("RACE");
        plan.questions.towards(null, "KM10", null, "3", null, plan.session, new RedirectAttributesModelMap());
        ExtendedModelMap what = new ExtendedModelMap();
        plan.sports(what);
        assertThat(what).containsEntry("stepNumber", 3).containsEntry("stepCount", 4).containsEntry("backTo", "/piani/nuovo/gara")
                .containsEntry("ofTheRace", SportType.RUNNING).containsEntry("canWriteSport", false);
        assertThat(plan.on(List.of("MONDAY", "THURSDAY"), List.of(), null, null, new RedirectAttributesModelMap()))
                .as("la sua tessera è ferma e il browser non la manda").isEqualTo("redirect:/piani/proposta");
        assertThat(plan.request().discipline()).isEqualTo(SportType.RUNNING);
        assertThat(plan.request().mix().isMixed()).as("palestra tolta").isFalse();

        AthleteEventView trail = date(EventKind.RACE, "Trail del Conero", SportType.TRAIL, 90);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(trail.id()), any())).thenReturn(Optional.of(trail));
        plan.because("RACE");
        assertThat(tapped(trail.id().toString())).isEqualTo("redirect:/piani/nuovo/discipline");
        ExtendedModelMap itsOwn = new ExtendedModelMap();
        plan.sports(itsOwn);
        assertThat(itsOwn).containsEntry("ofTheRace", SportType.TRAIL)
                .containsEntry("sportChoices", List.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH));
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(plan.request().mix().column()).isEqualTo("TRAIL:1,STRENGTH:1");
    }

    /** The case the version was written for: «sabato sì» under the proposal, «Indietro», and the browser unticked the Saturday. */
    @Test
    @DisplayName("un giorno aggiunto con «Cambia», una scheda appena fatta o un'altra gara sono un'altra pagina: il browser non rimette le risposte di prima")
    void theVersionFollowsEveryAnswer() {
        plan.because("FIT");
        plan.on("MONDAY", "THURSDAY");
        String before = versionDrawn();
        plan.session.setAttribute(NewPlanController.ANSWERS, kept().then("sabato sì", PlanWishes.NONE,
                new PlanChange(Set.of(DayOfWeek.SATURDAY), null, null, null, null, null, false, null)));
        String saturday = versionDrawn();
        assertThat(saturday).as("i giorni").isNotEqualTo(before);
        plan.on(List.of("MONDAY", "THURSDAY", "SATURDAY"), null, null, List.of(UUID.randomUUID().toString()), new RedirectAttributesModelMap());
        assertThat(versionDrawn()).as("le schede").isNotEqualTo(saturday);

        plan.because("RACE");
        Set<String> races = new HashSet<>();
        races.add(raceVersion());
        for (List<String> said : List.of(List.of("KM10", "", "3", ""), List.of("HALF", "", "3", ""),
                List.of("OTHER", "Corsa dei tre laghi", "3", ""),
                List.of("OTHER", "Corsa di Natale", "3", ""), List.of("OTHER", "Corsa di Natale", "6", ""),
                List.of("OTHER", "Corsa di Natale", "giorno", "2027-04-11"), List.of("OTHER", "Corsa di Natale", "giorno", "2027-04-18"))) {
            plan.questions.towards(null, said.get(0), said.get(1), said.get(2), said.get(3), plan.session, new RedirectAttributesModelMap());
            assertThat(races.add(raceVersion())).as("un'altra versione per %s", said).isTrue();
        }
        assertThat(races.add(raceVersion())).as("la stessa pagina, la stessa versione").isFalse();
    }

    private String sportsVersion() {
        ExtendedModelMap model = new ExtendedModelMap();
        plan.sports(model);
        return (String) model.get("version");
    }

    private String raceVersion() {
        ExtendedModelMap model = new ExtendedModelMap();
        plan.questions.race(plan.session, model);
        return (String) model.get("version");
    }

    private String versionDrawn() {
        ExtendedModelMap model = new ExtendedModelMap();
        plan.questions.days(Locale.ITALIAN, plan.session, model, new RedirectAttributesModelMap());
        return (String) model.get("version");
    }

    @Test
    @DisplayName("quello che si scrive entra nella sessione tagliato alla sua misura, non come lo manda il browser")
    void whatIsKeptIsClipped() {
        plan.because("RACE");
        plan.questions.towards(null, "OTHER", "x".repeat(5000), "3", null, plan.session, new RedirectAttributesModelMap());
        assertThat(kept().raceName()).hasSize(TextLimits.EVENT_TITLE);
        plan.on(List.of("MONDAY"), List.of("OTHER"), "y".repeat(5000), null, new RedirectAttributesModelMap());
        assertThat(kept().sportName()).hasSize(TextLimits.TRAINING_PLAN_SPORT);
        List<String> many = java.util.stream.Stream.generate(() -> UUID.randomUUID().toString()).limit(500).toList();
        plan.on(List.of("MONDAY"), null, null, many, new RedirectAttributesModelMap());
        assertThat(kept().cards()).hasSize(PlanBookService.MOST_CARD_ROWS);
    }

    @Test
    @DisplayName("una gara: quale e fra quanto, poi i giorni; una maratona è il suo blocco, dai chilometri e dal passo del profilo")
    void aRaceIsAskedInBetween() {
        assertThat(plan.because("RACE")).isEqualTo("redirect:/piani/nuovo/gara");
        ExtendedModelMap page = new ExtendedModelMap();
        assertThat(plan.questions.race(plan.session, page)).isEqualTo("training/plan-race");
        assertThat(page).containsEntry("stepNumber", 2).containsEntry("stepCount", 4).containsEntry("backTo", "/piani/nuovo");

        assertThat(plan.questions.towards(null, "MARATHON", null, "3", null, plan.session, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo/giorni");
        ExtendedModelMap days = new ExtendedModelMap();
        plan.questions.days(Locale.ITALIAN, plan.session, days, new RedirectAttributesModelMap());
        assertThat(days).containsEntry("stepNumber", 4).as("una maratona ha il suo blocco: cosa allenare non si chiede")
                .containsEntry("backTo", "/piani/nuovo/gara");
        assertThat(plan.sports(new ExtendedModelMap())).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(plan.training(List.of("CROSSFIT"), null, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(kept().sports()).isEmpty();
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        PlanBookService.Request asked = plan.request();
        assertThat(asked.goal()).isEqualTo(RaceGoal.MARATHON);
        assertThat(asked.raceOn()).as("fra tre mesi, di domenica").isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(asked.raceOn().getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(asked.daysPerWeek()).isEqualTo((short) 3);
        assertThat(asked.baselineKm()).isPositive();
        assertThat(asked.pace()).isPositive();
    }

    /** What was typed is there again with its sentence: the rule of 28/12 for every step. */
    @Test
    @DisplayName("quello che manca alla gara si dice, con quello che era già scritto: quale, il nome, fra quanto, il giorno")
    void whatTheRaceLacksIsSaid() {
        plan.because("RACE");
        assertThat(refusalOf(null, null, "3", null)).isEqualTo("plan.race.error.which");
        assertThat(refusalOf("OTHER", "  ", "3", null)).isEqualTo("plan.race.error.name");
        assertThat(refusalOf("HALF", null, null, null)).isEqualTo("plan.race.error.when");
        assertThat(refusalOf("HALF", null, "giorno", null)).isEqualTo("plan.race.error.day");
        assertThat(refusalOf("HALF", null, "giorno", "2026-12-28")).as("oggi non è una gara da preparare").isEqualTo("plan.race.error.day");
        assertThat(refusalOf("HALF", null, "giorno", "2031-01-01")).isEqualTo("plan.race.error.day");
        assertThat(kept().race()).as("la gara toccata resta").isEqualTo(PlanRace.HALF);
        assertThat(refusalOf("HALF", null, "giorno", "2027-04-11")).isNull();
        assertThat(kept().raceOn()).isEqualTo(LocalDate.of(2027, 4, 11));
        assertThat(refusalOf("OTHER", "Corsa dei tre laghi", "6", null)).isNull();
        assertThat(kept().raceOn()).as("«Fra 6 mesi» prende il posto del giorno").isNull();
    }

    private String refusalOf(String race, String name, String when, String day) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        String to = plan.questions.towards(null, race, name, when, day, plan.session, redirect);
        Object why = NewPlanForTests.flash(redirect).get("planError");
        assertThat(to).isEqualTo(why != null ? "redirect:/piani/nuovo/gara" : "HALF".equals(race) ? "redirect:/piani/nuovo/giorni"
                : "redirect:/piani/nuovo/discipline");
        return (String) why;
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
        plan.questions.race(plan.session, page);
        assertThat(page.get("races")).as("le date che si preparano, non un rientro").isEqualTo(List.of(half));

        assertThat(tapped(half.id().toString())).isEqualTo("redirect:/piani/nuovo/giorni");
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().eventId()).isEqualTo(half.id());
        assertThat(plan.request().goal()).as("il nome la dice: una mezza").isEqualTo(RaceGoal.HALF_MARATHON);
        assertThat(plan.request().raceName()).as("è già segnata: non se ne segna un'altra").isNull();

        assertThat(tapped(back.id().toString())).isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(tapped(UUID.randomUUID().toString())).as("un id che non è suo").isEqualTo("redirect:/piani/nuovo/gara");
    }

    /** «Indietro» and another answer: without it the plan would end on the race of before, or a gym plan stay bound to it. */
    @Test
    @DisplayName("tornati indietro, un'altra gara o un'altra ragione lascia quella toccata prima; e una gara passata non si prepara più")
    void anotherAnswerLeavesTheRaceOfBefore() {
        AthleteEventView half = date(EventKind.RACE, "Mezza di Firenze", SportType.RUNNING, 90);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(half.id()), any())).thenReturn(Optional.of(half));
        plan.because("RACE");
        tapped(half.id().toString());
        plan.on("TUESDAY", "SUNDAY");
        assertThat(plan.request().eventId()).isEqualTo(half.id());
        plan.questions.towards(null, "OTHER", "Corsa dei tre laghi", "3", null, plan.session, new RedirectAttributesModelMap());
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
        assertThat(plan.questions.days(Locale.ITALIAN, plan.session, new ExtendedModelMap(), past)).isEqualTo("redirect:/piani/nuovo/gara");
        assertThat(NewPlanForTests.flash(past)).containsEntry("planError", "trainingPlan.error.event");
    }

    /** The marathon that started from 20 km a week and stopped at a long run of 13: the kilometres run never reached the plan. */
    @Test
    @DisplayName("i chilometri corsi e il posto dove si allena arrivano al piano senza chiederli")
    void whatIsKnownIsNotAsked() {
        when(plan.runs.weeklyKm(eq(NewPlanForTests.ATHLETE), any())).thenReturn(BigDecimal.valueOf(42));
        when(plan.users.trainingPlaceOf(NewPlanForTests.ATHLETE)).thenReturn(GymPlace.HOME_DUMBBELLS);
        plan.because("RACE");
        plan.questions.towards(null, "MARATHON", null, "6", null, plan.session, new RedirectAttributesModelMap());
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().baselineKm()).isEqualByComparingTo("42");
        plan.because("FIT");
        plan.on("TUESDAY", "THURSDAY", "SUNDAY");
        assertThat(plan.request().gym().asked().place()).isEqualTo(GymPlace.HOME_DUMBBELLS);
        assertThat(plan.request().baselineKm()).as("fuori da un blocco verso una gara i chilometri li ha il profilo").isNull();
    }

    private String tapped(String race) {
        return plan.questions.towards(race, null, null, null, null, plan.session, new RedirectAttributesModelMap());
    }

    @Test
    @DisplayName("da una data del calendario «perché» è già risposto: una gara, o un rientro; un id che non è suo no")
    void aDateOfTheCalendarAnswersTheFirst() {
        AthleteEventView healed = date(EventKind.SURGERY, "Operazione", SportType.RUNNING, 30);
        when(plan.events.view(eq(NewPlanForTests.ATHLETE), eq(healed.id()), any())).thenReturn(Optional.of(healed));
        assertThat(opened(healed.id().toString(), null)).isEqualTo("redirect:/piani/nuovo/discipline");
        assertThat(kept().reason()).isEqualTo(PlanReason.HEALED);
        assertThat(opened(UUID.randomUUID().toString(), null)).isEqualTo("training/plan-why");
    }

    private String opened(String event, List<String> cards) {
        return plan.questions.why(event, cards, Locale.ITALIAN, plan.session, new ExtendedModelMap(),
                new RedirectAttributesModelMap());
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
        assertThat(plan.request().gym().cards()).containsExactly(mine);
        plan.session.setAttribute(NewPlanController.ANSWERS, kept().then("giovedì no, sabato sì",
                new app.myono.dto.PlanWishes(java.util.Set.of(DayOfWeek.THURSDAY), java.util.Map.of(), java.util.Set.of()),
                new PlanChange(Set.of(DayOfWeek.SATURDAY), null, null, null, null, null, false, null)));
        opened(null, List.of(mine.toString()));
        assertThat(kept().days()).as("i giorni sono quelli del piano che si vedeva").containsExactly(DayOfWeek.MONDAY, DayOfWeek.SATURDAY);
    }

    @Test
    @DisplayName("un piano verso una gara è del Pro, detto al primo tocco; un altro blocco aperto si chiede sulla pagina dei giorni")
    void whatThePlanCannotTakeIsSaidWhereItIsAsked() {
        when(plan.features.allows(NewPlanForTests.ATHLETE, PlanFeatures.Feature.RACE_PLANS)).thenReturn(false);
        RedirectAttributesModelMap pro = new RedirectAttributesModelMap();
        assertThat(plan.questions.because("RACE", plan.session, pro)).isEqualTo("redirect:/piani/nuovo");
        assertThat(NewPlanForTests.flash(pro)).containsEntry("planError", "plan.feature.racePlans");

        plan.because("FIT");
        plan.answers(new PlanBookService.Outcome(null, null, new app.myono.dto.PlanCard(UUID.randomUUID(), "Maratona di Roma",
                List.of("race"), null, null, "28 set", "21 mar", true, true, false, false, 1, 25, List.of())));
        RedirectAttributesModelMap asks = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of("MONDAY"), null, null, null, asks)).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(NewPlanForTests.flash(asks)).containsKey("conflict");
        plan.questions.on(List.of("MONDAY"), null, "unisci", plan.session, new RedirectAttributesModelMap());
        assertThat(plan.request().choice()).isEqualTo(PlanBookService.Choice.MERGE);

        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.tooMany", null));
        RedirectAttributesModelMap full = new RedirectAttributesModelMap();
        assertThat(plan.on(List.of("MONDAY"), null, null, null, full)).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(NewPlanForTests.flash(full)).as("il tetto dice il suo numero").containsEntry("planErrorArg", PlanBookService.MOST_OPEN);
    }

    /** Every refusal the service can give, read from its source: a new one without a page would end on the days in silence. */
    @Test
    @DisplayName("ogni rifiuto del servizio dei piani ha la pagina della sua domanda")
    void everyRefusalHasItsPage() throws IOException {
        PlanAnswers race = PlanAnswers.none(NewPlanForTests.ATHLETE).because(PlanReason.RACE);
        PlanAnswers fit = PlanAnswers.none(NewPlanForTests.ATHLETE).because(PlanReason.FIT);
        assertThat(NewPlanController.pageOf("trainingPlan.error.purpose", race)).isEqualTo(NewPlanController.WHY);
        assertThat(NewPlanController.pageOf("plan.race.error.when", race)).isEqualTo(NewPlanController.RACE);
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
                            : aboutTheRace.contains(key) ? NewPlanController.RACE : NewPlanController.DAYS);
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
        plan.questions.towards(null, "KM10", null, "3", null, plan.session, new RedirectAttributesModelMap());
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING", "STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).isEmpty();
        plan.because("FIT");
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("CROSSFIT", "RUNNING", "STRENGTH"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).as("e CrossFit è ancora lì").isEmpty();
        plan.on(List.of("MONDAY", "THURSDAY"), List.of("RUNNING"), null, null, new RedirectAttributesModelMap());
        assertThat(kept().sports()).containsExactly(SportType.RUNNING);

        plan.because("RACE");
        plan.questions.towards(null, "KM10", null, "3", null, plan.session, new RedirectAttributesModelMap());
        plan.answers(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 0, 0, 0));
        RedirectAttributesModelMap close = new RedirectAttributesModelMap();
        plan.on(List.of("MONDAY"), null, null, null, close);
        assertThat(NewPlanForTests.flash(close)).containsEntry("planError", "plan.race.error.tooClose");
    }

    /** The first draft read {@code Locale.getDefault()}, the server's language: «MON, TUE, WED» on the Italian page (03/10). */
    @Test
    @DisplayName("i giorni sono nella lingua dell'atleta, sette tasti di una lettera")
    void theWeekdaysFollowTheRequest() {
        plan.because("FIT");
        ExtendedModelMap model = new ExtendedModelMap();
        plan.questions.days(Locale.ITALIAN, plan.session, model, new RedirectAttributesModelMap());
        @SuppressWarnings("unchecked")
        List<WeekdayChoice> days = (List<WeekdayChoice>) model.getAttribute("weekdays");
        assertThat(days).extracting(WeekdayChoice::letter).containsExactly("L", "M", "M", "G", "V", "S", "D");
        assertThat(days.get(0).name()).isEqualTo("lunedì");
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
