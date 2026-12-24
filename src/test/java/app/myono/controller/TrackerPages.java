package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TrainingHistoryService;
import app.myono.service.WorkoutSessionService;
import app.myono.view.TemplatePages;

/**
 * Il tracker reso davvero, per le prove dei suoi difetti (26/09): il controller vero con i servizi
 * finti, e la risposta - il nome di vista, il modello, il flash, gli header e lo stato - resa per
 * nome di vista come la rende il server a HTMX ({@link TemplatePages#view}).
 *
 * <p>Nel pacchetto del controller e non accanto a {@code GymPages}, per due cose che da fuori non si
 * vedono: {@code when}, che nella pagina vera mette {@code ThemeAdvice} e che il tracker legge nella
 * piega della data (critica del server al piano, E14), e le chiavi dei rifiuti, che il controller
 * tiene come costanti del pacchetto. Il servizio finto risponde a {@code saveExercise} con
 * {@code SAVED} se non gli si dice altro: un enum lasciato a Mockito sarebbe {@code null}, e una
 * prova che non lo istruisce proverebbe un caso che il servizio vero non dà mai.
 */
final class TrackerPages {

    static final UUID ATHLETE = UUID.randomUUID();

    final WorkoutSessionService sessions = mock(WorkoutSessionService.class);
    /** I giri dell'orologio: la carta «Dall'orologio», vuota se una prova non la istruisce. */
    final app.myono.service.WatchLaps watchLaps = mock(app.myono.service.WatchLaps.class);
    final app.myono.service.TrainingPlanService plans = mock(app.myono.service.TrainingPlanService.class);
    /** Le righe di activities: quella di una seduta finita, vuota se una prova non la istruisce. */
    final app.myono.service.ActivityService activities = mock(app.myono.service.ActivityService.class);
    /** Le serie di quella riga: nessuna, se una prova non la istruisce. */
    final app.myono.service.TelemetryQueryService telemetry = mock(app.myono.service.TelemetryQueryService.class);
    /** L'allenamento dei grafici (05/12): un finto, con un ActivityDetail finto se una prova lo accende. */
    final app.myono.service.ActivityQueryService activityQueries = mock(app.myono.service.ActivityQueryService.class,
            org.mockito.Mockito.RETURNS_DEEP_STUBS);
    final WorkoutSessionController controller;

    TrackerPages() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(WorkoutSessionService.ExerciseSave.SAVED);
        controller = new WorkoutSessionController(sessions, mock(TrainingHistoryService.class), current,
                watchLaps, plans, activities);
        controller.setTelemetry(telemetry);
        controller.setActivityQueries(activityQueries);
    }

    /** Questa seduta, per il servizio finto: quella che {@code find} restituisce. */
    TrackerPages with(WorkoutSessionView workout) {
        when(sessions.find(ATHLETE, workout.id())).thenReturn(Optional.of(workout));
        when(sessions.loadTrends(ATHLETE, workout.id())).thenReturn(Map.of());
        return this;
    }

    /** Una seduta sparita: eliminata da un'altra scheda, o dalla spazzata. */
    TrackerPages gone(UUID sessionId) {
        when(sessions.find(ATHLETE, sessionId)).thenReturn(Optional.empty());
        return this;
    }

    /** Quello che il controller ha risposto. */
    record Answer(String view, Map<String, Object> model, Map<String, Object> flash,
            MockHttpServletResponse response) {

        /** La risposta resa, per nome di vista, con il modello che il controller ha scritto. */
        String html() {
            Map<String, Object> page = new HashMap<>(model);
            page.put("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
            return TemplatePages.view(view, page);
        }

        /** La pagina intera che il browser rende dopo un redirect, con il flash nel modello. */
        String pageAfterRedirect(WorkoutSessionView workout) {
            Map<String, Object> page = new HashMap<>(flash);
            page.put("workout", workout);
            page.put("trends", Map.of());
            page.put("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
            return TemplatePages.main("session/index", page);
        }

        /** La pagina intera resa dal gestore che la apre: il suo {@code <main>}. */
        String page() {
            Map<String, Object> page = new HashMap<>(model);
            page.put("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
            return TemplatePages.main(view, page);
        }

        String header(String name) {
            return response.getHeader(name);
        }
    }

    /** La pagina della seduta, come la apre il browser ({@code GET /sessions/{id}}). */
    Answer open(UUID sessionId) {
        return answer((model, flash, response) -> controller.open(sessionId, null, null, null, model));
    }

    /** Il salvataggio di un esercizio: la spunta ({@code toggle}) o l'uscita da un campo. */
    Answer save(UUID sessionId, UUID exerciseId, UUID toggle, Map<String, String> fields, boolean htmx) {
        return answer((model, flash, response) -> controller.saveExercise(sessionId, exerciseId, toggle,
                null, null, null, null, null, fields, htmx ? "true" : null, model, flash, response));
    }

    /** «+ Aggiungi serie»: lo stesso modulo, con {@code addSet}. */
    Answer addSet(UUID sessionId, UUID exerciseId, boolean htmx) {
        return answer((model, flash, response) -> controller.saveExercise(sessionId, exerciseId, null,
                null, null, "1", null, null, Map.of("addSet", "1"), htmx ? "true" : null, model, flash, response));
    }

    /** «Copia serie precedente» (21/12): the same form, with {@code addSet=copy}. */
    Answer copySet(UUID sessionId, UUID exerciseId) {
        return answer((model, flash, response) -> controller.saveExercise(sessionId, exerciseId, null,
                null, null, "copy", null, null, Map.of("addSet", "copy"), "true", model, flash, response));
    }

    /** Una risposta alla sostituzione dell'ultima volta ({@code take}, {@code no}, {@code today}, {@code forever}). */
    Answer pastSwap(UUID sessionId, UUID exerciseId, String answer, String key) {
        return answer((model, flash, response) -> controller.pastSwap(sessionId, exerciseId, answer, key, "true", model,
                flash, response));
    }

    /** «Memorizza per prossime sedute», spuntata o tolta: il modulo la manda con {@code keepAsked}. */
    Answer keep(UUID sessionId, UUID exerciseId, boolean keep, boolean asked) {
        return answer((model, flash, response) -> controller.saveExercise(sessionId, exerciseId, null,
                null, null, null, keep ? "1" : null, asked ? "1" : null, Map.of(), "true", model, flash,
                response));
    }

    Answer note(UUID sessionId, UUID exerciseId, boolean htmx) {
        return answer((model, flash, response) -> controller.updateNote(sessionId, exerciseId, "Bene.", null, null,
                htmx ? "true" : null, model, flash, response));
    }

    Answer confirmRaise(UUID sessionId, UUID exerciseId, boolean htmx) {
        return answer((model, flash, response) -> controller.confirmRaise(sessionId, exerciseId,
                htmx ? "true" : null, model, flash, response));
    }

    Answer declineRaise(UUID sessionId, UUID exerciseId, boolean htmx) {
        return answer((model, flash, response) -> controller.declineRaise(sessionId, exerciseId,
                htmx ? "true" : null, model, flash, response));
    }

    Answer remove(UUID sessionId, UUID exerciseId, boolean htmx) {
        return answer((model, flash, response) -> controller.removeExercise(sessionId, exerciseId,
                htmx ? "true" : null, model, flash, response));
    }

    Answer add(UUID sessionId, boolean htmx) {
        return answer((model, flash, response) -> controller.addExercise(sessionId, null, null,
                htmx ? "true" : null, model, flash, response));
    }

    Answer legs(UUID sessionId, UUID exerciseId, String action, boolean htmx) {
        return answer((model, flash, response) -> controller.heavyLegs(sessionId, exerciseId, action,
                htmx ? "true" : null, model, flash, response));
    }

    /** «Sostituisci per oggi»: l'invio del foglio, con l'esercizio scelto o con {@code undo}. */
    Answer controllerSwap(UUID sessionId, UUID exerciseId, String catalogId, String undo, boolean htmx) {
        return answer((model, flash, response) -> controller.swapToday(sessionId, exerciseId, catalogId, undo,
                null, null, null, null, null, null, htmx ? "true" : null, model, flash, response));
    }

    /** «Sostituisci per oggi» con un nome scritto a mano (e l'id che il menu a tendina ha messo, se l'ha messo). */
    Answer controllerSwapNamed(UUID sessionId, UUID exerciseId, String name, String pickedId, boolean htmx) {
        return answer((model, flash, response) -> controller.swapToday(sessionId, exerciseId, null, null, name, pickedId,
                "4", "10", "40", "60", htmx ? "true" : null, model, flash, response));
    }

    /** Il modulo unico del foglio con le alternative (02/11): la scelta e il nome scritto partono insieme, anche vuoto. */
    Answer controllerSwapChosen(UUID sessionId, UUID exerciseId, String catalogId, String name, boolean htmx) {
        return answer((model, flash, response) -> controller.swapToday(sessionId, exerciseId, catalogId, null, name, "",
                "4", "10", "40", "60", htmx ? "true" : null, model, flash, response));
    }

    /** Il salvataggio di un blocco di una seduta a blocchi: i campi, la spunta, «+ Aggiungi ripetuta» (09/10). */
    Answer saveBlock(UUID sessionId, UUID blockId, UUID toggle, boolean addRep, Map<String, String> fields,
            boolean htmx) {
        return answer((model, flash, response) -> controller.saveBlock(sessionId, blockId, toggle,
                addRep ? "1" : null, fields, htmx ? "true" : null, model, flash, response));
    }

    /** «Trend tempi» di un blocco: il foglio per {@code #trend-slot}. */
    Answer blockTrend(UUID sessionId, UUID blockId) {
        return answer((model, flash, response) -> controller.blockTrend(sessionId, blockId, model));
    }

    Answer sessionNote(UUID sessionId, boolean htmx) {
        return answer((model, flash, response) -> controller.updateSessionNote(sessionId, "Bene.",
                htmx ? "true" : null, model, flash, response));
    }

    Answer moveTo(UUID sessionId, java.time.LocalDateTime at, boolean htmx) {
        return answer((model, flash, response) -> controller.moveSession(sessionId, at,
                htmx ? "true" : null, model, flash, response));
    }

    Answer duration(UUID sessionId, Integer minutes, boolean htmx) {
        return answer((model, flash, response) -> controller.stateDuration(sessionId, minutes,
                htmx ? "true" : null, model, flash, response));
    }

    /** Il riepilogo del coach, chiesto dalla pagina di una seduta appena finita (21/10). */
    Answer summary(UUID sessionId) {
        return answer((model, flash, response) -> controller.summary(sessionId, model, response));
    }

    Answer finish(UUID sessionId, boolean htmx) {
        return finish(sessionId, null, null, htmx);
    }

    /** «Termina», o una scelta del foglio «Fine allenamento» (14/11): {@code new}, {@code update}, {@code today}. */
    Answer finish(UUID sessionId, String keep, String name, boolean htmx) {
        return answer((model, flash, response) -> controller.finish(sessionId, keep, name,
                htmx ? "true" : null, model, flash, response));
    }

    /** La pagina della seduta con {@code ?fine}: il foglio «Fine allenamento» aperto, se la seduta ne ha uno. */
    Answer openToKeep(UUID sessionId) {
        return answer((model, flash, response) -> controller.open(sessionId, null, "", null, model));
    }

    /** «Palestra libera» in «Scegli la scheda». */
    Answer startFree() {
        return answer((model, flash, response) -> controller.startFree(flash));
    }

    private interface Call {
        String run(ExtendedModelMap model, RedirectAttributesModelMap flash,
                MockHttpServletResponse response);
    }

    private static Answer answer(Call call) {
        ExtendedModelMap model = new ExtendedModelMap();
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        MockHttpServletResponse response = new MockHttpServletResponse();
        String view = call.run(model, flash, response);
        return new Answer(view, new HashMap<>(model), new HashMap<>(flash.getFlashAttributes()),
                response);
    }

    // ---------- le sedute di prova ----------

    /** Una serie seminata dal piano: 8 × 62,5, 90 s. */
    static WorkoutSetLogView serie(boolean done) {
        return new WorkoutSetLogView(UUID.randomUUID(), "8", new BigDecimal("62.5"),
                (short) 90, "8", new BigDecimal("62.5"), (short) 90, done);
    }

    static WorkoutExerciseLogView esercizio(String name, int sets) {
        List<WorkoutSetLogView> rows = new ArrayList<>();
        for (int i = 0; i < sets; i++) {
            rows.add(serie(false));
        }
        return new WorkoutExerciseLogView(UUID.randomUUID(), name, null, false, null, false, rows);
    }

    /** Concluso dalla spunta dell'ultima serie (24/10; era «Concludi e salva esercizio»): le serie non si toccano più. */
    static WorkoutExerciseLogView concluso(WorkoutExerciseLogView open) {
        return new WorkoutExerciseLogView(open.id(), open.exerciseName(), open.note(),
                open.addedDuringSession(), open.coachRaiseStepKg(), open.coachRaisePending(), open.sets(), open.leftOut(),
                open.replacedFrom(), open.offersToKeep(), open.keepInPlan(), open.catalogId(), open.planExerciseId(),
                open.painEased(), true);
    }

    /** Tolto per oggi dalle gambe pesanti: la carta senza il modulo delle serie. */
    static WorkoutExerciseLogView toltoPerOggi(String name) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), name, null, false, null, false,
                List.of(), true, null);
    }

    /** Un esercizio aggiunto in palestra, con una serie vuota. */
    static WorkoutExerciseLogView aggiunto() {
        return new WorkoutExerciseLogView(UUID.randomUUID(), "Nuovo esercizio", null, true, null,
                false, List.of(new WorkoutSetLogView(UUID.randomUUID(), null, null, null,
                        null, null, null, false)));
    }

    /** The same exercise, done in a variant (V302). */
    static WorkoutExerciseLogView inVariante(WorkoutExerciseLogView open, String variant) {
        return new WorkoutExerciseLogView(open.id(), open.exerciseName(), open.note(), open.addedDuringSession(),
                open.coachRaiseStepKg(), open.coachRaisePending(), open.sets(), open.leftOut(), open.replacedFrom(),
                open.offersToKeep(), open.keepInPlan(), open.catalogId(), open.planExerciseId(), open.painEased(),
                open.concluded(), open.singleLimb(), open.noteKept(), variant);
    }

    /** In corso: tre esercizi, l'ultimo tolto per oggi. */
    static WorkoutSessionView inCorso() {
        return new WorkoutSessionView(UUID.randomUUID(), "Forza B — tirata",
                Instant.parse("2026-09-26T09:00:00Z"), null, null, null,
                List.of(esercizio("Squat", 3), esercizio("Rematore", 3), toltoPerOggi("Affondi")), null);
    }

    /** La stessa seduta, chiusa: da un'altra scheda del browser, o dalla spazzata. */
    static WorkoutSessionView chiusa(WorkoutSessionView open) {
        return new WorkoutSessionView(open.id(), open.planName(), open.startedAt(),
                Instant.parse("2026-09-26T10:00:00Z"), open.notes(), null, open.exercises(),
                open.statedMinutes());
    }

    /** Una serie con i suoi numeri, fatta o no. */
    static WorkoutSetLogView serie(String reps, String kg, boolean done) {
        BigDecimal load = kg == null ? null : new BigDecimal(kg);
        return new WorkoutSetLogView(UUID.randomUUID(), reps, load, (short) 90, reps, load,
                (short) 90, done);
    }

    static WorkoutExerciseLogView esercizio(String name, List<WorkoutSetLogView> sets) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), name, null, false, null, false, sets);
    }

    /**
     * In corso, per il disegno: il primo esercizio fatto tutto, il secondo con un carico cambiato
     * rispetto al piano (102,5 su 100), il terzo da fare, con 61,25: i due carichi che a 360 non
     * stavano interi nella scatola.
     */
    static WorkoutSessionView perIlDisegno() {
        WorkoutSetLogView changed = new WorkoutSetLogView(UUID.randomUUID(), "8",
                new BigDecimal("100"), (short) 90, "8", new BigDecimal("102.5"), (short) 90, false);
        return new WorkoutSessionView(UUID.randomUUID(), "Forza B — tirata",
                Instant.parse("2026-09-26T09:00:00Z"), null, null, null,
                List.of(esercizio("Squat", List.of(serie("8", "62.5", true), serie("8", "62.5", true),
                                serie("8", "62.5", true))),
                        esercizio("Panca piana", List.of(serie("8", "100", false), changed,
                                serie("8", "100", false))),
                        esercizio("Stacco rumeno", List.of(serie("8", "61.25", false),
                                serie("8", "61.25", false), serie("8", "61.25", false)))),
                null);
    }

    /** In corso, e niente da spuntare: la scheda svuotata, o solo un esercizio aggiunto senza serie. */
    static WorkoutSessionView senzaSerie() {
        return new WorkoutSessionView(UUID.randomUUID(), "Vuota",
                Instant.parse("2026-09-26T09:00:00Z"), null, null, null,
                List.of(esercizio("Nuovo esercizio", List.<WorkoutSetLogView>of())), null);
    }

    /**
     * Finita: quattro serie uguali fatte, un esercizio non fatto in mezzo, uno con una serie saltata,
     * uno aggiunto in palestra (la domanda di fine seduta), la nota e il riepilogo del coach.
     */
    static WorkoutSessionView finita() {
        WorkoutExerciseLogView croci = new WorkoutExerciseLogView(UUID.randomUUID(), "Croci ai cavi",
                null, true, null, false, List.of(serie("12", "15", true)));
        return new WorkoutSessionView(UUID.randomUUID(), "Forza A — spinta",
                Instant.parse("2026-09-23T18:30:00Z"), Instant.parse("2026-09-23T19:25:00Z"),
                "Seduta buona.", "<p>Squat su di 2,5 kg.</p>",
                List.of(esercizio("Squat", List.of(serie("8", "62.5", true), serie("8", "62.5", true),
                                serie("8", "62.5", true), serie("8", "62.5", true))),
                        esercizio("Panca piana", List.of(serie("8", "40", false))),
                        esercizio("Stacco rumeno", List.of(serie("8", "102.5", true),
                                serie("6", "110", false))),
                        croci),
                null);
    }
}
