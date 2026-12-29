package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import app.myono.TestJson;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlannedSessionForm;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.ProposalCard;
import app.myono.model.AppSection;
import app.myono.model.BodyArea;
import app.myono.model.EventKind;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionEaseRepository.ForPain;
import tools.jackson.databind.ObjectMapper;

/**
 * La carta di una proposta in chat (16/11, Luca, con la vetrina: «le sedute che sposta e che modifica [...] E sempre con un
 * rimando link alla sezione apposita»): le righe le scrive Java dai passi salvati e dalle sedute di adesso, e prende il posto
 * del primo paragrafo del riepilogo nel fumetto. Il disegno resta da guardare nel banco (skill controllo-ui); qui i valori.
 */
class AProposalIsACardTest {

    private static final Locale IT = Locale.forLanguageTag("it");
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 16);

    private final UUID athlete = UUID.randomUUID();
    private final UUID quality = UUID.randomUUID();
    private final UUID swim = UUID.randomUUID();
    private final UUID longRun = UUID.randomUUID();
    private final UUID sunday = UUID.randomUUID();
    private final ObjectMapper json = TestJson.mapper();
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final CoachReplyRenderer renderer = new CoachReplyRenderer();

    @SuppressWarnings("unchecked")
    private final ProposalCards cards = cards((ObjectProvider<AdaptedWeekService>) mock(ObjectProvider.class));

    private ProposalCards cards(ObjectProvider<AdaptedWeekService> weeks) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(MONDAY);
        when(planned.plannedBetween(eq(athlete), any(), any())).thenReturn(List.of(
                session(quality, SportType.RUNNING, SessionKind.QUALITY, MONDAY, "9.5"),
                session(swim, SportType.SWIMMING, SessionKind.QUALITY, MONDAY.plusDays(3), "1.5"),
                session(longRun, SportType.RUNNING, SessionKind.LONG_RUN, MONDAY.plusDays(4), "12"),
                session(sunday, SportType.RUNNING, SessionKind.QUALITY, MONDAY.plusDays(6), "9.5")));
        return new ProposalCards(planned, events, weeks, renderer,
                AStaleYesNeverReachesTheModelTest.bundle(), json, clock, mock(app.myono.repository.PainReportRepository.class),
                mock(HistoryAndRecordsService.class));
    }

    private static PlannedSessionView session(UUID id, SportType sport, SessionKind kind, LocalDate day, String km) {
        return new PlannedSessionView(id, sport, day, new BigDecimal(km), null, null, null, null,
                PlannedStatus.PLANNED, null, null, kind);
    }

    private CoachPendingActions.Pending pain() {
        var steps = List.of(
                new WeekRearrangementService.Step("SHORTEN", quality, "2026-11-16", new BigDecimal("9.5"), null,
                        new BigDecimal("7.5")),
                new WeekRearrangementService.Step("DROP", sunday, "2026-11-22", new BigDecimal("9.5"), null, null));
        var payload = new CoachOperations.RearrangePayload(false, steps, new ForPain(BodyArea.HAMSTRINGS, BodyArea.Side.LEFT),
                new CoachOperations.PainCard("pain", List.of(quality), List.of("2026-11-17", "2026-11-21")));
        return new CoachPendingActions.Pending(CoachOperations.WEEK_REARRANGE, "Per il dolore (femorale, lato sinistro) cambio"
                + " così: Ripetute di oggi a 7,5 km, a ritmo facile finché fa male; Ripetute di domenica da togliere. Le palestre"
                + " di martedì e sabato restano com'è.\n\nIl nuoto di giovedì resta com'è.", Instant.now(),
                json.writeValueAsString(payload));
    }

    @Test
    @DisplayName("un dolore: le sedute accorciate con il valore di prima e quello nuovo in fila e il giorno corto, la tolta, la palestra")
    void aPainIsTheShowcaseCard() {
        ProposalCard card = cards.of(athlete, pain(), IT).orElseThrow();

        assertThat(card.title()).isEqualTo("Per il dolore cambio così:");
        assertThat(card.rows()).containsExactly(
                // Con i due valori in fila il giorno è corto (16/11, Luca: «Valori in fila»): a 360 ci sta.
                new ProposalCard.Row("sport-running", "Ripetute", "lun · ritmo facile", "9,5 km", "7,5 km", null),
                new ProposalCard.Row("sport-running", "Ripetute", "domenica", null, null, "tolta"),
                new ProposalCard.Row("sport-strength", "Palestra", "martedì e sabato", null, null, "più leggera"));
        assertThat(card.week()).as("un dolore accorcia e toglie, non sposta: niente linee").isNull();
        assertThat(card.link()).isEqualTo(AppSection.SCHEDULED);
        assertThat(card.linkText()).isEqualTo("Apri il calendario");
    }

    @Test
    @DisplayName("una seduta spostata: il giorno con la freccia nella riga piccola, «spostata» a destra, e un nuoto resta «Nuoto»")
    void aMoveSaysTheDaysInTheSmallLine() {
        var edit = new CoachOperations.WeekSessionEditPayload("MOVE", swim, "2026-11-20", null, null);
        var proposal = new CoachPendingActions.Pending(CoachOperations.WEEK_SESSION_EDIT, "Spostare Nuoto 1.5 km da giovedì"
                + " 19/11 a venerdì 20/11.", Instant.now(), json.writeValueAsString(edit));

        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();

        assertThat(card.title()).isEqualTo("Sposto così:");
        assertThat(card.rows()).containsExactly(
                new ProposalCard.Row("sport-swimming", "Nuoto", "giovedì → venerdì", null, null, "spostata"));
    }

    @Test
    @DisplayName("la settimana riorganizzata: le righe e le linee di «Riorganizza», con il collegamento al suo foglio")
    void aRearrangedWeekHasItsLines() {
        AdaptedWeekService weeks = mock(AdaptedWeekService.class);
        app.myono.dto.AdaptedWeek drawn = mock(app.myono.dto.AdaptedWeek.class);
        when(weeks.ofSteps(eq(athlete), any(), eq(IT))).thenReturn(java.util.Optional.of(drawn));
        @SuppressWarnings("unchecked")
        ObjectProvider<AdaptedWeekService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(weeks);
        var steps = List.of(new WeekRearrangementService.Step("MOVE", swim, "2026-11-19", null, "2026-11-18", null),
                new WeekRearrangementService.Step("SHORTEN", longRun, "2026-11-20", new BigDecimal("12"), null,
                        new BigDecimal("10")));
        var proposal = new CoachPendingActions.Pending(CoachOperations.WEEK_REARRANGE, "Riorganizzo il resto della settimana:",
                Instant.now(), json.writeValueAsString(new CoachOperations.RearrangePayload(false, steps)));

        ProposalCard card = cards(provider).of(athlete, proposal, IT).orElseThrow();

        assertThat(card.title()).isEqualTo("Riorganizzo così:");
        assertThat(card.rows()).containsExactly(
                new ProposalCard.Row("sport-swimming", "Nuoto", "giovedì → mercoledì", null, null, "spostata"),
                new ProposalCard.Row("sport-running", "Lungo", "ven", "12 km", "10 km", null));
        assertThat(card.week()).isSameAs(drawn);
        assertThat(card.link()).isEqualTo(AppSection.REPLAN);
    }

    @Test
    @DisplayName("una proposta che non tocca sedute né date non ha carta: resta la frase")
    void aGoalHasNoCard() {
        var goals = new CoachPendingActions.Pending("GOALS_UPDATE", "Aggiornare gli obiettivi.", Instant.now(), "{}");

        assertThat(cards.of(athlete, goals, IT)).isEmpty();
    }

    @Test
    @DisplayName("nel fumetto la carta prende il posto del primo paragrafo e della domanda; il resto della prosa resta sotto")
    void theCardTakesTheFirstParagraph() {
        CoachPendingActions.Pending proposal = pain();
        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();
        String html = renderer.toSafeHtml(proposal.summary() + "\n\nConfermi?");

        ProposalCard placed = cards.placed(card, html, proposal, IT);

        assertThat(placed.inBubble()).isTrue();
        assertThat(placed.lead()).isEmpty();
        assertThat(placed.tail()).isEqualTo("<p>Il nuoto di giovedì resta com&#39;è.</p>");

        ProposalCard elsewhere = cards.placed(card, "<p>Un messaggio scritto in un altro modo.</p>", proposal, IT);
        assertThat(elsewhere.inBubble()).as("il paragrafo non c'è: il fumetto resta com'è, la carta va sotto").isFalse();
    }

    // ---------- la revisione del 16/11: la carta dice tutto quello che si conferma, o non prende il posto del paragrafo ----------

    @SuppressWarnings("unchecked")
    private ObjectProvider<AdaptedWeekService> drawing(AdaptedWeekService weeks) {
        ObjectProvider<AdaptedWeekService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(weeks);
        return provider;
    }

    private CoachPendingActions.Pending sessionUpdate(PlannedSessionForm form) {
        String seen = "seen";
        return new CoachPendingActions.Pending(CoachGestures.SESSION_CHANGE, "Cambiare il lungo di venerdì: venerdì 20/11,"
                + " 10 km, 60 minuti.", Instant.now(),
                json.writeValueAsString(new CoachGestures.SessionPayload(longRun, seen, form)));
    }

    @Test
    @DisplayName("un cambio con km e minuti: i km in fila, i minuti nella riga piccola")
    void anUpdateSaysEveryValueItChanges() {
        var form = new PlannedSessionForm("2026-11-20", "RUNNING", "10", "60", null, null, null);

        ProposalCard card = cards.of(athlete, sessionUpdate(form), IT).orElseThrow();

        assertThat(card.rows()).containsExactly(
                new ProposalCard.Row("sport-running", "Lungo", "ven · 1h", "12 km", "10 km", null));
        assertThat(card.complete()).isTrue();
    }

    /** The sessions had an hour until 29/12, and a proposal waits in the database for its «Sì»: read with the app's own mapper. */
    @Test
    @DisplayName("una proposta scritta quando le sedute avevano un'ora si legge ancora")
    void aProposalWithAnHourIsStillRead() {
        String before = "{\"sessionId\":\"" + longRun + "\",\"seen\":\"seen\",\"form\":{\"day\":\"2026-11-20\",\"time\":\"07:00\","
                + "\"sport\":\"RUNNING\",\"distanceKm\":\"10\",\"durationMin\":\"60\"}}";

        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withConfiguration(org.springframework.boot.autoconfigure.AutoConfigurations.of(
                        org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration.class))
                .withPropertyValues("spring.jackson.use-jackson2-defaults=true")
                .run(app -> assertThat(app.getBean(ObjectMapper.class).readValue(before, CoachGestures.SessionPayload.class).form())
                        .isEqualTo(new PlannedSessionForm("2026-11-20", "RUNNING", "10", "60", null, null, null)));
    }

    @Test
    @DisplayName("un cambio di un campo che la carta non sa dire (la nota): la carta non prende il posto del paragrafo")
    void anUpdateTheCardCannotDrawLeavesTheParagraph() {
        var form = new PlannedSessionForm("2026-11-20", "RUNNING", "10", null, null, "Con le scarpe nuove", null);
        CoachPendingActions.Pending proposal = sessionUpdate(form);
        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();

        ProposalCard placed = cards.placed(card, renderer.toSafeHtml(proposal.summary()), proposal, IT);

        assertThat(placed.inBubble()).isFalse();
    }

    @Test
    @DisplayName("il passo inverso di una proposta per un dolore si chiama «Rimetto la settimana com'era:»")
    void theUndoOfAPainSaysItIsTheUndo() {
        var steps = List.of(new WeekRearrangementService.Step("RESIZE", quality, "2026-11-16", new BigDecimal("7.5"), null,
                new BigDecimal("9.5")));
        var undo = new CoachOperations.RearrangePayload(true, steps, new ForPain(BodyArea.HAMSTRINGS, BodyArea.Side.LEFT));
        var proposal = new CoachPendingActions.Pending(CoachOperations.WEEK_REARRANGE, "Rimetto la settimana com'era.",
                Instant.now(), json.writeValueAsString(undo));

        assertThat(cards.of(athlete, proposal, IT).orElseThrow().title()).isEqualTo("Rimetto la settimana com'era:");
    }

    @Test
    @DisplayName("una seduta saltata rimessa in un altro giorno: la freccia fra i due giorni, e le linee della settimana")
    void aReopenOnAnotherDayIsAMove() {
        AdaptedWeekService weeks = mock(AdaptedWeekService.class);
        app.myono.dto.AdaptedWeek drawn = mock(app.myono.dto.AdaptedWeek.class);
        when(weeks.ofSteps(eq(athlete), any(), eq(IT))).thenReturn(java.util.Optional.of(drawn));
        var steps = List.of(new WeekRearrangementService.Step("REOPEN", swim, "2026-11-19", new BigDecimal("1.5"),
                "2026-11-21", null));
        var proposal = new CoachPendingActions.Pending(CoachOperations.WEEK_REARRANGE, "Rifaccio il nuoto sabato.",
                Instant.now(), json.writeValueAsString(new CoachOperations.RearrangePayload(false, steps)));

        ProposalCard card = cards(drawing(weeks)).of(athlete, proposal, IT).orElseThrow();

        assertThat(card.rows()).containsExactly(
                new ProposalCard.Row("sport-swimming", "Nuoto", "giovedì → sabato", null, null, "torna"));
        assertThat(card.week()).isSameAs(drawn);
    }

    private AthleteEventView race(UUID id, String title, LocalDate day) {
        return new AthleteEventView(id, day, EventKind.RACE, title, null, SportType.RUNNING, 0, null, false);
    }

    @Test
    @DisplayName("una gara rinominata: il nome nuovo nella riga, con i puntini, e a destra «rinominata»")
    void aRenamedEventHasItsNewNameInTheRow() {
        UUID id = UUID.randomUUID();
        when(events.view(athlete, id, MONDAY)).thenReturn(java.util.Optional.of(race(id, "Mezza di Ostia", MONDAY.plusDays(13))));
        var payload = new CoachGestures.EventPayload(id, null, "Mezza maratona di Roma Ostia", "seen", false);
        var proposal = new CoachPendingActions.Pending(CoachGestures.EVENT_CHANGE, "Rinominare la gara.", Instant.now(),
                json.writeValueAsString(payload));

        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();

        assertThat(card.rows()).containsExactly(new ProposalCard.Row("race-flag", "Mezza maratona di Roma Ostia",
                "dom 29/11", null, null, "rinominata"));
    }

    @Test
    @DisplayName("i test sostituiti si leggono in una lettura sola, e uno che non c'è più lascia il paragrafo")
    void theReplacedTestsAreReadTogether() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(events.byIds(eq(athlete), any())).thenReturn(List.of(
                new AthleteEventView(first, MONDAY.plusDays(2), EventKind.TEST, "Test 5 km", null, SportType.RUNNING, 2, null, false)));
        var proposal = new CoachPendingActions.Pending(CoachGestures.TEST_REPLACE, "Al posto dei test le sedute normali.",
                Instant.now(), json.writeValueAsString(new CoachGestures.TestReplacePayload(List.of(first, second))));

        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();

        verify(events, times(1)).byIds(eq(athlete), any());
        verify(events, never()).view(any(), any(), any());
        assertThat(card.rows()).extracting(ProposalCard.Row::name).containsExactly("Test 5 km");
        assertThat(card.complete()).as("il secondo test non c'è più: la carta non dice tutto").isFalse();
    }

    @Test
    @DisplayName("un pacchetto con la settimana: le linee calcolate una volta, e nella carta")
    void aPackageDrawsItsWeekOnce() {
        AdaptedWeekService weeks = mock(AdaptedWeekService.class);
        app.myono.dto.AdaptedWeek drawn = mock(app.myono.dto.AdaptedWeek.class);
        when(weeks.ofSteps(eq(athlete), any(), eq(IT))).thenReturn(java.util.Optional.of(drawn));
        var moved = List.of(new WeekRearrangementService.Step("MOVE", swim, "2026-11-19", null, "2026-11-18", null));
        var edit = new CoachOperations.WeekSessionEditPayload("CANCEL", sunday, null, null, null);
        String together = json.writeValueAsString(List.of(
                new CoachPendingActions.Part(CoachOperations.WEEK_REARRANGE,
                        json.writeValueAsString(new CoachOperations.RearrangePayload(false, moved)), "Sposto il nuoto."),
                new CoachPendingActions.Part(CoachOperations.WEEK_SESSION_EDIT, json.writeValueAsString(edit),
                        "Tolgo domenica.")));
        var proposal = new CoachPendingActions.Pending(CoachPendingActions.TOGETHER, "Sposto il nuoto e tolgo domenica.",
                Instant.now(), together);

        ProposalCard card = cards(drawing(weeks)).of(athlete, proposal, IT).orElseThrow();

        assertThat(card.rows()).hasSize(2);
        assertThat(card.week()).isSameAs(drawn);
        verify(weeks, times(1)).ofSteps(eq(athlete), any(), eq(IT));
    }

    @Test
    @DisplayName("una seduta che il paragrafo nomina e che non c'è più: la carta non prende il posto del paragrafo")
    void aSessionGoneLeavesTheParagraph() {
        var steps = List.of(
                new WeekRearrangementService.Step("SHORTEN", quality, "2026-11-16", new BigDecimal("9.5"), null,
                        new BigDecimal("7.5")),
                new WeekRearrangementService.Step("DROP", UUID.randomUUID(), "2026-11-22", new BigDecimal("9.5"), null, null));
        var proposal = new CoachPendingActions.Pending(CoachOperations.WEEK_REARRANGE, "Ripetute di oggi a 7,5 km;"
                + " Ripetute di domenica da togliere.", Instant.now(),
                json.writeValueAsString(new CoachOperations.RearrangePayload(false, steps)));
        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();

        ProposalCard placed = cards.placed(card, renderer.toSafeHtml(proposal.summary() + "\n\nConfermi?"), proposal, IT);

        assertThat(placed.inBubble()).isFalse();
    }

    @Test
    @DisplayName("nel fumetto con il messaggio vero («Riepilogo:», la domanda): la carta prende il posto di tutti e due")
    void theRealMessageIsPlaced() {
        CoachPendingActions.Pending proposal = pain();
        ProposalCard card = cards.of(athlete, proposal, IT).orElseThrow();
        String html = renderer.toSafeHtml(AStaleYesNeverReachesTheModelTest.bundle().getMessage("chat.action.confirmation",
                new Object[] {proposal.summary()}, IT));

        ProposalCard placed = cards.placed(card, html, proposal, IT);

        assertThat(placed.inBubble()).isTrue();
        assertThat(placed.lead()).as("«Riepilogo:» lo dice il titolo della carta").isEmpty();
        assertThat(placed.tail()).isEqualTo("<p>Il nuoto di giovedì resta com&#39;è.</p>");
    }

    @Test
    @DisplayName("un atleta che ha cambiato lingua dopo la proposta: la domanda vecchia se ne va lo stesso")
    void theOldQuestionGoesInEitherLanguage() {
        CoachPendingActions.Pending proposal = pain();
        Locale english = Locale.forLanguageTag("en");
        ProposalCard card = cards.of(athlete, proposal, english).orElseThrow();
        String html = renderer.toSafeHtml(AStaleYesNeverReachesTheModelTest.bundle().getMessage("chat.action.confirmation",
                new Object[] {proposal.summary()}, IT));

        ProposalCard placed = cards.placed(card, html, proposal, english);

        assertThat(placed.lead()).isEmpty();
        assertThat(placed.tail()).isEqualTo("<p>Il nuoto di giovedì resta com&#39;è.</p>");
    }
}
