package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.DisciplineMix;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWishes;
import app.myono.model.GymPlace;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;
import app.myono.service.PlanNoteReader;

/**
 * «Cambia qualcosa: scrivilo o dillo», under the week (28/12). It was the box of «Nuovo piano» (05/11, Luca: <i>«la creazione del
 * piano le tiene in considerazione»</i>), and the only way to change something was to go back to the form (18/12: <i>«se clicco
 * "cambia qualcosa" torna all'inizio ma io volevo solo rifare le schede»</i>): now the words change the week in view, and what
 * was asked before stays.
 */
class TheAthletesWordsChangeThePlanTest {

    private final NewPlanForTests plan = new NewPlanForTests();
    private final GymDraft cards = GymDraft.of(List.of(new GymCard("Parte alta", null, null, List.of()),
            new GymCard("Gambe", null, null, List.of())));

    TheAthletesWordsChangeThePlanTest() {
        plan.writesCards(cards);
        plan.asked();
        plan.runTheJobs();
        plan.page(new ExtendedModelMap());
    }

    private void reads(PlanWishes wishes, PlanChange change, boolean left) {
        when(plan.reader.read(eq(NewPlanForTests.ATHLETE), any(), any())).thenReturn(new PlanNoteReader.Read(wishes, change, left, null));
    }

    private Map<String, Object> say(String words) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        plan.proposal.change(words, plan.session, redirect);
        return NewPlanForTests.flash(redirect);
    }

    private static PlanWishes off(DayOfWeek day) {
        return new PlanWishes(Set.of(day), Map.of(), Set.of());
    }

    @Test
    @DisplayName("«mercoledì no, la domenica sempre corsa»: letto con il piano davanti, la settimana si rifà, e la proposta dice cosa ha preso")
    void theWordsChangeTheWeek() {
        reads(new PlanWishes(Set.of(DayOfWeek.WEDNESDAY), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()),
                new PlanChange(Set.of(DayOfWeek.SUNDAY), null, null, null, null, null, false, null), false);
        assertThat(say("  il mercoledì non posso, la domenica sempre corsa ")).isEmpty();

        ArgumentCaptor<PlanNoteReader.Now> now = ArgumentCaptor.forClass(PlanNoteReader.Now.class);
        verify(plan.reader).read(eq(NewPlanForTests.ATHLETE), now.capture(), eq("il mercoledì non posso, la domenica sempre corsa"));
        assertThat(now.getValue().sports()).containsExactly(SportType.RUNNING, SportType.STRENGTH);
        assertThat(now.getValue().week()).as("«una corsa in meno» si conta da qui")
                .containsExactly(new DisciplineMix.Part(SportType.RUNNING, 2), new DisciplineMix.Part(SportType.STRENGTH, 2));
        assertThat(now.getValue().days()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
        assertThat(now.getValue().weeks()).isEqualTo(12);

        assertThat(plan.request().daysOff()).containsExactlyInAnyOrder(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.SATURDAY);
        assertThat(plan.request().daysPerWeek()).isEqualTo((short) 3);
        assertThat(plan.request().wishes().sports()).containsEntry(DayOfWeek.SUNDAY, SportType.RUNNING);

        plan.runTheJobs();
        ExtendedModelMap shown = new ExtendedModelMap();
        plan.page(shown);
        assertThat(shown.getAttribute("understood")).asList().extracting("key").containsExactly("trainingPlan.note.rule.on",
                "trainingPlan.note.rule.off", "trainingPlan.note.rule.sport");
        verify(plan.book, never()).create(any(), any());
    }

    /** The second change does not undo the first: the last word wins only where they disagree. */
    @Test
    @DisplayName("una seconda richiesta si aggiunge alla prima, e tornando ai giorni quelli toccati lì sono quelli che valgono")
    void aSecondChangeJoinsTheFirst() {
        reads(off(DayOfWeek.WEDNESDAY), PlanChange.NONE, false);
        say("mercoledì no");
        reads(PlanWishes.NONE, new PlanChange(null, null, null, 45, null, null, false, null), false);
        say("sedute più corte");
        assertThat(plan.request().daysOff()).contains(DayOfWeek.WEDNESDAY);
        assertThat(plan.request().gym().asked().minutes()).isEqualTo(45);

        ExtendedModelMap days = new ExtendedModelMap();
        plan.questions.days(java.util.Locale.ITALIAN, plan.session, days, new RedirectAttributesModelMap());
        assertThat(days.get("chosenDays")).as("«Indietro» trova i giorni del piano che si vede")
                .isEqualTo(List.of("MONDAY", "FRIDAY", "SUNDAY"));
        plan.on("MONDAY", "WEDNESDAY");
        assertThat(plan.request().daysOff()).as("toccato di nuovo, il mercoledì c'è").doesNotContain(DayOfWeek.WEDNESDAY);
        assertThat(plan.request().gym().asked().minutes()).as("le altre richieste restano").isEqualTo(45);
    }

    /** Luca, 18/12: «io volevo solo rifare le schede»: the ones in view are corrected, not designed again from nothing. */
    @Test
    @DisplayName("parole sulla palestra correggono le schede che si vedono; se la settimana ne vuole di più o di meno, si riscrivono")
    void theCardsInViewAreCorrected() {
        GymDraft again = GymDraft.of(List.of(new GymCard("Parte alta", null, null, List.of()), new GymCard("Stacco", null, null, List.of())));
        when(plan.gymBuilder.revise(eq(NewPlanForTests.ATHLETE), any(), eq(cards.cards()), eq("metti lo stacco"))).thenReturn(again);
        clearInvocations(plan.gymBuilder);
        reads(PlanWishes.NONE, new PlanChange(null, null, null, null, null, null, true, null), false);
        say("metti lo stacco");
        assertThat(plan.queued).as("un lavoro solo").hasSize(1);
        assertThat(plan.page(new ExtendedModelMap())).as("la proposta lo aspetta").isEqualTo("training/plan-proposal-wait");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.proposals).propose(any(), any(), eq(again), any());
        verify(plan.gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());

        reads(PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.STRENGTH, 3), null, null, null, true, null), false);
        say("tre palestre, con più petto");
        plan.runTheJobs();
        verify(plan.gymBuilder).draftForAPlan(eq(NewPlanForTests.ATHLETE), eq(3), any(), any());
    }

    @Test
    @DisplayName("parole che non parlano della palestra non riscrivono le schede, se restano quelle")
    void theCardsStayWhenTheyAreTheSame() {
        clearInvocations(plan.gymBuilder);
        reads(new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()), PlanChange.NONE, false);
        say("la domenica corro");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());
        verify(plan.gymBuilder, never()).revise(any(), any(), any(), any());
        verify(plan.proposals, org.mockito.Mockito.atLeast(2)).propose(any(), any(), eq(cards), any());
    }

    /** 16/12, Luca, with «alterna soglia e ripetute» dropped without a word: what is not understood is said. */
    @Test
    @DisplayName("quello che non si capisce si dice, con le parole ancora lì: non letto, non capito, una parte lasciata, o un piano impossibile")
    void nothingIsDroppedInSilence() {
        when(plan.reader.read(any(), any(), any())).thenReturn(new PlanNoteReader.Read(PlanWishes.NONE, PlanChange.NONE, false,
                "trainingPlan.note.unread"));
        assertThat(say("domenica corsa")).containsEntry("changeError", "trainingPlan.note.unread").containsEntry("changeWords", "domenica corsa");
        reads(PlanWishes.NONE, PlanChange.NONE, true);
        assertThat(say("corse più lunghe")).as("capito, e non si fa da qui").containsEntry("changeError", "plan.change.notHere");
        reads(PlanWishes.NONE, PlanChange.NONE, false);
        assertThat(say("boh")).containsEntry("changeError", "plan.change.notUnderstood");
        reads(new PlanWishes(Set.of(DayOfWeek.values()), Map.of(), Set.of()), PlanChange.NONE, false);
        assertThat(say("non posso mai")).containsEntry("changeError", "trainingPlan.error.noDays");
        reads(off(DayOfWeek.MONDAY), PlanChange.NONE, false);
        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.mix", null));
        assertThat(say("lunedì no")).containsEntry("changeError", "trainingPlan.error.mix");

        plan.answers(new PlanBookService.Outcome(NewPlanForTests.PLAN, null, null, 16, 0, 0));
        ExtendedModelMap same = new ExtendedModelMap();
        plan.page(same);
        assertThat(same.getAttribute("understood")).as("la settimana è rimasta quella").isEqualTo(List.<PlanNoteSaid>of());

        reads(off(DayOfWeek.MONDAY), PlanChange.NONE, true);
        say("lunedì no, e corse più lunghe");
        plan.runTheJobs();
        ExtendedModelMap left = new ExtendedModelMap();
        plan.page(left);
        assertThat(left.getAttribute("changeLeft")).as("detto dopo l'attesa, dove un flash non arriva").isEqualTo(true);
    }

    /** The review of 28/12: a tick over a week that had not changed. What a plan cannot take leaves the words, and is said. */
    @Test
    @DisplayName("verso una maratona o per il calcio le parole che quel piano non può tenere non diventano una spunta: si dice che restano fuori")
    void aTickIsAlwaysTrue() {
        PlanChange all = new PlanChange(null, 3, Map.of(SportType.RUNNING, 2), 30, 8, app.myono.model.GymPlace.BODYWEIGHT, true, 45);
        PlanWishes rules = new PlanWishes(Set.of(), Map.of(), Set.of(DayOfWeek.MONDAY), true, false, Map.of(),
                List.of(PlanWishes.HardRun.INTERVALS));
        plan.because("RACE");
        plan.questions.towards(null, "MARATHON", null, "6", null, plan.session, new RedirectAttributesModelMap());
        plan.on("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY");
        reads(rules, all, false);
        assertThat(say("tante cose")).isEmpty();
        assertThat(said()).as("una maratona conta da sé le sue sedute: tiene i giorni, quante in tutto e i chilometri")
                .containsExactlyInAnyOrder("total", "km", "easy");
        assertThat(plan.request().daysPerWeek()).isEqualTo((short) 3);
        assertThat(plan.request().baselineKm()).isEqualByComparingTo("45");
        assertThat(plan.request().weeks()).isNull();
        reads(PlanWishes.NONE, new PlanChange(null, null, null, null, 8, null, false, null), false);
        assertThat(say("fallo di 8 settimane")).containsEntry("changeError", "plan.change.notHere");

        plan.because("FIT");
        plan.on(List.of("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY"), List.of("OTHER"), "Calcio", null, new RedirectAttributesModelMap());
        reads(rules, new PlanChange(null, 1, Map.of(SportType.OTHER, 3), 30, 8, null, true, 45), false);
        say("tante cose");
        ArgumentCaptor<PlanNoteReader.Now> now = ArgumentCaptor.forClass(PlanNoteReader.Now.class);
        verify(plan.reader, org.mockito.Mockito.atLeastOnce()).read(any(), now.capture(), any());
        assertThat(now.getValue().sports()).as("la corsa e la palestra accanto le mette il piano").containsExactly(SportType.OTHER);
        assertThat(said()).containsExactlyInAnyOrder("times", "weeks");
        assertThat(plan.request().daysPerWeek()).isEqualTo((short) 3);
    }

    @Test
    @DisplayName("i numeri delle spunte sono quelli della settimana, e uno sport senza più posto si dice: nominarlo lo riporta")
    void theNumbersAreTheWeeks() {
        plan.on("MONDAY", "WEDNESDAY", "FRIDAY");
        reads(PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.RUNNING, 5), null, null, null, false, null), false);
        say("corri cinque volte");
        ExtendedModelMap page = page();
        assertThat(page.get("understood")).asList().extracting("number").containsExactly(3);
        assertThat(page.get("leftOut")).isEqualTo(List.of("sport.strength"));
        assertThat(page.get("fewerThanAsked")).as("una frase sola").isEqualTo(false);
        assertThat(page.get("sessionsAWeek")).isEqualTo((short) 3);

        reads(PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.STRENGTH, 2), null, null, null, false, null), false);
        say("due palestre");
        ArgumentCaptor<PlanNoteReader.Now> now = ArgumentCaptor.forClass(PlanNoteReader.Now.class);
        verify(plan.reader, org.mockito.Mockito.atLeastOnce()).read(any(), now.capture(), any());
        assertThat(now.getValue().sports()).as("la palestra si può nominare anche quando non c'è").contains(SportType.STRENGTH);
        assertThat(plan.request().mix().parts()).as("l'ultima parola vince").containsExactlyInAnyOrder(
                new DisciplineMix.Part(SportType.STRENGTH, 2), new DisciplineMix.Part(SportType.RUNNING, 1));
        assertThat(page().get("leftOut")).isEqualTo(List.of());

        reads(PlanWishes.NONE, new PlanChange(null, 6, null, null, null, null, false, null), false);
        say("sei allenamenti");
        page = page();
        assertThat(page.get("fewerThanAsked")).isEqualTo(true);
        assertThat(page.get("understood")).asList().extracting("number").contains(3).doesNotContain(6);

        reads(PlanWishes.NONE, new PlanChange(null, 1, null, null, null, null, false, null), false);
        say("un allenamento a settimana basta");
        assertThat(plan.request().daysPerWeek()).isEqualTo((short) 1);
        assertThat(plan.request().daysOff()).as("uno è uno: gli altri giorni restano liberi").hasSize(6).doesNotContain(DayOfWeek.FRIDAY);
    }

    @Test
    @DisplayName("un'altra ragione è un altro piano: le parole di prima non lo seguono; rimandare gli stessi giorni invece le tiene")
    void anotherReasonIsAnotherPlan() {
        reads(off(DayOfWeek.WEDNESDAY), new PlanChange(Set.of(DayOfWeek.SATURDAY), null, Map.of(SportType.RUNNING, 3), 45, 6, null, true, null), false);
        say("mercoledì no, sabato sì, tre corse, più corte, sei settimane, più petto");
        plan.on("MONDAY", "FRIDAY", "SATURDAY", "SUNDAY");
        assertThat(plan.request().mix().parts()).as("la pagina com'era: le tre corse restano").contains(new DisciplineMix.Part(SportType.RUNNING, 3));
        plan.on("MONDAY", "FRIDAY");
        assertThat(plan.request().mix().parts()).as("i giorni toccati di nuovo contano loro")
                .containsExactly(new DisciplineMix.Part(SportType.RUNNING, 1), new DisciplineMix.Part(SportType.STRENGTH, 1));
        assertThat(plan.request().weeks()).isEqualTo(6);

        plan.because("STRONGER");
        plan.on("MONDAY", "FRIDAY");
        assertThat(plan.request().weeks()).isEqualTo(12);
        assertThat(plan.request().gym().asked().minutes()).isNotEqualTo(45);
        assertThat(plan.request().gym().asked().words()).isNullOrEmpty();
    }

    @Test
    @DisplayName("dove le parole non cambiano niente non si paga la lettura: un piano unito a quello aperto, una gara tolta dal calendario")
    void nothingIsPaidForNothing() {
        app.myono.dto.AthleteEventView race = new app.myono.dto.AthleteEventView(java.util.UUID.randomUUID(),
                NewPlanForTests.TODAY.plusDays(60), app.myono.model.EventKind.RACE, "Maratonina di Prato", null, SportType.RUNNING, 60,
                null, null, null, false);
        when(plan.events.view(any(), eq(race.id()), any())).thenReturn(java.util.Optional.of(race));
        plan.questions.why(race.id().toString(), null, java.util.Locale.ITALIAN, plan.session, new ExtendedModelMap(),
                new RedirectAttributesModelMap());
        plan.on("MONDAY", "WEDNESDAY");
        assertThat(plan.request().goal()).as("«Maratonina» è una mezza").isEqualTo(app.myono.model.RaceGoal.HALF_MARATHON);
        when(plan.events.view(any(), eq(race.id()), any())).thenReturn(java.util.Optional.empty());
        assertThat(say("mercoledì no")).containsEntry("changeError", "trainingPlan.error.event");
        assertThat(plan.on("MONDAY")).as("e i giorni non si fermano su un errore").isNotNull();
        assertThat(plan.request().eventId()).as("la creazione la rifiuta da sé").isEqualTo(race.id());

        when(plan.events.view(any(), eq(race.id()), any())).thenReturn(java.util.Optional.of(race));
        plan.questions.on(List.of("MONDAY"), null, null, null, "unisci", plan.session, new RedirectAttributesModelMap());
        plan.runTheJobs();
        ExtendedModelMap joined = page();
        assertThat(joined.get("canChange")).isEqualTo(false);
        assertThat(joined.get("startKm")).as("i chilometri, i giorni e le regole sono del piano già aperto, non di queste risposte").isNull();
        assertThat(joined.get("daysUsed").toString()).isEqualTo("0");
        assertThat(joined.get("understood")).isEqualTo(List.of());
        assertThat(say("mercoledì no")).containsEntry("changeError", "plan.change.notHere");
        verify(plan.reader, never()).read(any(), any(), any());
    }

    /** Were the choice lost, every «Cambia» after «Sostituisci» would be refused: the question about the other plan comes back. */
    @Test
    @DisplayName("«Sostituisci», «Mettile lo stesso» e «Non metterle» restano anche dopo «Cambia qualcosa»")
    void theChoicesGivenOnTheWayStay() {
        plan.questions.on(List.of("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY"), null, null, null, "sostituisci", plan.session,
                new RedirectAttributesModelMap());
        reads(off(DayOfWeek.WEDNESDAY), PlanChange.NONE, false);
        assertThat(say("mercoledì no")).isEmpty();
        assertThat(plan.request().daysOff()).as("la settimana è un'altra").contains(DayOfWeek.WEDNESDAY);
        assertThat(plan.request().choice()).isEqualTo(PlanBookService.Choice.REPLACE);
        assertThat(plan.request().besideOthers()).as("chi non ha scelto niente non ha scelto").isFalse();

        for (String choice : List.of("true", "senza-dure")) {
            plan.proposal.beside(choice, plan.session, new RedirectAttributesModelMap());
            assertThat(say("mercoledì no")).isEmpty();
            assertThat(plan.request().besideOthers()).as(choice).isTrue();
            assertThat(plan.request().hardBesideOk()).as(choice).isEqualTo("true".equals(choice));
        }
    }

    @Test
    @DisplayName("le schede che non si sono potute scrivere si riscrivono al cambio dopo, anche se il cambio non parla di palestra")
    void theCardsThatFailedAreWrittenAgain() {
        plan.writesCards(GymDraft.problem("plan.write.error.unavailable"));
        reads(PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.STRENGTH, 3), null, null, null, false, null), false);
        say("tre palestre");
        page();
        plan.writesCards(cards);
        clearInvocations(plan.proposals);
        reads(new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()), PlanChange.NONE, false);
        say("la domenica corro");
        page();
        verify(plan.proposals).propose(any(), any(), eq(cards), any());
    }

    @Test
    @DisplayName("le parole sulle schede hanno la loro spunta: i minuti, dove, cosa c'è dentro, e la partenza dalla prossima settimana")
    void theWordsOnTheCardsAreTicked() {
        reads(new PlanWishes(Set.of(), Map.of(), Set.of(), false, true),
                new PlanChange(null, null, null, 45, null, GymPlace.BODYWEIGHT, true, null), false);
        say("dalla prossima settimana, 45 minuti a corpo libero, con più dorso");
        assertThat(said()).containsExactlyInAnyOrder("minutes", "place", "gym", "nextWeek");
        assertThat(page().get("understood")).asList().extracting("sportKey").contains("gym.place.bodyweight");
    }

    /** «Uso 4 giorni su 5» counts the days added too; it was said beside a week emptied by another workout. */
    @Test
    @DisplayName("i giorni che usa contano quelli aggiunti; con sedute saltate per altri allenamenti la frase dei giorni e quella delle volte non ci sono")
    void theDaysUsedAreTheOnesOfTheWeek() {
        reads(PlanWishes.NONE, new PlanChange(Set.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY), 7, null, null, null, null,
                false, null), false);
        say("tutti i giorni");
        ExtendedModelMap whole = page();
        assertThat(whole.get("daysUsed")).as("un giorno di riposo resta").isEqualTo(6L);
        assertThat(whole.get("daysGiven")).isEqualTo(7);
        assertThat(whole.get("fewerThanAsked")).isEqualTo(true);
        plan.answers(new PlanBookService.Outcome(NewPlanForTests.PLAN, null, null, 14, 2, 0));
        ExtendedModelMap busy = page();
        assertThat(busy.get("daysUsed").toString()).isEqualTo("0");
        assertThat(busy.get("fewerThanAsked")).isEqualTo(false);
    }

    @Test
    @DisplayName("«parto da 20 km a settimana» si dice per il blocco di una gara, e non più quando i chilometri li ha detti lui")
    void theKilometresItStartsFrom() {
        assertThat(page().get("startKm")).as("senza una gara non c'è un blocco").isNull();
        plan.because("RACE");
        plan.questions.towards(null, "MARATHON", null, "6", null, plan.session, new RedirectAttributesModelMap());
        plan.on("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY");
        assertThat(page().get("startKm")).asInstanceOf(InstanceOfAssertFactories.BIG_DECIMAL).isPositive()
                .isEqualByComparingTo(plan.request().baselineKm());
        reads(PlanWishes.NONE, new PlanChange(null, null, null, null, null, null, false, 40), false);
        say("corro già 40 km");
        assertThat(page().get("startKm")).isNull();
        assertThat(said()).containsExactly("km");
    }

    private ExtendedModelMap page() {
        plan.runTheJobs();
        ExtendedModelMap page = new ExtendedModelMap();
        plan.page(page);
        return page;
    }

    private List<String> said() {
        List<?> rules = (List<?>) page().get("understood");
        return rules.stream().map(one -> ((PlanNoteSaid) one).key().replace("trainingPlan.note.rule.", "")).toList();
    }

    @Test
    @DisplayName("senza parole niente lettura, e senza una proposta si torna alla prima domanda")
    void noWordsNoCall() {
        assertThat(say("   ")).isEmpty();
        verify(plan.reader, never()).read(any(), any(), any());
        NewPlanForTests nobody = new NewPlanForTests();
        assertThat(nobody.proposal.change("lunedì no", nobody.session, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo");
    }
}
