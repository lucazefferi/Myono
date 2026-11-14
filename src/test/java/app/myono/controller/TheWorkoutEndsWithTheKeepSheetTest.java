package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.KeepOffer;
import app.myono.dto.RunningWorkout;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutStart;
import app.myono.model.SportType;
import app.myono.model.WorkoutExerciseLog.SetFigures;
import app.myono.service.TrainingPlanService;
import app.myono.service.WorkoutSessionService;
import app.myono.view.TemplatePages;

/**
 * <b>«Termina» porta al foglio «Fine allenamento» quando la seduta può diventare una scheda</b> (14/11, mock m3 approvato
 * da Luca): una «Palestra libera» («Vuoi tenerla come scheda?») o una scheda cambiata in palestra («Hai cambiato
 * «Giorno 1»»). Senza script e con lo script, e la scelta - una scheda nuova, aggiornare quella di partenza, solo per oggi -
 * arriva con lo stesso «Termina».
 *
 * <p>Quello che si rompe senza rumore: «Termina» che chiude la seduta libera senza chiedere (il tester avrebbe dovuto
 * ricreare la scheda a mano), un {@code redirect:} a htmx, «Aggiorna» che riscrive la scheda per un'altra strada da quelle
 * che c'erano, e la conferma della casa sopra al foglio, che è già la domanda.
 */
class TheWorkoutEndsWithTheKeepSheetTest {

    private final TrackerPages pages = new TrackerPages();

    private static WorkoutSessionView libera(UUID id) {
        WorkoutExerciseLogView bench = new WorkoutExerciseLogView(UUID.randomUUID(), "Panca piana", null, true, null,
                false, List.of(TrackerPages.serie("8", "40", true), TrackerPages.serie("8", "40", false)));
        return new WorkoutSessionView(id, "Palestra libera", Instant.now().minusSeconds(1800), null, null, null,
                List.of(bench), null, SportType.STRENGTH, List.of(), null, false, true);
    }

    private static KeepOffer offertaLibera(WorkoutSessionView workout) {
        return new KeepOffer(true, "Palestra libera", List.of(new KeepOffer.Kept(workout.exercises().get(0).id(),
                "Panca piana", null, List.of(new SetFigures("8", new BigDecimal("40"), (short) 90))),
                new KeepOffer.Kept(UUID.randomUUID(), "Crunch", null, List.of(new SetFigures("20", null, (short) 45),
                        new SetFigures("20", null, (short) 45)))), List.of(), List.of(), "Panca piana + Crunch");
    }

    private static KeepOffer offertaCambiata() {
        return new KeepOffer(false, "Giorno 1", List.of(new KeepOffer.Kept(UUID.randomUUID(), "Crunch", null,
                List.of(new SetFigures("20", null, (short) 45)))), List.of("Crunch"),
                List.of(new KeepOffer.Replaced("Panca inclinata", "Panca piana")), "Giorno 1 + Crunch");
    }

    private WorkoutSessionView with(WorkoutSessionView workout, KeepOffer offer) {
        pages.with(workout);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.ofNullable(offer));
        return workout;
    }

    @Test
    @DisplayName("«Termina» su una seduta che può diventare una scheda non la chiude: porta al foglio, con e senza script")
    void finishAsksFirst() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), offertaLibera(libera(UUID.randomUUID())));

        TrackerPages.Answer htmx = pages.finish(workout.id(), true);
        assertThat(htmx.view()).isNull();
        assertThat(htmx.header("HX-Redirect")).isEqualTo("/sessions/" + workout.id() + "?fine#session-keep");
        assertThat(htmx.response().getStatus()).isEqualTo(204);

        TrackerPages.Answer plain = pages.finish(workout.id(), false);
        assertThat(plain.view()).isEqualTo("redirect:/sessions/" + workout.id() + "?fine#session-keep");
        verify(pages.sessions, never()).finish(any(), any());
        verify(pages.plans, never()).createFromWorkout(any(), any(), any());
    }

    @Test
    @DisplayName("una scheda com'era: «Termina» chiude come sempre, e chiede di confermare")
    void anUnchangedScheduleFinishesAsBefore() {
        WorkoutSessionView workout = with(TrackerPages.inCorso(), null);
        when(pages.sessions.finish(TrackerPages.ATHLETE, workout.id())).thenReturn(true);

        pages.finish(workout.id(), true);
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id());

        String head = TemplatePages.element(pages.open(workout.id()).page(), "id=\"session-finish\"");
        assertThat(head).contains("data-confirm=");
        assertThat(pages.openToKeep(workout.id()).page()).as("?fine senza un foglio da aprire")
                .doesNotContain("id=\"session-keep\"");
    }

    @Test
    @DisplayName("?fine: il foglio arriva aperto, dice cosa tiene, e la X torna alla seduta; «Termina» senza conferma")
    void theFreeSheetArrivesOpen() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.of(offertaLibera(workout)));

        String page = pages.openToKeep(workout.id()).page();
        String sheet = TemplatePages.element(page, "id=\"session-keep\"");

        assertThat(sheet).startsWith("<dialog").containsPattern("\\sopen[\\s=>]").contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"fine\"").contains("checkin-dialog")
                .contains("Fine allenamento").contains("Vuoi tenerla come scheda?")
                .contains("Panca piana e Crunch, 3 serie. Salvata, la trovi in «Le tue schede»")
                .contains("Nome della scheda").contains("value=\"Panca piana + Crunch\"").contains("name=\"name\"")
                .contains("maxlength=\"120\"")
                .contains("name=\"keep\" value=\"new\"").contains("Salva come scheda")
                .contains("name=\"keep\" value=\"today\"").contains("No, solo oggi")
                .doesNotContain("value=\"update\"")
                .contains("href=\"/sessions/" + workout.id() + "\"").contains("data-sheet-close")
                .contains("hx-post=\"/sessions/" + workout.id() + "/finish\"").contains("hx-target=\"#workout-tracker\"");
        assertThat(TemplatePages.element(page, "id=\"session-finish\"")).as("il foglio è già la domanda")
                .doesNotContain("data-confirm=");
        assertThat(pages.open(workout.id()).page()).as("senza ?fine il foglio non c'è")
                .doesNotContain("id=\"session-keep\"");
    }

    @Test
    @DisplayName("una scheda cambiata: «Hai cambiato», cosa è cambiato, e i tre comandi")
    void theChangedSheet() {
        WorkoutSessionView workout = with(TrackerPages.inCorso(), offertaCambiata());

        String sheet = TemplatePages.element(pages.openToKeep(workout.id()).page(), "id=\"session-keep\"");

        assertThat(sheet).contains("Hai cambiato «Giorno 1»")
                .contains("Oggi hai aggiunto Crunch e fatto Panca inclinata al posto di Panca piana. "
                        + "«Giorno 1» resta com&#39;era, se non scegli di aggiornarla.")
                .contains("Nome della scheda nuova").contains("value=\"Giorno 1 + Crunch\"")
                .contains("Salva come scheda nuova").contains("name=\"keep\" value=\"update\"")
                .contains("Aggiorna «Giorno 1»").contains("Solo per oggi");
    }

    @Test
    @DisplayName("«Salva come scheda»: la scheda nuova, la seduta libera che ne diventa la prima, poi «Termina»")
    void saveAsANewPlan() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);
        KeepOffer offer = offertaLibera(workout);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.of(offer));
        UUID planId = UUID.randomUUID();
        Map<UUID, UUID> lines = Map.of(offer.exercises().get(0).exerciseLogId(), UUID.randomUUID());
        when(pages.plans.createFromWorkout(TrackerPages.ATHLETE, "Petto e addome", offer.exercises()))
                .thenReturn(Optional.of(new TrainingPlanService.FromWorkout(planId, "Petto e addome", lines)));
        when(pages.sessions.finish(TrackerPages.ATHLETE, workout.id())).thenReturn(true);
        when(pages.sessions.becomesThePlan(TrackerPages.ATHLETE, workout.id(), planId, "Petto e addome", lines))
                .thenReturn(true);

        TrackerPages.Answer answer = pages.finish(workout.id(), "new", "Petto e addome", true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: tracker");
        verify(pages.sessions).becomesThePlan(TrackerPages.ATHLETE, workout.id(), planId, "Petto e addome", lines);
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id());
        verify(pages.plans, never()).delete(any(), any());

        pages.finish(workout.id(), "new", "  ", true);
        verify(pages.plans).createFromWorkout(TrackerPages.ATHLETE, "Panca piana + Crunch", offer.exercises());
    }

    @Test
    @DisplayName("un secondo invio di «Salva come scheda» trova la seduta già adottata: la scheda in più se ne va")
    void aSecondSaveLeavesNoOrphan() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.of(offertaLibera(workout)));
        UUID orphan = UUID.randomUUID();
        when(pages.plans.createFromWorkout(any(), any(), any()))
                .thenReturn(Optional.of(new TrainingPlanService.FromWorkout(orphan, "Petto", Map.of())));
        when(pages.sessions.becomesThePlan(any(), any(), any(), any(), any())).thenReturn(false);

        pages.finish(workout.id(), "new", "Petto", false);

        verify(pages.plans).delete(TrackerPages.ATHLETE, orphan);
    }

    @Test
    @DisplayName("una scheda cambiata: «Salva come scheda nuova» la lascia com'era, «Solo per oggi» toglie «Memorizza»")
    void theOriginalStaysAsItWas() {
        WorkoutSessionView workout = with(TrackerPages.inCorso(), offertaCambiata());
        when(pages.plans.createFromWorkout(any(), any(), any())).thenReturn(Optional.of(
                new TrainingPlanService.FromWorkout(UUID.randomUUID(), "Giorno 1 + Crunch", Map.of())));

        pages.finish(workout.id(), "new", "Giorno 1 + Crunch", true);
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id(), false);
        verify(pages.sessions, never()).finish(TrackerPages.ATHLETE, workout.id());
        verify(pages.sessions, never()).becomesThePlan(any(), any(), any(), any(), any());
        verify(pages.sessions, never()).onlyForToday(any(), any());

        pages.finish(workout.id(), "today", null, true);
        verify(pages.sessions).onlyForToday(TrackerPages.ATHLETE, workout.id());
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id());
    }

    @Test
    @DisplayName("al tetto delle schede non si scrive niente, la seduta resta aperta, e la frase lo dice")
    void aFullLibraryKeepsTheWorkoutOpen() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.of(offertaLibera(workout)));
        when(pages.plans.createFromWorkout(any(), any(), any())).thenReturn(Optional.empty());

        TrackerPages.Answer htmx = pages.finish(workout.id(), "new", "Petto", true);
        assertThat(htmx.model()).containsEntry("gymError", WorkoutSessionController.KEEP_FULL);
        assertThat(htmx.html()).contains("Hai già tutte le schede che puoi tenere");
        TrackerPages.Answer plain = pages.finish(workout.id(), "new", "Petto", false);
        assertThat(plain.view()).isEqualTo("redirect:/sessions/" + workout.id());
        assertThat(plain.flash()).containsEntry("gymError", WorkoutSessionController.KEEP_FULL);
        verify(pages.sessions, never()).finish(any(), any());
        verify(pages.sessions, never()).becomesThePlan(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("«Aggiorna»: «Memorizza» e «per sempre nella scheda», le strade di prima, e poi «Termina»")
    void updateTheSchedule() {
        WorkoutSessionView workout = with(TrackerPages.inCorso(), offertaCambiata());
        UUID row = UUID.randomUUID();
        WorkoutSessionService.ForGood good = new WorkoutSessionService.ForGood(UUID.randomUUID(), UUID.randomUUID(),
                "Panca inclinata", "panca-inclinata");
        when(pages.sessions.keepChangesInThePlan(TrackerPages.ATHLETE, workout.id()))
                .thenReturn(List.of(new WorkoutSessionService.PlanChange(row, good)));
        when(pages.plans.replaceForGood(eq(TrackerPages.ATHLETE), eq(good.planId()), eq(good.planExerciseId()),
                eq("Panca inclinata"), eq("panca-inclinata"), anyString())).thenReturn(true);

        pages.finish(workout.id(), "update", null, true);

        verify(pages.sessions).keptInThePlan(TrackerPages.ATHLETE, workout.id(), row);
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id());
        verify(pages.plans, never()).createFromWorkout(any(), any(), any());
    }

    @Test
    @DisplayName("«Solo per oggi» chiude e basta; «Aggiorna» su una seduta libera non ha una scheda, e torna al foglio")
    void todayAndAForgedUpdate() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);
        when(pages.sessions.keepOffer(TrackerPages.ATHLETE, workout.id())).thenReturn(Optional.of(offertaLibera(workout)));

        TrackerPages.Answer forged = pages.finish(workout.id(), "update", null, true);
        assertThat(forged.header("HX-Redirect")).endsWith("?fine#session-keep");
        verify(pages.sessions, never()).keepChangesInThePlan(any(), any());
        verify(pages.sessions, never()).finish(any(), any());

        pages.finish(workout.id(), "today", null, true);
        verify(pages.sessions).finish(TrackerPages.ATHLETE, workout.id());
        verify(pages.plans, never()).createFromWorkout(any(), any(), any());
    }

    @Test
    @DisplayName("una seduta libera: la frase sotto «Aggiungi un esercizio», e niente «Memorizza per prossime sedute»")
    void aFreeTrackerSaysWhatHappensAtTheEnd() {
        WorkoutSessionView workout = with(libera(UUID.randomUUID()), null);

        String page = pages.open(workout.id()).page();

        assertThat(page).contains("Palestra libera")
                .contains("Cerca l&#39;esercizio nel catalogo o scrivi il nome: le serie si scrivono come in una scheda. "
                        + "Alla fine ti chiedo se tenerla come scheda.")
                .doesNotContain("Memorizza per prossime sedute").doesNotContain("name=\"keepAsked\"")
                .as("ogni esercizio è aggiunto: il segno non distingue niente").doesNotContain("class=\"badge-added\"");
    }

    @Test
    @DisplayName("«Palestra libera» apre il tracker; con un allenamento aperto torna alla palestra di «Scegli la scheda»")
    void startingAFreeGym() {
        UUID started = UUID.randomUUID();
        when(pages.sessions.startFree(eq(TrackerPages.ATHLETE), any())).thenReturn(WorkoutStart.started(started));
        assertThat(pages.startFree().view()).isEqualTo("redirect:/sessions/" + started);

        RunningWorkout open = new RunningWorkout(UUID.randomUUID(), "Giorno 1", Instant.now(), true);
        when(pages.sessions.startFree(eq(TrackerPages.ATHLETE), any())).thenReturn(WorkoutStart.blockedBy(open));
        TrackerPages.Answer blocked = pages.startFree();
        assertThat(blocked.view()).isEqualTo("redirect:/allenamento?sport=STRENGTH");
        assertThat(blocked.flash()).containsEntry("workoutAlreadyRunning", open);
    }
}
