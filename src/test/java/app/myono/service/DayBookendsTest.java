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
import app.myono.model.CoachTone;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.DayBookends.Moment;

/**
 * L'apertura e la chiusura della giornata in chat, scritte dal modello (09/11, Luca: «Mess mattino deve arrivare alle 8 e
 * quello della sera alle 20», «il tono deve adattarsi al tono del coach scelto»): l'ora decide quale, una volta per giorno,
 * e un modello che non risponde non lascia il giorno segnato come scritto.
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
    private DayBookends bookends;
    private app.myono.repository.ChatMessageRepository messages;
    private HealthSleepService sleep;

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
        messages = mock(app.myono.repository.ChatMessageRepository.class);
        sleep = mock(HealthSleepService.class);
        bookends = new DayBookends(active, clock, claims, coach, chat, users, checkIns, followUps, budget, messages,
                sleep, true);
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

    @Test
    @DisplayName("scritto in chat una volta: il giorno preso resta preso, e un giorno già preso non chiama il modello")
    void onceADay() {
        at(8, 5);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true, false);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("  Buongiorno! ☀️ Visto che il ginocchio è ancora a 4…  ", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();
        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(chat).fromTheCoach(ATHLETE, "Buongiorno! ☀️ Visto che il ginocchio è ancora a 4…", List.of(), null,
                app.myono.model.ChatMessage.OfTheDay.OPENING, null);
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
     * Fino al 14/11 un testo che non arrivava si richiedeva a ogni giro, ogni cinque minuti fino a mezzogiorno: con la
     * risposta fermata dal controllo del server - pagata lo stesso - quarantotto chiamate in una mattina, fermate solo dal
     * tetto di servizio. Il registro dice quante ne sono state fatte oggi: qui il finto ne conta una per ogni testo chiesto,
     * come la riga che {@code reserveService} scrive.
     */
    @Test
    @DisplayName("una risposta trattenuta dal controllo si richiede al più due volte al giorno, non a ogni giro")
    void twoAttemptsADay() {
        at(8, 5);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE));
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString())).thenReturn(Optional.empty());
        when(budget.serviceCallsSince(eq(ATHLETE), eq("day-open"), any())).thenAnswer(asked ->
                (long) org.mockito.Mockito.mockingDetails(coach).getInvocations().stream()
                        .filter(call -> call.getMethod().getName().equals("writeForTheChat")).count());

        bookends.writeDue();
        bookends.writeDue();
        bookends.writeDue();

        verify(coach, org.mockito.Mockito.times(2)).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(budget, org.mockito.Mockito.atLeastOnce()).serviceCallsSince(ATHLETE, "day-open",
                MONDAY.atStartOfDay(ROME).toInstant());
        verify(claims, org.mockito.Mockito.times(3)).release(ATHLETE, "DAY_OPEN", "2026-11-09");
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("un errore del modello lascia libero il giorno anche lui")
    void aFailureLetsItGo() {
        at(9, 0);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(any(), anyString(), anyString(), anyString())).thenThrow(new IllegalStateException("x"));

        try {
            bookends.writeDueFor(ATHLETE);
        } catch (IllegalStateException expected) {
            // il giro di tutti lo prende e passa al prossimo atleta
        }

        verify(claims).release(ATHLETE, "DAY_OPEN", "2026-11-09");
    }

    @Test
    @DisplayName("fra mezzogiorno e le 20 non si scrive niente, e non si chiede niente")
    void theAfternoonIsQuiet() {
        at(15, 0);

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(claims, never()).claim(any(), anyString(), anyString());
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("il check-up dopo l'apertura ha la sua risposta; senza apertura, o dopo le 20, no")
    void theCheckUpReply() {
        DailyCheckInService.DailyCheckInSaved saved = new DailyCheckInService.DailyCheckInSaved(ATHLETE);
        when(claims.claim(ATHLETE, "CHECKUP_REPLY", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-checkup"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Dato che hai dormito poco, oggi le ripetute a ritmo medio.", null)));

        at(7, 30);
        bookends.onCheckUp(saved);
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());

        at(9, 30);
        when(claims.taken(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        bookends.onCheckUp(saved);
        verify(chat).fromTheCoach(ATHLETE, "Dato che hai dormito poco, oggi le ripetute a ritmo medio.", List.of(), null,
                app.myono.model.ChatMessage.OfTheDay.CHECKUP, null);

        at(20, 30);
        bookends.onCheckUp(saved);
        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(any(), anyString(), anyString(), anyString());
    }

    /**
     * Il sonno di stanotte arrivato dopo il buongiorno (23/11, Luca: «appena entra sonno nuovo messaggio in chat che lo
     * integra nei consigli che ha dato prima confermandoli o modificandoli»). Solo se il buongiorno l'ha promesso, solo la
     * notte che finisce oggi, solo prima delle 20; e il coach legge il suo buongiorno per confermarlo o cambiarlo.
     */
    @Test
    @DisplayName("il sonno arrivato dopo il buongiorno che l'ha promesso ha il suo messaggio, con il buongiorno davanti")
    void theNightAfterTheMorning() {
        app.myono.model.ChatMessage morning = mock(app.myono.model.ChatMessage.class);
        when(morning.getContent()).thenReturn("Buongiorno ☀️ Oggi soglia: il sonno di stanotte non è ancora arrivato.");
        when(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                ATHLETE, app.myono.model.ChatMessage.Role.ASSISTANT, "DAY:OPENING", MONDAY.atStartOfDay(ROME).toInstant()))
                .thenReturn(Optional.of(morning));
        when(claims.claim(ATHLETE, "SLEEP_REPLY", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-sleep"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Cinque ore scarse: la soglia di oggi diventa un medio corto.", null)));
        when(sleep.nightForTheCondition(ATHLETE, MONDAY)).thenReturn(Optional.of(300));

        at(9, 30);
        bookends.onNightArrived(new HealthSleepService.NightsArrived(ATHLETE, java.util.Set.of(MONDAY)));
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());

        when(claims.taken(ATHLETE, "SLEEP_REPLY", "promised:2026-11-09")).thenReturn(true);
        bookends.onNightArrived(new HealthSleepService.NightsArrived(ATHLETE, java.util.Set.of(MONDAY.minusDays(1))));
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());

        bookends.onNightArrived(new HealthSleepService.NightsArrived(ATHLETE, java.util.Set.of(MONDAY)));
        org.mockito.ArgumentCaptor<String> context = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(coach).writeForTheChat(eq(ATHLETE), eq("day-sleep"), anyString(), context.capture());
        assertThat(context.getValue()).contains("YOUR GOOD MORNING")
                .contains("il sonno di stanotte non è ancora arrivato");
        verify(chat).fromTheCoach(ATHLETE, "Cinque ore scarse: la soglia di oggi diventa un medio corto.", List.of(), null,
                app.myono.model.ChatMessage.OfTheDay.SLEEP, null);

        when(claims.taken(ATHLETE, "SLEEP_REPLY", "2026-11-09")).thenReturn(false);
        at(20, 30);
        bookends.onNightArrived(new HealthSleepService.NightsArrived(ATHLETE, java.util.Set.of(MONDAY)));
        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(any(), anyString(), anyString(), anyString());
    }

    /**
     * Il giro di ogni pochi minuti è la rete dell'evento (revisione del 23/11): un primo tentativo andato a vuoto, o la notte
     * arrivata mentre il buongiorno si scriveva, e l'evento non torna più. Il giro riprova finché il messaggio è dovuto.
     */
    @Test
    @DisplayName("il messaggio sul sonno si riprova al giro dopo, e il buongiorno senza la notte lo promette")
    void theRoundRetriesTheNight() {
        app.myono.model.ChatMessage morning = mock(app.myono.model.ChatMessage.class);
        when(morning.getContent()).thenReturn("Buongiorno.");
        when(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                any(), any(), anyString(), any())).thenReturn(Optional.of(morning));

        at(8, 5);
        when(chat.measuredFactsFor(eq(ATHLETE), any())).thenReturn("- Sleep, " + RecoveryFacts.NOT_RECEIVED + ". Latest\n");
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString())).thenReturn(Optional.of(new OneShotCoach.Said("Buongiorno.", null)));
        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();
        verify(claims).claim(ATHLETE, "SLEEP_REPLY", "promised:2026-11-09");

        at(15, 0);
        when(claims.taken(ATHLETE, "SLEEP_REPLY", "promised:2026-11-09")).thenReturn(true);
        when(sleep.nightForTheCondition(ATHLETE, MONDAY)).thenReturn(Optional.of(300));
        when(claims.claim(ATHLETE, "SLEEP_REPLY", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-sleep"), anyString(), anyString()))
                .thenReturn(Optional.empty(),
                        Optional.of(new OneShotCoach.Said("Notte corta: oggi tieni la soglia breve.", null)));
        assertThat(bookends.writeDueFor(ATHLETE)).as("il primo tentativo va a vuoto").isFalse();
        assertThat(bookends.writeDueFor(ATHLETE)).as("il giro dopo lo riprende").isTrue();
        verify(chat).fromTheCoach(ATHLETE, "Notte corta: oggi tieni la soglia breve.", List.of(), null,
                app.myono.model.ChatMessage.OfTheDay.SLEEP, null);
    }

    /** E il buongiorno senza la notte lo dice, invece di presentare quella prima come stanotte (23/11). */
    @Test
    @DisplayName("il buongiorno dice che il sonno di stanotte non è arrivato, e che lo userà appena arriva")
    void theMorningSaysTheNightIsComing() {
        assertThat(bookends.rulesFor(ATHLETE, Moment.OPENING))
                .contains("last night's sleep has not been received from the phone yet")
                .contains("as soon as last night's sleep arrives you will use it to")
                .contains("Never present an older night as last night's sleep");
    }

    @Test
    @DisplayName("spento dalla configurazione, non scrive niente")
    void switchedOff() {
        DayBookends off = new DayBookends(mock(UserActivitySummaryRepository.class), clock, claims, coach, chat, users,
                checkIns, followUps, budget, messages, sleep, false);
        at(9, 0);
        when(claims.taken(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        off.writeDue();
        off.onCheckUp(new DailyCheckInService.DailyCheckInSaved(ATHLETE));
        verify(claims, never()).claim(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("le regole portano il tono del coach e quello dell'alimentazione scelti dall'atleta")
    void theToneIsTheAthletes() {
        String rules = bookends.rulesFor(ATHLETE, Moment.CLOSING);

        assertThat(rules).contains(CoachTone.STRICT.instruction()).contains(CoachTone.EASY.instruction())
                .contains("\"assunto\"").contains("never \"mangiato\"").contains("Exactly one emoji")
                .doesNotContain(CoachTone.BALANCED.instruction());
    }

    @Test
    @DisplayName("il contesto dice l'ora, se il check-up c'è, e quello che il coach della chat sa dell'atleta")
    void theContext() {
        AthleteNow now = new AthleteNow(ROME, MONDAY, LocalTime.of(8, 0));
        String without = bookends.contextFor(ATHLETE, now);
        assertThat(without).startsWith("NOW: Monday 2026-11-09, 08:00").contains("CHECK-UP TODAY: no")
                .contains("WEIGHT TREND: steady").contains("OPEN PAINS: knee, right, 4/10");

        when(checkIns.today(ATHLETE)).thenReturn(Optional.of(mock(DailyCheckInView.class)));
        assertThat(bookends.contextFor(ATHLETE, now)).contains("CHECK-UP TODAY: yes");
    }

    @Test
    @DisplayName("ogni momento ha il suo motivo e il suo nome nel registro")
    void everyMomentHasItsKind() {
        assertThat(Moment.OPENING.kind).isEqualTo(CoachNudges.Kind.DAY_OPEN);
        assertThat(Moment.CLOSING.kind).isEqualTo(CoachNudges.Kind.DAY_CLOSE);
        assertThat(Moment.CHECKUP.kind).isEqualTo(CoachNudges.Kind.CHECKUP_REPLY);
        assertThat(Moment.SLEEP.kind).isEqualTo(CoachNudges.Kind.SLEEP_REPLY);
        assertThat(List.of(Moment.values())).extracting(m -> m.feature)
                .containsExactly("day-open", "day-close", "day-checkup", "day-sleep");
    }

    /** La pagina dei tetti ha ogni nome del registro (la regola di {@code TheLimitsPageIsCurrentTest}, che qui non lo vede). */
    @Test
    @DisplayName("ogni messaggio è in docs/prodotto/LIMITI.md con il suo nome nel registro")
    void everyMomentIsOnTheLimitsPage() throws java.io.IOException {
        String page = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/LIMITI.md"));
        for (Moment moment : Moment.values()) {
            assertThat(page).contains("`service:" + moment.feature + "`");
        }
    }

    /**
     * Luca, 13/11, sul buongiorno in chat: <i>«Troppo blocco di testo metti una riga vuota tra ogni giorno»</i>. L'apertura e
     * la chiusura chiedono un paragrafo per giorno con una riga vuota in mezzo, e una riga vuota nella chat è un paragrafo
     * suo, staccato di una riga dal foglio di stile.
     */
    @Test
    @DisplayName("apertura e chiusura: un paragrafo per giorno, e la riga vuota in chat è un paragrafo suo")
    void oneParagraphADay() {
        for (Moment moment : List.of(Moment.OPENING, Moment.CLOSING)) {
            assertThat(moment.rules).as(moment.name())
                    .contains("one short paragraph for each day")
                    .contains("leave a blank line between two paragraphs");
        }
        String html = new CoachReplyRenderer().toSafeHtml("Buongiorno ☀️ Oggi palestra.\n\nDomani corsa lenta.\n\nSabato il test.");
        assertThat(html.split("<p>", -1)).as(html).hasSize(4);
    }

    /** Davide, 18/11, con la schermata del messaggio della sera: «c'è un domani, domani». */
    @Test
    @DisplayName("i messaggi del giorno dicono il giorno una volta e non ripetono le cure di un dolore già spiegato")
    void theDayMessagesDoNotRepeatThemselves() {
        for (DayBookends.Moment moment : new DayBookends.Moment[] {DayBookends.Moment.OPENING, DayBookends.Moment.CLOSING}) {
            assertThat(moment.rules.replaceAll("\\s+", " ")).as(moment.name())
                    .contains("Say the day once")
                    .contains("was already explained in earlier messages");
        }
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): né apertura né chiusura né risposta al check-up dal modello; al mattino parlano i messaggi di Java")
    void theFreePlanHasNoModelInTheDay() {
        bookends.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));
        when(active.isEngagedSince(any(), any(), any())).thenReturn(true);
        for (Moment moment : Moment.values()) {
            assertThat(bookends.write(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(8, 5)), moment)).isFalse();
        }
        assertThat(bookends.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0))))
                .as("il buongiorno del modello non arriva: i messaggi del mattino non lo aspettano").isFalse();
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
        verify(claims, never()).claim(any(), anyString(), anyString());
    }

    /**
     * La parte automatica della settimana finita (27/11, il tetto del 25%): il buongiorno del modello non arriva, quindi i
     * messaggi di Java del mattino non lo aspettano fino a mezzogiorno, e il giro non prepara un contesto per una chiamata
     * che il guardiano rifiuterebbe.
     */
    @Test
    @DisplayName("ferma la parte automatica, il buongiorno del modello non è atteso e non si prepara")
    void aStoppedShareLetsTheMorningSpeak() {
        at(8, 5);
        when(active.isEngagedSince(any(), any(), any())).thenReturn(true);
        when(budget.serviceCallsSince(any(), any(), any())).thenReturn(0L);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        assertThat(bookends.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0))))
                .as("con la parte libera il buongiorno è atteso").isTrue();

        when(budget.unpromptedStopped(ATHLETE)).thenReturn(true);
        assertThat(bookends.openingExpected(ATHLETE, new AthleteNow(ROME, MONDAY, LocalTime.of(7, 0)))).isFalse();
        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();
        verify(coach, never()).writeForTheChat(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Pro, prova e Senza limiti: il buongiorno lo scrive il modello come sempre")
    void thePaidPlansHaveTheModelInTheDay() {
        at(8, 5);
        when(claims.claim(ATHLETE, "DAY_OPEN", "2026-11-09")).thenReturn(true);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Buongiorno! ☀️", null)));
        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            bookends.setPlanFeatures(TestPlans.on(plan));
            assertThat(bookends.writeDueFor(ATHLETE)).as("%s", plan).isTrue();
        }
    }
}
