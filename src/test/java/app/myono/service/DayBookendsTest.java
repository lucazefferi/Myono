package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.CoachTones;
import app.myono.dto.DailyCheckInView;
import app.myono.model.AppSection;
import app.myono.model.ChatMessage;
import app.myono.model.CoachTone;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.DayBookends.Moment;

/**
 * L'apertura e la chiusura della giornata in chat (09/11, Luca: «Mess mattino deve arrivare alle 8 e quello della sera alle
 * 20», «il tono deve adattarsi al tono del coach scelto»): l'ora decide quale, una volta per giorno. Dal 01/12 (Davide: «il
 * buongiorno scritto da Java e la buonanotte alle 8») il buongiorno è di Java e non chiama il modello; la buonanotte sì, e un
 * modello che non risponde non lascia il giorno segnato come scritto. La risposta al check-up e il messaggio sul sonno non ci
 * sono più.
 */
class DayBookendsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private AthleteClock clock;
    private CoachNudgeRepository claims;
    private OneShotCoach coach;
    private ChatService chat;
    private UserService users;
    private DailyCheckInService checkIns;
    private NoteFollowUp followUps;
    private AiBudgetGuard budget;
    private UserActivitySummaryRepository active;
    private CoachNudges nudges;
    private AthleteLanguage language;
    private DayBookends bookends;

    @BeforeEach
    void setUp() {
        clock = mock(AthleteClock.class);
        claims = mock(CoachNudgeRepository.class);
        coach = mock(OneShotCoach.class);
        chat = mock(ChatService.class);
        users = mock(UserService.class);
        checkIns = mock(DailyCheckInService.class);
        when(users.getCoachTones(ATHLETE)).thenReturn(new CoachTones(CoachTone.STRICT, CoachTone.EASY));
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        when(chat.measuredFactsFor(eq(ATHLETE), any())).thenReturn("WEIGHT TREND: steady\n");
        when(chat.athleteDataFor(eq(ATHLETE), any(), any())).thenReturn("OPEN PAINS: knee, right, 4/10\n");
        followUps = mock(NoteFollowUp.class);
        when(followUps.questionFor(eq(ATHLETE), any())).thenReturn(Optional.empty());
        budget = mock(AiBudgetGuard.class);
        active = mock(UserActivitySummaryRepository.class);
        nudges = mock(CoachNudges.class);
        when(nudges.goodMorning(eq(ATHLETE), any(), any())).thenReturn(new CoachNudges.SaidByJava(
                "Buongiorno Davide ☀️ Oggi hai in programma un allenamento di corsa.", List.of(AppSection.TODAY)));
        language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(app.myono.model.SupportedLanguage.ITALIAN);
        bookends = new DayBookends(active, clock, claims, coach, chat, users, checkIns, followUps, budget, nudges, language,
                true);
    }

    private void at(int hour, int minute) {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ROME, MONDAY, LocalTime.of(hour, minute)));
    }

    @Test
    @DisplayName("dalle 8 a mezzogiorno l'apertura, dalle 20 la chiusura, in mezzo niente")
    void theHourDecides() {
        assertThat(DayBookends.momentAt(LocalTime.of(7, 59))).isNull();
        assertThat(DayBookends.momentAt(LocalTime.of(8, 0))).isEqualTo(Moment.OPENING);
        assertThat(DayBookends.momentAt(LocalTime.of(11, 59))).isEqualTo(Moment.OPENING);
        assertThat(DayBookends.momentAt(LocalTime.of(12, 0))).isNull();
        assertThat(DayBookends.momentAt(LocalTime.of(19, 59))).isNull();
        assertThat(DayBookends.momentAt(LocalTime.of(20, 0))).isEqualTo(Moment.CLOSING);
        assertThat(DayBookends.momentAt(LocalTime.of(23, 59))).isEqualTo(Moment.CLOSING);
    }

    /** Davide, 01/12: «il buongiorno scritto da Java». Nessuna chiamata, nessun tetto da guardare, la stessa strada in chat. */
    @Test
    @DisplayName("il buongiorno lo scrive Java, una volta al giorno, con i suoi bottoni e il segno dell'apertura")
    void theMorningIsJava() {
        at(8, 5);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true, false);

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();
        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(chat).fromTheCoach(ATHLETE, "Buongiorno Davide ☀️ Oggi hai in programma un allenamento di corsa.",
                List.of(AppSection.TODAY), null, ChatMessage.OfTheDay.OPENING);
        verify(nudges).goodMorning(eq(ATHLETE), any(), eq(java.util.Locale.ITALIAN));
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(budget, never()).unpromptedStopped(any());
        verify(claims, never()).release(any(), anyString(), anyString());
    }

    /** La domanda su una nota resta, ma fuori dal buongiorno: un messaggio suo, del modello, con la nota sotto (01/12). */
    @Test
    @DisplayName("dopo il buongiorno, la domanda su una nota da ricontrollare, con la nota della diagnosi sotto")
    void theNoteQuestionFollowsTheMorning() {
        at(8, 5);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(followUps.questionFor(eq(ATHLETE), any())).thenReturn(Optional.of(
                new OneShotCoach.Said("Come va il gomito, fa ancora male dopo le partite?",
                        app.myono.model.SupportedLanguage.ITALIAN)));

        bookends.writeDueFor(ATHLETE);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(chat);
        order.verify(chat).fromTheCoach(eq(ATHLETE), anyString(), any(), eq(null), eq(ChatMessage.OfTheDay.OPENING));
        order.verify(chat).fromTheCoach(ATHLETE, "Come va il gomito, fa ancora male dopo le partite?", List.of(), null, null,
                app.myono.model.SupportedLanguage.ITALIAN);
    }

    @Test
    @DisplayName("un errore del buongiorno lascia libero il giorno, e il giro dopo riprova")
    void aMorningFailureLetsItGo() {
        at(9, 0);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(nudges.goodMorning(any(), any(), any())).thenThrow(new IllegalStateException("x"));

        try {
            bookends.writeDueFor(ATHLETE);
        } catch (IllegalStateException expected) {
            // il giro di tutti lo prende e passa al prossimo atleta
        }

        verify(claims).release(ATHLETE, "DAY_OPEN", "2026-11-09");
    }

    @Test
    @DisplayName("la buonanotte è scritta in chat una volta: il giorno preso resta preso, e un giorno già preso non chiama il modello")
    void theEveningOnceADay() {
        at(20, 5);
        when(claims.claim(ATHLETE, "DAY_CLOSE", "2026-11-09")).thenReturn(true, false);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("  Bella giornata 🌙 Visto che domani c'è la soglia…  ", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();
        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(chat).fromTheCoach(ATHLETE, "Bella giornata 🌙 Visto che domani c'è la soglia…", List.of(), null,
                ChatMessage.OfTheDay.CLOSING, null);
        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(claims, never()).release(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("il modello che non risponde lascia libero il giorno, e il giro dopo riprova")
    void noAnswerLetsItGo() {
        at(20, 10);
        when(claims.claim(ATHLETE, "DAY_CLOSE", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.empty());

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(claims).release(ATHLETE, "DAY_CLOSE", "2026-11-09");
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any(), any(), any());
    }

    /**
     * Fino al 14/11 un testo che non arrivava si richiedeva a ogni giro, ogni cinque minuti: con la risposta fermata dal
     * controllo del server - pagata lo stesso - decine di chiamate, fermate solo dal tetto di servizio. Il registro dice
     * quante ne sono state fatte oggi: qui il finto ne conta una per ogni testo chiesto, come la riga di {@code reserveService}.
     */
    @Test
    @DisplayName("una buonanotte trattenuta dal controllo si richiede al più due volte al giorno, non a ogni giro")
    void twoAttemptsADay() {
        at(20, 5);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE));
        when(claims.claim(ATHLETE, "DAY_CLOSE", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.empty());
        when(budget.serviceCallsSince(eq(ATHLETE), eq("day-close"), any())).thenAnswer(asked ->
                (long) org.mockito.Mockito.mockingDetails(coach).getInvocations().stream()
                        .filter(call -> call.getMethod().getName().equals("writeForTheChat")).count());

        bookends.writeDue();
        bookends.writeDue();
        bookends.writeDue();

        verify(coach, org.mockito.Mockito.times(2)).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(budget, org.mockito.Mockito.atLeastOnce()).serviceCallsSince(ATHLETE, "day-close",
                MONDAY.atStartOfDay(ROME).toInstant());
        verify(claims, org.mockito.Mockito.times(3)).release(ATHLETE, "DAY_CLOSE", "2026-11-09");
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("un errore del modello lascia libero il giorno anche lui")
    void aFailureLetsItGo() {
        at(21, 0);
        when(claims.claim(ATHLETE, "DAY_CLOSE", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(any(), anyString(), anyString(), anyString())).thenThrow(new IllegalStateException("x"));

        try {
            bookends.writeDueFor(ATHLETE);
        } catch (IllegalStateException expected) {
            // il giro di tutti lo prende e passa al prossimo atleta
        }

        verify(claims).release(ATHLETE, "DAY_CLOSE", "2026-11-09");
    }

    @Test
    @DisplayName("fra mezzogiorno e le 20 non si scrive niente, e non si chiede niente")
    void theAfternoonIsQuiet() {
        at(15, 0);

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(claims, never()).claim(any(), anyString(), anyString());
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(nudges, never()).goodMorning(any(), any(), any());
    }

    /** Davide, 01/12: «scendono a 2, buongiorno e chiusura». Non c'è più un terzo o un quarto momento. */
    @Test
    @DisplayName("due messaggi al giorno, buongiorno e chiusura: niente risposta al check-up, niente messaggio sul sonno")
    void twoMessagesADay() {
        assertThat(Moment.values()).containsExactly(Moment.OPENING, Moment.CLOSING);
        assertThat(java.util.Arrays.stream(CoachNudges.Kind.values()).map(Enum::name))
                .doesNotContain("CHECKUP_REPLY", "SLEEP_REPLY");
    }

    @Test
    @DisplayName("spento dalla configurazione, non scrive niente")
    void switchedOff() {
        DayBookends off = new DayBookends(mock(UserActivitySummaryRepository.class), clock, claims, coach, chat, users,
                checkIns, followUps, budget, nudges, language, false);
        at(9, 0);
        off.writeDue();
        assertThat(off.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0)))).isFalse();
        verify(claims, never()).claim(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("le regole portano il tono del coach e quello dell'alimentazione scelti dall'atleta")
    void theToneIsTheAthletes() {
        String rules = bookends.rulesFor(ATHLETE);

        assertThat(rules).contains(CoachTone.STRICT.instruction()).contains(CoachTone.EASY.instruction())
                .contains("\"assunto\"").contains("never \"mangiato\"").contains("Exactly one emoji")
                .doesNotContain(CoachTone.BALANCED.instruction());
    }

    /**
     * Davide, 01/12: «tenga in conto cosa ha fatto quel giorno l'atleta, la sua condizione, legga cosa c'è il giorno dopo e
     * gli dia dei consigli un po' più sensati», e che «avvisi».
     */
    @Test
    @DisplayName("la buonanotte parla di oggi, di come sta, di domani, con due o tre consigli e gli avvisi")
    void theEveningCoversTheDay() {
        String rules = DayBookends.CLOSING_RULES.replaceAll("\\s+", " ");
        assertThat(rules).contains("TODAY: what they trained or skipped, and how it went")
                .contains("HOW THEY ARE: today's check-up")
                .contains("WHAT COMES NEXT: what is planned tomorrow and in the next days")
                .contains("two or three concrete, sensible pieces of advice for tonight and tomorrow")
                .contains("WARN when something needs attention")
                .contains("a pain or an injury in the part of the body tomorrow's session loads")
                .contains("a hard session tomorrow after a poor day")
                .contains("Never name foods or meals");
    }

    @Test
    @DisplayName("il contesto dice l'ora, se il check-up c'è, e quello che il coach della chat sa dell'atleta")
    void theContext() {
        AthleteNow now = new AthleteNow(ROME, MONDAY, LocalTime.of(20, 0));
        String without = bookends.contextFor(ATHLETE, now);
        assertThat(without).startsWith("NOW: Monday 2026-11-09, 20:00").contains("CHECK-UP TODAY: no")
                .contains("WEIGHT TREND: steady").contains("OPEN PAINS: knee, right, 4/10");

        when(checkIns.today(ATHLETE)).thenReturn(Optional.of(mock(DailyCheckInView.class)));
        assertThat(bookends.contextFor(ATHLETE, now)).contains("CHECK-UP TODAY: yes");
    }

    /** La pagina dei tetti ha il nome del registro (la regola di {@code TheLimitsPageIsCurrentTest}, che qui non lo vede). */
    @Test
    @DisplayName("la buonanotte è in docs/prodotto/LIMITI.md con il suo nome nel registro")
    void theEveningIsOnTheLimitsPage() throws java.io.IOException {
        String page = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/LIMITI.md"));
        assertThat(page).contains("`service:" + DayBookends.CLOSING_FEATURE + "`");
    }

    /**
     * Luca, 13/11, sul buongiorno in chat: <i>«Troppo blocco di testo metti una riga vuota tra ogni giorno»</i>. La chiusura
     * chiede un paragrafo per parte con una riga vuota in mezzo, e una riga vuota nella chat è un paragrafo suo.
     */
    @Test
    @DisplayName("la buonanotte: un paragrafo per parte, e la riga vuota in chat è un paragrafo suo")
    void oneParagraphAPart() {
        assertThat(DayBookends.CLOSING_RULES).contains("one short paragraph for each part")
                .contains("leave a blank line between two paragraphs");
        String html = new CoachReplyRenderer().toSafeHtml("Buonanotte 🌙 Oggi palestra.\n\nDomani corsa lenta.\n\nSabato il test.");
        assertThat(html.split("<p>", -1)).as(html).hasSize(4);
    }

    /** Davide, 18/11, con la schermata del messaggio della sera: «c'è un domani, domani». */
    @Test
    @DisplayName("la buonanotte dice il giorno una volta e non ripete le cure di un dolore già spiegato")
    void theEveningDoesNotRepeatItself() {
        assertThat(DayBookends.CLOSING_RULES.replaceAll("\\s+", " ")).contains("Say the day once")
                .contains("was already explained in earlier messages");
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): né buongiorno né buonanotte; al mattino parlano i messaggi di Java")
    void theFreePlanHasNoDayMessages() {
        bookends.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));
        when(active.isEngagedSince(any(), any(), any())).thenReturn(true);
        AthleteNow morning = new AthleteNow(ROME, MONDAY, LocalTime.of(8, 5));
        assertThat(bookends.open(ATHLETE, morning)).isFalse();
        assertThat(bookends.close(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(20, 5)))).isFalse();
        assertThat(bookends.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0))))
                .as("il buongiorno non arriva: i messaggi del mattino non lo aspettano").isFalse();
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(claims, never()).claim(any(), anyString(), anyString());
    }

    /**
     * La parte automatica finita (il tetto del 25% del giorno): la buonanotte del modello non si prepara. Il buongiorno è di
     * Java dal 01/12 e non costa niente, quindi arriva lo stesso, e i messaggi del mattino lo aspettano.
     */
    @Test
    @DisplayName("ferma la parte automatica, la buonanotte non si prepara e il buongiorno di Java arriva lo stesso")
    void aStoppedShareStopsOnlyTheEvening() {
        when(active.isEngagedSince(any(), any(), any())).thenReturn(true);
        when(budget.unpromptedStopped(ATHLETE)).thenReturn(true);
        assertThat(bookends.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0)))).isTrue();

        at(20, 5);
        when(claims.claim(ATHLETE, "DAY_CLOSE", "2026-11-09")).thenReturn(true);
        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(chat, never()).measuredFactsFor(any(), any());
    }

    @Test
    @DisplayName("Pro, prova e Senza limiti: il buongiorno arriva")
    void thePaidPlansHaveTheMorning() {
        at(8, 5);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            bookends.setPlanFeatures(TestPlans.on(plan));
            assertThat(bookends.writeDueFor(ATHLETE)).as("%s", plan).isTrue();
        }
    }
}
