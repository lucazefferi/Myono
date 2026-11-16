package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
import app.myono.dto.PlannedSessionView;
import app.myono.dto.ProposalCard;
import app.myono.model.AppSection;
import app.myono.model.BodyArea;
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
        return new ProposalCards(planned, mock(AthleteEventService.class), weeks, renderer,
                AStaleYesNeverReachesTheModelTest.bundle(), json, clock);
    }

    private static PlannedSessionView session(UUID id, SportType sport, SessionKind kind, LocalDate day, String km) {
        return new PlannedSessionView(id, sport, day, null, new BigDecimal(km), null, null, null, null,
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
}
