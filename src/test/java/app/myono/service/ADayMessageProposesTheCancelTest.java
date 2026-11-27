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
import app.myono.dto.PlannedSessionView;
import app.myono.model.ChatMessage;
import app.myono.model.CoachTone;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.DayBookends.Moment;

/**
 * Il buongiorno e la buonasera che consigliano di annullare una seduta la propongono, con la carta, e sanno cosa è già stato
 * proposto e detto (27/11).
 *
 * <p>Segnalato così: <i>«consiglia in alcuni posti di annullare sedute, in altri le considera da fare; il consiglio di
 * annullare sedute non ha un'azione con anteprima, come invece c'è per abbassarle»</i>. Alle 20:04 del 26/11 la buonasera
 * diceva la forza di domani da fare; alle 08:05 il buongiorno «oggi annulla la Forza [...] cancella anche quella di domani», in
 * prosa, senza niente da toccare sotto. Ogni messaggio decideva da capo, senza sapere cosa aveva detto l'altro.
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
    private PlannedSessionService planned;
    private app.myono.repository.ChatMessageRepository messages;
    private DayBookends bookends;

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ROME, FRIDAY, LocalTime.of(8, 5)));
        claims = mock(CoachNudgeRepository.class);
        when(claims.claim(any(), anyString(), anyString())).thenReturn(true);
        when(claims.takenAmong(any(), anyString(), any())).thenReturn(Set.of());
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
        messages = mock(app.myono.repository.ChatMessageRepository.class);
        when(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(),
                any(), anyString(), any())).thenReturn(Optional.empty());
        bookends = new DayBookends(mock(UserActivitySummaryRepository.class), clock, claims, coach, chat, users, checkIns,
                followUps, mock(AiBudgetGuard.class), mock(org.springframework.context.ApplicationEventPublisher.class),
                messages, mock(HealthSleepService.class), true);
        planned = mock(PlannedSessionService.class);
        bookends.setPlannedSessions(planned);
        when(planned.plannedBetween(ATHLETE, FRIDAY, FRIDAY.plusDays(1))).thenReturn(List.of(
                gym(TODAY_GYM, FRIDAY, PlannedStatus.PLANNED), gym(TOMORROW_GYM, FRIDAY.plusDays(1), PlannedStatus.PLANNED)));
    }

    private static PlannedSessionView gym(UUID id, LocalDate day, PlannedStatus status) {
        return new PlannedSessionView(id, SportType.STRENGTH, day, null, null, null, null, "Forza", null, status, null, null,
                SessionKind.STRENGTH);
    }

    @Test
    @DisplayName("«CANCEL: 1, 2» sotto il buongiorno: la riga non si legge in chat, e le due sedute diventano la proposta con la carta")
    void theCancelBecomesAProposal() {
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString())).thenReturn(Optional.of(
                "Buongiorno 🌧️ Oggi annulla la Forza, e domani anche.\n\nCANCEL: 1, 2"));
        when(chat.proposeCancelsFromTheDay(ATHLETE, List.of(TODAY_GYM, TOMORROW_GYM))).thenReturn(true);

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        verify(chat).fromTheCoach(ATHLETE, "Buongiorno 🌧️ Oggi annulla la Forza, e domani anche.", List.of(), null,
                ChatMessage.OfTheDay.OPENING);
        verify(chat).proposeCancelsFromTheDay(ATHLETE, List.of(TODAY_GYM, TOMORROW_GYM));
        verify(claims).claim(ATHLETE, "DAY_OPEN", DayBookends.CANCEL_SUBJECT + TODAY_GYM);
        verify(claims).claim(ATHLETE, "DAY_OPEN", DayBookends.CANCEL_SUBJECT + TOMORROW_GYM);
    }

    @Test
    @DisplayName("senza la riga, o con un numero fuori dalla lista, nessuna proposta")
    void noLineNoProposal() {
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString()))
                .thenReturn(Optional.of("Buongiorno ☀️ Oggi la Forza va bene.\nCANCEL: 7"));

        assertThat(bookends.writeDueFor(ATHLETE)).isTrue();

        verify(chat).fromTheCoach(ATHLETE, "Buongiorno ☀️ Oggi la Forza va bene.", List.of(), null,
                ChatMessage.OfTheDay.OPENING);
        verify(chat, never()).proposeCancelsFromTheDay(any(), any());
    }

    @Test
    @DisplayName("il messaggio dopo sa cosa è stato proposto e risposto, e legge il messaggio di prima")
    void theNextMessageKnowsWhatWasDecided() {
        when(claims.takenAmong(eq(ATHLETE), eq("DAY_CLOSE"), any()))
                .thenReturn(Set.of(DayBookends.CANCEL_SUBJECT + TODAY_GYM));
        ChatMessage evening = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), ATHLETE, ChatMessage.Role.ASSISTANT,
                "Buonasera 🌙 Domani la forza: evita il pendulum squat.");
        when(messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(ATHLETE), eq(ChatMessage.Role.ASSISTANT), eq(ChatMessage.markOf(ChatMessage.OfTheDay.CLOSING)), any()))
                .thenReturn(Optional.of(evening));
        when(coach.writeForTheChat(eq(ATHLETE), eq("day-open"), anyString(), anyString()))
                .thenReturn(Optional.of("Buongiorno ☀️"));

        bookends.writeDueFor(ATHLETE);

        ArgumentCaptor<String> rules = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).writeForTheChat(eq(ATHLETE), eq("day-open"), rules.capture(), context.capture());
        assertThat(rules.getValue()).contains("CANCEL:").contains("WHAT IS ALREADY DECIDED").contains("YOUR PREVIOUS DAY MESSAGE");
        assertThat(context.getValue())
                .contains("SESSIONS YOU CAN PROPOSE TO CANCEL").contains("1. today, STRENGTH").contains("2. tomorrow, STRENGTH")
                .contains("WHAT IS ALREADY DECIDED ABOUT THESE SESSIONS")
                .contains("today, STRENGTH, STRENGTH: you proposed to cancel it in an evening message; the athlete has not "
                        + "confirmed it: it is still to do")
                .contains("YOUR PREVIOUS DAY MESSAGE (last evening)").contains("evita il pendulum squat")
                .as("niente parole dell'atleta fuori dal suo blocco: il nome della scheda no").doesNotContain("Forza");
    }

    @Test
    @DisplayName("la risposta al check-up e il messaggio sul sonno non propongono niente")
    void onlyTheOpeningAndTheClosing() {
        assertThat(bookends.rulesFor(ATHLETE, Moment.CHECKUP)).doesNotContain("CANCEL:");
        assertThat(bookends.rulesFor(ATHLETE, Moment.SLEEP)).doesNotContain("CANCEL:");
        assertThat(bookends.sessionsFor(ATHLETE, new AthleteNow(ROME, FRIDAY, LocalTime.of(9, 0)), Moment.CHECKUP).text())
                .isEmpty();
        assertThat(DayBookends.cut("Testo.\n**CANCEL:** 2").numbers()).containsExactly(2);
        assertThat(DayBookends.cut("Testo.\n**CANCEL:** 2").text()).isEqualTo("Testo.");
    }
}
