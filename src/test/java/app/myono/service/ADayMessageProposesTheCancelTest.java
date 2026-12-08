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
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteNow;
import app.myono.dto.CoachTones;
import app.myono.model.ChatMessage;
import app.myono.model.CoachTone;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.SessionVerdicts.One;
import app.myono.service.SessionVerdicts.Verdict;

/**
 * I messaggi della giornata seguono le regole della carta della Home (27/11): decide Java, il messaggio spiega.
 *
 * <p>Segnalato così: <i>«consiglia in alcuni posti di annullare sedute, in altri le considera da fare; il consiglio di
 * annullare sedute non ha un'azione con anteprima, come invece c'è per abbassarle»</i>. Alle 08:05 del 27/11 il buongiorno
 * diceva «oggi annulla la Forza [...] cancella anche quella di domani», in prosa e con regole sue. Deciso dall'atleta lo
 * stesso giorno: il messaggio riceve cosa dicono le regole di ogni seduta, propone di annullare solo quelle che le regole
 * annullano (con la carta), e non consiglia di annullare quello che le regole tengono - lo ferma il server. Alleggerire sì,
 * dall'08/12 (Luca: <i>«Il messaggio delle 20 deve ovviamente poter dire di alleggerire»</i>).
 */
class ADayMessageProposesTheCancelTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 27);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID TODAY_GYM = UUID.randomUUID();
    private static final UUID TOMORROW_GYM = UUID.randomUUID();

    private CoachNudgeRepository claims;
    private OneShotCoach coach;
    private ChatService chat;
    private SessionVerdicts verdicts;
    private DayBookends bookends;

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ROME, FRIDAY, LocalTime.of(20, 5)));
        claims = mock(CoachNudgeRepository.class);
        when(claims.claim(any(), anyString(), anyString())).thenReturn(true);
        coach = mock(OneShotCoach.class);
        chat = mock(ChatService.class);
        when(chat.measuredFactsFor(eq(ATHLETE), any())).thenReturn("");
        when(chat.athleteDataFor(eq(ATHLETE), any(), any())).thenReturn("");
        UserService users = mock(UserService.class);
        when(users.getCoachTones(ATHLETE)).thenReturn(new CoachTones(CoachTone.STRICT, CoachTone.EASY));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        NoteFollowUp followUps = mock(NoteFollowUp.class);
        when(followUps.questionFor(eq(ATHLETE), any())).thenReturn(Optional.empty());
        verdicts = mock(SessionVerdicts.class);
        this.clock = clock;
        this.users = users;
        this.checkIns = checkIns;
        this.followUps = followUps;
        bookends = withBudget(mock(AiBudgetGuard.class));
    }

    private AthleteClock clock;
    private UserService users;
    private DailyCheckInService checkIns;
    private NoteFollowUp followUps;

    private DayBookends withBudget(AiBudgetGuard budget) {
        return new DayBookends(mock(UserActivitySummaryRepository.class), clock, claims, coach, chat, users, checkIns,
                followUps, budget, mock(CoachNudges.class), mock(AthleteLanguage.class), true, verdicts);
    }

    private void rules(Verdict today, Verdict tomorrow) {
        when(verdicts.of(eq(ATHLETE), any())).thenReturn(List.of(
                new One(TODAY_GYM, FRIDAY, SportType.STRENGTH, SessionKind.STRENGTH, today, 7, -1, false),
                new One(TOMORROW_GYM, FRIDAY.plusDays(1), SportType.STRENGTH, SessionKind.STRENGTH, tomorrow, 7, -1,
                        false)));
    }

    @Test
    @DisplayName("le regole annullano le due Forze: «CANCEL: 1, 2» diventa la proposta con la carta, e la riga non si legge")
    void theRulesCancelAndTheCardFollows() {
        rules(Verdict.CANCEL, Verdict.CANCEL);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.of(new OneShotCoach.Said(
                "Buonanotte 🌧️ Con il dolore forte di ieri, oggi la Forza si annulla, e domani anche.\n\nCANCEL: 1, 2", null)));
        when(chat.proposeCancelsFromTheDay(ATHLETE, List.of(TODAY_GYM, TOMORROW_GYM))).thenReturn(true);

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        verify(chat).fromTheCoach(ATHLETE, "Buonanotte 🌧️ Con il dolore forte di ieri, oggi la Forza si annulla, e domani anche.",
                List.of(), null, ChatMessage.OfTheDay.CLOSING, null);
        verify(chat).proposeCancelsFromTheDay(ATHLETE, List.of(TODAY_GYM, TOMORROW_GYM));
        verify(claims).claim(ATHLETE, "DAY_CLOSE", DayBookends.CANCEL_SUBJECT + TODAY_GYM);
    }

    @Test
    @DisplayName("le regole tengono le sedute: «annulla la Forza» non si scrive, e nessuna proposta")
    void aCancelAgainstTheRulesIsWithheld() {
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.of(new OneShotCoach.Said(
                "Buongiorno 🌧️ Visto il fastidio agli ischiocrurali, oggi annulla la Forza, senza spostarla.\nCANCEL: 1", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any(), any(), any());
        verify(chat, never()).proposeCancelsFromTheDay(any(), any());
        verify(claims).release(ATHLETE, "DAY_CLOSE", "2026-11-27");
    }

    @Test
    @DisplayName("un testo fermato si richiede subito, con il perché, e il secondo arriva in chat (Luca, 07/12: la sera senza messaggio)")
    void aWithheldEveningIsAskedAgainWithTheReason() {
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(
                Optional.of(new OneShotCoach.Said("Buonanotte 🌙 Col ginocchio che tira, domani salta la Forza.", null)),
                Optional.of(new OneShotCoach.Said("Buonanotte 🌙 Col ginocchio che tira, domani la Forza più leggera.", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        ArgumentCaptor<String> rulesSent = ArgumentCaptor.forClass(String.class);
        verify(coach, org.mockito.Mockito.times(2)).writeForTheChat(eq(ATHLETE), eq("day-close"), rulesSent.capture(),
                anyString());
        assertThat(rulesSent.getAllValues().get(0)).doesNotContain("REFUSED");
        assertThat(rulesSent.getAllValues().get(1)).as("il secondo tentativo sa cosa è stato fermato")
                .contains("YOUR PREVIOUS DRAFT WAS REFUSED").contains("\"salta la Forza\"");
        verify(chat).fromTheCoach(ATHLETE, "Buonanotte 🌙 Col ginocchio che tira, domani la Forza più leggera.", List.of(), null,
                ChatMessage.OfTheDay.CLOSING, null);
        verify(claims, never()).release(ATHLETE, "DAY_CLOSE", "2026-11-27");
    }

    @Test
    @DisplayName("fermato due volte, la sera resta senza: mai più dei due tentativi del giorno")
    void neverMoreThanTheDaysAttempts() {
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(
                Optional.of(new OneShotCoach.Said("Buonanotte 🌙 Domani annulla la Forza.", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(coach, org.mockito.Mockito.times((int) DayBookends.ATTEMPTS_PER_DAY)).writeForTheChat(eq(ATHLETE),
                eq("day-close"), anyString(), anyString());
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any(), any(), any());
        verify(claims).release(ATHLETE, "DAY_CLOSE", "2026-11-27");
    }

    @Test
    @DisplayName("un tentativo già fatto oggi: il testo fermato non si richiede, mai più di due chiamate al giorno")
    void aDayWithOneAttemptLeftAsksOnce() {
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.serviceCallsSince(eq(ATHLETE), eq("day-close"), any())).thenReturn(1L);
        bookends = withBudget(budget);
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(
                Optional.of(new OneShotCoach.Said("Buonanotte 🌙 Domani annulla la Forza.", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString());
    }

    @Test
    @DisplayName("una risposta vuota non si richiede subito: è il fornitore, non le regole")
    void anEmptyAnswerIsNotAskedAgainAtOnce() {
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.empty());

        assertThat(bookends.writeDueFor(ATHLETE)).isFalse();

        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString());
    }

    @Test
    @DisplayName("fermato un «salta», la seconda domanda vieta di annullare e lascia il consiglio di alleggerire")
    void aRefusedCancelKeepsTheLighterAdvice() {
        assertThat(DayBookends.refused("salta la Forza")).contains("cancel or skip").contains("saltare")
                .contains("may still advise making a session lighter").doesNotContain("alleggerire");
    }

    @Test
    @DisplayName("alleggerire si può anche con le sedute che le regole tengono (Luca, 08/12): il messaggio arriva")
    void easingIsAdvice() {
        rules(Verdict.KEEP, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.of(
                new OneShotCoach.Said("Buonanotte 🌙 Col ginocchio che tira, domani tieni i carichi più leggeri.", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString());
        verify(chat).fromTheCoach(eq(ATHLETE), eq("Buonanotte 🌙 Col ginocchio che tira, domani tieni i carichi più leggeri."),
                any(), any(), any(), any());
        assertThat(DayBookends.SESSION_RULES).as("il prompt lo permette").contains("You may advise making a session lighter")
                .doesNotContain("Never advise cancelling, skipping or making lighter")
                .as("ma non quella che l'atleta ha tenuto").contains("do not bring it up again as something to cancel or make lighter");
    }

    @Test
    @DisplayName("le regole alleggeriscono oggi e tengono domani: «CANCEL: 1» non propone niente, il numero non esiste")
    void onlyWhatTheRulesCancelIsNumbered() {
        rules(Verdict.EASE, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString())).thenReturn(Optional.of(new OneShotCoach.Said(
                "Buongiorno ☀️ Oggi la Forza più leggera, domani come da piano.\nCANCEL: 1", null)));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        verify(chat, never()).proposeCancelsFromTheDay(any(), any());
        assertThat(DayBookends.againstTheRules("Riduci il carico di oggi.", List.of(
                new One(TODAY_GYM, FRIDAY, SportType.STRENGTH, SessionKind.STRENGTH, Verdict.KEEP, 0, -1, false))))
                .as("alleggerire è un consiglio, dall'08/12").isNull();
        assertThat(DayBookends.againstTheRules("Oggi la soglia resta annullata: riposa.", List.of(
                new One(TODAY_GYM, FRIDAY, SportType.STRENGTH, SessionKind.STRENGTH, Verdict.KEEP, 0, -1, false))))
                .as("una seduta già tolta si racconta").isNull();
    }

    @Test
    @DisplayName("una seduta tenuta con «No» e niente di nuovo: non si numera, e annullarla è contro le regole")
    void aKeptSessionStaysKept() {
        One kept = new One(TODAY_GYM, FRIDAY, SportType.STRENGTH, SessionKind.STRENGTH, Verdict.CANCEL, 7, 7, false);
        One worse = new One(TODAY_GYM, FRIDAY, SportType.STRENGTH, SessionKind.STRENGTH, Verdict.CANCEL, 8, 7, false);
        assertThat(kept.mayCancel()).isFalse();
        assertThat(worse.mayCancel()).as("il dolore è salito dopo il No: è cambiato").isTrue();
        when(verdicts.of(eq(ATHLETE), any())).thenReturn(List.of(kept));

        DayBookends.DaySessions block = bookends.sessionsFor(ATHLETE, new AthleteNow(ROME, FRIDAY, LocalTime.of(20, 5)));

        assertThat(block.numbered()).isEmpty();
        assertThat(block.text()).contains("today, STRENGTH, STRENGTH: keep it as planned (kept by the athlete");
        assertThat(DayBookends.againstTheRules("Oggi annulla la Forza.", block.ruled())).isNotNull();
    }

    /**
     * Fino al 01/12 il blocco portava anche il messaggio della giornata di prima («YOUR PREVIOUS DAY MESSAGE»): il buongiorno
     * del modello leggeva la buonanotte di ieri, e viceversa. Il buongiorno di Java non consiglia niente, e la riga è andata.
     */
    @Test
    @DisplayName("la buonanotte riceve le regole di ogni seduta, e non più un messaggio di prima")
    void theMessageReadsTheRules() {
        rules(Verdict.CANCEL, Verdict.KEEP);
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-close"), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Buonanotte 🌙", null)));

        bookends.writeDueFor(ATHLETE);

        ArgumentCaptor<String> rules = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).writeForTheChat(eq(ATHLETE), eq("day-close"), rules.capture(), context.capture());
        assertThat(rules.getValue()).contains("CANCEL:").contains("The app decides").doesNotContain("YOUR PREVIOUS DAY MESSAGE");
        assertThat(context.getValue()).contains("THE APP'S RULES FOR TODAY'S AND TOMORROW'S SESSIONS")
                .contains("- 1. today, STRENGTH, STRENGTH: cancel it")
                .contains("- tomorrow, STRENGTH, STRENGTH: keep it as planned")
                .doesNotContain("YOUR PREVIOUS DAY MESSAGE");
        assertThat(DayBookends.cut("Testo.\n**CANCEL:** 2").numbers()).containsExactly(2);
        assertThat(DayBookends.cut("Testo.\n**CANCEL:** 2").text()).isEqualTo("Testo.");
    }
}
