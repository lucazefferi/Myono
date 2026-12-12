package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBrief;
import app.myono.model.GymFocus;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanFeatures;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.service.UserService;
import app.myono.util.RateLimiter;

/**
 * «Nuovo piano» a passi (30/11, Luca: «il form è troppo lungo e non è molto stile mobile», e «non ti permette di
 * specificare cosa vuoi dalla scheda, come invece fa il builder delle schede»). Il modulo manda gli stessi campi di prima
 * più tre cose nuove, e ognuna arriva dove serve: le tessere degli sport, le volte di uno sport solo, la scheda chiesta per
 * le palestre che Myono scrive, le tre domande di Davide. E un rifiuto riapre il passo che fa la sua domanda.
 */
class TheNewPlanStepsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final GymBuilder builder = mock(GymBuilder.class);
    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final UserService users = mock(UserService.class);
    private final PlanBookController controller;

    TheNewPlanStepsTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), builder,
                mock(app.myono.service.WeekAvailabilityService.class), null, null, users);
        when(programme.isAvailable()).thenReturn(true);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0));
    }

    /** Un piano per migliorare, con le tessere spuntate e i campi della mappa. */
    private RedirectAttributesModelMap send(List<String> tiles, String schede, Map<String, String> fields) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        Map<String, String> all = new HashMap<>(fields);
        controller.save("IMPROVE_SPORT", null, null, null, "settimane", "8", null, null, null, null, null, null,
                null, null, null, null, null, null, tiles, schede, null, null, null, null, all, Locale.ITALIAN, redirect);
        return redirect;
    }

    private PlanBookService.Request created() {
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        return request.getValue();
    }

    @Test
    @DisplayName("le tessere: la prima spuntata è la disciplina, le altre il mix, con le loro volte")
    void theFirstTileIsTheDiscipline() {
        send(List.of("STRENGTH", "RUNNING"), "nuove", Map.of("volte_STRENGTH", "3", "volte_RUNNING", "2"));

        PlanBookService.Request request = created();
        assertThat(request.discipline()).isEqualTo(SportType.STRENGTH);
        assertThat(request.mix().isMixed()).isTrue();
        assertThat(request.daysPerWeek()).as("la somma delle volte").isEqualTo((short) 5);
    }

    @Test
    @DisplayName("uno sport solo prende le volte della sua tessera; fuori da 1..7 il piano è rifiutato sul passo delle tessere")
    void aSingleSportTakesItsTimes() {
        send(List.of("RUNNING"), null, Map.of("volte_RUNNING", "4"));
        assertThat(created().daysPerWeek()).isEqualTo((short) 4);

        RedirectAttributesModelMap refused = send(List.of("RUNNING"), null, Map.of("volte_RUNNING", "9"));
        assertThat(refused.getFlashAttributes().get("planError")).isEqualTo("trainingPlan.error.times");
        assertThat(refused.getFlashAttributes().get("planStep")).isEqualTo(stepAsking("data-plan-tile-box"));
    }

    @Test
    @DisplayName("«Nuove»: la scheda chiesta (obiettivo, durata, divisione…) arriva a chi scrive le palestre del piano")
    void theAskedCardReachesTheWriter() {
        when(builder.writeForAPlan(eq(ATHLETE), anyInt(), anyList(), any())).thenReturn(List.of(UUID.randomUUID()));
        send(List.of("STRENGTH"), "nuove", Map.of("volte_STRENGTH", "3", "gymFocus", "strength", "gymMinutes", "45",
                "gymSplit", "coach_decides", "gymPlace", "full_gym",
                "gymPreferences", "niente stacchi"));

        ArgumentCaptor<GymBrief> asked = ArgumentCaptor.forClass(GymBrief.class);
        verify(builder).writeForAPlan(eq(ATHLETE), eq(3), eq(List.of()), asked.capture());
        GymBrief brief = asked.getValue();
        assertThat(brief.focus()).isEqualTo(GymFocus.STRENGTH);
        assertThat(brief.minutes()).isEqualTo(45);
        assertThat(brief.words()).isEqualTo("niente stacchi");
        assertThat(brief.daysByThePlan()).as("i giorni e le volte sono quelli del piano").isTrue();
        assertThat(brief.forThePlan(2).times()).as("una per palestra mancante").isEqualTo(2);
        assertThat(brief.forThePlan(2).oneCard()).as("«Una sola» resta nel builder").isFalse();
    }

    @Test
    @DisplayName("«Uso le mie»: le domande della scheda non partono, e le schede mancanti si scrivono come prima")
    void withMineNothingIsAsked() {
        UUID legs = UUID.randomUUID();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, null, null, "settimane", "8", null, null, null, null, null, null,
                null, null, null, null, null, null, List.of("STRENGTH"), "mie", List.of(legs.toString()), null, null, null,
                new HashMap<>(Map.of("volte_STRENGTH", "3", "gymFocus", "strength")), Locale.ITALIAN, redirect);

        assertThat(created().gym().asked()).isNull();
        verify(builder).writeForAPlan(ATHLETE, 2, List.of(legs), null);
    }

    @Test
    @DisplayName("le tre domande di Davide si salvano quando il modulo le manda, e solo allora")
    void theIntakeIsSavedOnlyWhenSent() {
        send(List.of("RUNNING"), null, Map.of("volte_RUNNING", "3"));
        verify(users, never()).saveIntake(any(), any());

        send(List.of("STRENGTH"), "nuove", Map.of("volte_STRENGTH", "3", "intent", "più forte", "limitations", "",
                "dietConditions", "", "noDietConditions", "on"));
        ArgumentCaptor<AthleteIntakeForm> intake = ArgumentCaptor.forClass(AthleteIntakeForm.class);
        verify(users).saveIntake(eq(ATHLETE), intake.capture());
        assertThat(intake.getValue().getIntent()).isEqualTo("più forte");
        assertThat(intake.getValue().isNoDietConditions()).isTrue();
    }

    /**
     * A refusal reopens the step that asks its question. Since 12/12 every question is a step of its own, so the numbers are
     * read from the page: the step around the field the refusal is about, never a number written twice.
     */
    @Test
    @DisplayName("un rifiuto riapre il passo della sua domanda, letto dalla pagina: lo scopo, la gara, gli sport, la durata, i giorni, le schede")
    void aRefusalOpensItsStep() throws IOException {
        assertThat(PlanBookController.stepOf("trainingPlan.error.purpose")).isEqualTo(stepAsking("name=\"scopo\""));
        assertThat(PlanBookController.stepOf(PlanFeatures.Feature.RACE_PLANS.messageKey()))
                .as("il Pro sta sotto lo scopo, non nella gara").isEqualTo(stepAsking("name=\"scopo\""));
        assertThat(PlanBookController.stepOf("trainingPlan.error.event")).isEqualTo(stepAsking("name=\"gara\""));
        assertThat(PlanBookController.stepOf("trainingPlan.error.raceDate")).isEqualTo(stepAsking("data-plan-race-new"));
        assertThat(PlanBookController.stepOf("trainingPlan.error.mix")).isEqualTo(stepAsking("data-plan-tile-box"));
        assertThat(PlanBookController.stepOf("trainingPlan.error.duration")).isEqualTo(stepAsking("data-plan-duration"));
        assertThat(PlanBookController.stepOf("trainingPlan.error.noDays")).isEqualTo(stepAsking("name=\"giorni\""));
        assertThat(PlanBookController.stepOf("trainingPlan.error.cards")).isEqualTo(stepAsking("data-plan-gym-mine"));
        assertThat(PlanBookController.stepOf("event.error.tooFast")).as("un tetto, non una domanda")
                .isEqualTo(PlanBookController.LAST_STEP);
        assertThat(PlanBookController.stepOf("qualcos'altro")).isEqualTo(PlanBookController.LAST_STEP);
        assertThat(PlanBookController.LAST_STEP).as("l'ultimo passo è il riepilogo").isEqualTo(stepAsking("data-plan-summary"));

        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(null, "trainingPlan.error.purpose", null));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save(null, null, null, null, "settimane", "8", null, null, null, null, null, null, null, null, null, null,
                null, null, List.of("RUNNING"), null, null, null, null, null, new HashMap<>(), Locale.ITALIAN, redirect);
        assertThat(redirect.getFlashAttributes().get("planStep")).as("il servizio rifiuta senza scopo: il passo 1").isEqualTo(1);
    }

    /** Uno sport solo, con «Giorni a settimana» come lo manda il modulo senza script (il 5 di partenza è sempre spuntato). */
    private RedirectAttributesModelMap sendAlone(String scopo, String tile, Short daysPerWeek, Map<String, String> fields,
            List<String> giorni) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save(scopo, null, null, null, "settimane", "8", null, null, null, null, null, null,
                daysPerWeek, null, null, null, null, null, List.of(tile), null, null, null, giorni, null,
                new HashMap<>(fields), Locale.ITALIAN, redirect);
        return redirect;
    }

    @Test
    @DisplayName("senza script il 5 di «Giorni a settimana» parte sempre: per uno sport solo vincono le volte della tessera")
    void theTileWinsOverTheDefaultDays() {
        sendAlone("IMPROVE_SPORT", "SWIMMING", (short) 5, Map.of("volte_SWIMMING", "3"), null);
        assertThat(created().daysPerWeek()).isEqualTo((short) 3);
    }

    @Test
    @DisplayName("«Un altro sport» prende le volte della sua tessera, volte_OTHER")
    void anotherSportTakesItsTimes() {
        sendAlone("IMPROVE_SPORT", "ALTRO", null, Map.of("volte_OTHER", "4", "sport", "Padel"), null);
        assertThat(created().daysPerWeek()).isEqualTo((short) 4);
    }

    @Test
    @DisplayName("un rifiuto rimette le volte di uno sport solo e le tre domande come scritte, e non salva le domande")
    void aRefusalGivesBackWhatWasTyped() {
        // Nessun giorno spuntato: il rifiuto «nessun giorno», prima di ogni altra cosa.
        RedirectAttributesModelMap refused = sendAlone("IMPROVE_SPORT", "RUNNING", null,
                Map.of("volte_RUNNING", "5", "intent", "una mezza sotto 1:40", "limitations", "", "dietConditions", ""),
                List.of(""));
        PlanBookController.PlanDraft draft = (PlanBookController.PlanDraft) refused.getFlashAttributes().get("draft");
        assertThat(refused.getFlashAttributes().get("planError")).isEqualTo("trainingPlan.error.noDays");
        assertThat(draft.timesOf("RUNNING")).as("non il 2 di partenza").isEqualTo("5");
        assertThat(((app.myono.dto.AthleteIntake) refused.getFlashAttributes().get("intake")).intent())
                .isEqualTo("una mezza sotto 1:40");
        verify(users, never()).saveIntake(any(), any());
    }

    @Test
    @DisplayName("verso una gara «durata» è il giorno della gara: si riapre «Che gara?», non le settimane")
    void aRaceDurationOpensTheRaceStep() {
        PlanBookController.PlanDraft race = PlanBookController.PlanDraft.fresh(app.myono.model.EventKind.RACE);
        assertThat(PlanBookController.stepOf("trainingPlan.error.duration", race)).isEqualTo(stepAsking("data-plan-race-new"));
        assertThat(PlanBookController.stepOf("trainingPlan.error.duration", null)).isEqualTo(stepAsking("data-plan-duration"));
    }

    /** The number of the step of «Nuovo piano» that holds the first {@code marker}: the last step opened before it. */
    private static int stepAsking(String marker) {
        String page;
        try {
            page = Files.readString(Path.of("src/main/resources/templates/training/plan-new.html"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        int at = page.indexOf(marker, page.indexOf("data-plan-steps"));
        assertThat(at).as("la pagina ha %s", marker).isPositive();
        var steps = Pattern.compile("data-plan-step=\"(\\d+)\"").matcher(page.substring(0, at));
        int step = 0;
        while (steps.find()) {
            step = Integer.parseInt(steps.group(1));
        }
        return step;
    }

    @Test
    @DisplayName("un rifiuto di un piano già proposto rimette le risposte della palestra: il modulo rifatto dalla scheda chiesta")
    void thePendingGymAnswersComeBack() {
        app.myono.dto.GymBriefForm typed = app.myono.dto.GymBriefForm.from(Map.of("gymFocus", "strength", "gymMinutes", "45",
                "gymSplit", "upper_lower", "gymPlace", "home_dumbbells",
                "gymPreferences", "sì trazioni"));
        app.myono.dto.GymBriefForm back = app.myono.dto.GymBriefForm.of(typed.readForAPlan());
        assertThat(back.readForAPlan()).as("le stesse scelte").isEqualTo(typed.readForAPlan());
        assertThat(back.getGymFocus()).isEqualTo("strength");
        assertThat(back.getGymMinutes()).isEqualTo("45");
        assertThat(app.myono.dto.GymBriefForm.of(null)).as("«Uso le mie»: niente da rimettere").isNull();
    }

    @Test
    @DisplayName("dalla creazione guidata con sei palestre la tessera porta sei, non il cinque del mix")
    void theGuidedBuilderKeepsItsTimes() {
        PlanBookController.PlanDraft draft = PlanBookController.PlanDraft.forTheCards(List.of(), 6);
        assertThat(draft.timesOf("STRENGTH")).isEqualTo("6");
        sendAlone("IMPROVE_SPORT", "STRENGTH", (short) 6, Map.of("volte_STRENGTH", draft.timesOf("STRENGTH")), null);
        assertThat(created().daysPerWeek()).isEqualTo((short) 6);
    }

    @Test
    @DisplayName("le risposte scritte tornano nella sessione tagliate alla loro misura, non come le manda il browser")
    void whatGoesInTheFlashIsClipped() {
        String long_ = "x".repeat(5000);
        RedirectAttributesModelMap refused = sendAlone("IMPROVE_SPORT", "STRENGTH", null,
                Map.of("volte_STRENGTH", "3", "intent", long_, "gymFocus", "strength", "gymPreferences", long_), List.of(""));
        assertThat(((app.myono.dto.AthleteIntake) refused.getFlashAttributes().get("intake")).intent())
                .hasSize(app.myono.dto.TextLimits.INTAKE_TEXT);
        assertThat(refused.getFlashAttributes().get("gymForm")).as("con «Uso le mie» la scheda non si chiede").isNull();
        RedirectAttributesModelMap asked = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, null, null, "settimane", "8", null, null, null, null, null, null, null, null,
                null, null, null, null, List.of("STRENGTH"), "nuove", null, null, List.of(""), null,
                new HashMap<>(Map.of("volte_STRENGTH", "3", "gymFocus", "strength", "gymPreferences", long_)),
                Locale.ITALIAN, asked);
        assertThat(((app.myono.dto.GymBriefForm) asked.getFlashAttributes().get("gymForm")).getGymPreferences())
                .hasSize(app.myono.dto.TextLimits.GYM_PREFERENCES);
    }

    /** Ogni rifiuto che la pagina può ricevere ha il suo passo scritto: una chiave nuova senza passo tornerebbe all'ultimo. */
    @Test
    @DisplayName("ogni rifiuto del controller e del servizio dei piani ha il suo passo nella tabella")
    void everyRefusalHasItsStep() throws IOException {
        // Il servizio rifiuta con le sue chiavi, tutte; il controller con refused(...) (la tabella è sua, e non conta).
        Pattern anyKey = Pattern.compile("\"((?:trainingPlan|event)\\.error\\.[a-zA-Z.]+)\"");
        Pattern refused = Pattern.compile("refused\\(\"([a-zA-Z.]+)\"");
        Set<String> refusals = Stream.concat(
                        anyKey.matcher(Files.readString(Path.of("src/main/java/app/myono/service/PlanBookService.java"),
                                StandardCharsets.UTF_8)).results(),
                        refused.matcher(Files.readString(Path.of("src/main/java/app/myono/controller/PlanBookController.java"),
                                StandardCharsets.UTF_8)).results())
                .map(found -> found.group(1))
                .collect(Collectors.toSet());
        refusals.add(PlanFeatures.Feature.RACE_PLANS.messageKey());

        assertThat(refusals).as("le chiavi trovate").contains("trainingPlan.error.purpose", "trainingPlan.error.cards");
        assertThat(PlanBookController.STEP_OF_A_REFUSAL.keySet()).containsAll(refusals);
        assertThat(PlanBookController.STEP_OF_A_REFUSAL.values()).allMatch(step -> step >= 1
                && step <= PlanBookController.LAST_STEP);
    }
}
