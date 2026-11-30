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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import app.myono.dto.AthleteNow;
import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.model.ChatConversation;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * «Com'è adesso?» scritto dal coach da solo (16/11, la strada (c) di Luca): un dolore senza un numero nuovo da due giorni, un
 * infortunio a ogni finestra del suo tipo (sette finché non è letta), una volta per finestra, al più una carta al giorno, e
 * per ultima nel giro.
 */
class APainIsAskedHowItIsNowTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 16);
    private static final UUID ATHLETE = UUID.randomUUID();

    private static PainReport hamstring(int daysAgo) {
        return new PainReport(BodyArea.HAMSTRINGS, BodyArea.Side.LEFT, 6, TODAY.minusDays(10),
                TODAY.minusDays(daysAgo).atTime(19, 0).atZone(ROME).toInstant());
    }

    /** Due giorni (Luca, 16/11: «2 giorni per un dolore»; il mock ne aveva tre). */
    @Test
    @DisplayName("un dolore si chiede dopo due giorni senza un numero nuovo, una volta per finestra")
    void aPainAfterTwoQuietDays() {
        assertThat(CoachNudges.painCheckDue(List.of(hamstring(1)), List.of(), TODAY, ROME, subject -> false)).isEmpty();

        var due = CoachNudges.painCheckDue(List.of(hamstring(2)), List.of(), TODAY, ROME, subject -> false).orElseThrow();
        assertThat(due.area()).isEqualTo(BodyArea.HAMSTRINGS);
        assertThat(due.side()).isEqualTo(BodyArea.Side.LEFT);
        assertThat(due.subject()).isEqualTo("dolore:HAMSTRINGS:LEFT:2026-11-14:1");

        assertThat(CoachNudges.painCheckDue(List.of(hamstring(2)), List.of(), TODAY, ROME,
                due.subject()::equals)).as("già chiesto in questa finestra").isEmpty();
        assertThat(CoachNudges.painCheckDue(List.of(hamstring(4)), List.of(), TODAY, ROME, subject -> false).orElseThrow()
                .subject()).as("due giorni dopo, la finestra dopo").endsWith(":2");
    }

    @Test
    @DisplayName("un infortunio si chiede dopo sette giorni dall'inizio; fra i due, quello fermo da più giorni")
    void anInjuryAfterAWeek() {
        AthleteInjury soleus = new AthleteInjury(ATHLETE, "Soleo destro", TODAY.minusDays(6), null);
        assertThat(CoachNudges.painCheckDue(List.of(), List.of(soleus), TODAY, ROME, subject -> false)).isEmpty();

        AthleteInjury knee = new AthleteInjury(ATHLETE, "Ginocchio destro", TODAY.minusDays(8), null);
        var due = CoachNudges.painCheckDue(List.of(hamstring(4)), List.of(knee), TODAY, ROME, subject -> false)
                .orElseThrow();
        assertThat(due.injuryId()).isEqualTo(knee.getId());
        assertThat(due.subject()).isEqualTo("infortunio:" + knee.getId() + ":7:1");
        assertThat(CoachNudges.painCheckDue(List.of(hamstring(4)), List.of(knee), TODAY, ROME, due.subject()::equals)
                .orElseThrow().area()).as("l'infortunio già chiesto: il dolore").isEqualTo(BodyArea.HAMSTRINGS);
    }

    /**
     * La finestra di un infortunio la legge il coach dal tipo (Luca, 16/11: «inutile chiedere dopo 7 giorni per una frattura»):
     * letta sul nome e sulla nota di adesso vale lei; cambiato il nome, si torna a sette finché non si rilegge.
     */
    @Test
    @DisplayName("una frattura letta a 28 giorni non si chiede all'ottavo giorno, sì al ventottesimo; cambiato il nome, sette")
    void aFractureWaitsItsWindow() {
        AthleteInjury fracture = new AthleteInjury(ATHLETE, "Frattura del quinto metatarso", TODAY.minusDays(8), null);
        fracture.readCheckInterval((short) 28, app.myono.model.InjuryNature.SIMPLE_FRACTURE, AthleteInjury.fingerprintOf("Frattura del quinto metatarso", null));
        assertThat(CoachNudges.painCheckDue(List.of(), List.of(fracture), TODAY, ROME, subject -> false)).isEmpty();

        AthleteInjury later = new AthleteInjury(ATHLETE, "Frattura del quinto metatarso", TODAY.minusDays(28), null);
        later.readCheckInterval((short) 28, app.myono.model.InjuryNature.SIMPLE_FRACTURE, AthleteInjury.fingerprintOf("Frattura del quinto metatarso", null));
        assertThat(CoachNudges.painCheckDue(List.of(), List.of(later), TODAY, ROME, subject -> false).orElseThrow()
                .subject()).isEqualTo("infortunio:" + later.getId() + ":28:1");

        AthleteInjury renamed = new AthleteInjury(ATHLETE, "Contrattura al polpaccio", TODAY.minusDays(8), null);
        renamed.readCheckInterval((short) 28, app.myono.model.InjuryNature.SIMPLE_FRACTURE, AthleteInjury.fingerprintOf("Frattura del quinto metatarso", null));
        assertThat(renamed.checkIntervalIsCurrent()).isFalse();
        assertThat(CoachNudges.painCheckDue(List.of(), List.of(renamed), TODAY, ROME, subject -> false))
                .as("la lettura era di un altro nome: sette").isPresent();
    }

    private final org.springframework.context.ApplicationEventPublisher events =
            mock(org.springframework.context.ApplicationEventPublisher.class);

    @Test
    @DisplayName("la carta va in attesa e si scrive la domanda di Java; al più una al giorno; una proposta aperta la ferma")
    void oneCardADay() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        CoachOperations operations = mock(CoachOperations.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        UUID conversation = UUID.randomUUID();
        when(chat.conversationOf(ATHLETE, null)).thenReturn(new ChatConversation(conversation, ATHLETE, "chat"));
        when(pains.open(ATHLETE)).thenReturn(List.of(hamstring(3)));
        AthleteInjury unread = new AthleteInjury(ATHLETE, "Distorsione caviglia", TODAY.minusDays(2), null);
        when(history.openInjuries(ATHLETE)).thenReturn(List.of(unread));
        when(claims.claim(eq(ATHLETE), eq("PAIN_CHECK"), anyString())).thenReturn(true);
        when(operations.proposePainCheck(ATHLETE, conversation, BodyArea.HAMSTRINGS, BodyArea.Side.LEFT, null))
                .thenReturn(Optional.of("Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?"));
        CoachNudges nudges = new CoachNudges(claims, chat, mock(AthleteClock.class), pains,
                mock(RacesWaitingForAResult.class), mock(HealthSleepService.class), mock(DailyCheckInService.class),
                mock(app.myono.repository.NutritionEntryRepository.class),
                mock(app.myono.repository.PlannedSessionRepository.class), AStaleYesNeverReachesTheModelTest.bundle(),
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
        nudges.setPainChecks(providing(operations), providing(history), events);
        AthleteNow now = new AthleteNow(ROME, TODAY, LocalTime.of(9, 0));

        assertThat(nudges.askHowItIsNow(ATHLETE, now)).isEqualTo(1);
        verify(chat).fromTheCoach(ATHLETE, "Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?", List.of(),
                null);
        verify(claims).claim(ATHLETE, "PAIN_CHECK", "giorno:2026-11-16");
        verify(events).publishEvent(new app.myono.event.InjuryToRead(ATHLETE, unread.getId()));

        when(claims.taken(ATHLETE, "PAIN_CHECK", "giorno:2026-11-16")).thenReturn(true);
        assertThat(nudges.askHowItIsNow(ATHLETE, now)).as("una al giorno").isZero();

        when(claims.taken(ATHLETE, "PAIN_CHECK", "giorno:2026-11-16")).thenReturn(false);
        when(operations.proposePainCheck(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(nudges.askHowItIsNow(ATHLETE, now)).as("un'altra proposta aperta").isZero();
        verify(claims).release(ATHLETE, "PAIN_CHECK", "dolore:HAMSTRINGS:LEFT:2026-11-13:1");
        verify(chat, org.mockito.Mockito.times(1)).fromTheCoach(any(), anyString(), any(), any());
        verify(claims, never()).claim(ATHLETE, "PAIN_CHECK", "giorno:2026-11-17");
    }

    /**
     * La revisione del 16/11: il soggetto restava preso per tutta la finestra, e una carta lasciata indietro non tornava (un
     * infortunio letto a 28 giorni, per quattro settimane); e il giro chiedeva {@code coach_nudges} una volta per dovuto.
     */
    @Test
    @DisplayName("una query sola per i soggetti dei dovuti; una carta lasciata indietro torna il giorno dopo, e solo lei")
    void aCardLeftBehindComesBackTheNextDay() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        CoachOperations operations = mock(CoachOperations.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        UUID conversation = UUID.randomUUID();
        when(chat.conversationOf(ATHLETE, null)).thenReturn(new ChatConversation(conversation, ATHLETE, "chat"));
        when(pains.open(ATHLETE)).thenReturn(List.of(hamstring(3)));
        AthleteInjury knee = new AthleteInjury(ATHLETE, "Ginocchio destro", TODAY.minusDays(8), null);
        when(history.openInjuries(ATHLETE)).thenReturn(List.of(knee));
        String pain = "dolore:HAMSTRINGS:LEFT:2026-11-13:1";
        String injury = "infortunio:" + knee.getId() + ":7:1";
        when(claims.takenAmong(eq(ATHLETE), eq("PAIN_CHECK"), any())).thenReturn(java.util.Set.of(pain, injury));
        when(claims.claim(eq(ATHLETE), eq("PAIN_CHECK"), anyString())).thenReturn(true);
        when(operations.unansweredPainCheck(eq(ATHLETE), eq(conversation), any())).thenReturn(Optional.empty());
        when(operations.proposePainCheck(ATHLETE, conversation, BodyArea.HAMSTRINGS, BodyArea.Side.LEFT, null))
                .thenReturn(Optional.of("Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?"));
        CoachNudges nudges = new CoachNudges(claims, chat, mock(AthleteClock.class), pains,
                mock(RacesWaitingForAResult.class), mock(HealthSleepService.class), mock(DailyCheckInService.class),
                mock(app.myono.repository.NutritionEntryRepository.class),
                mock(app.myono.repository.PlannedSessionRepository.class), AStaleYesNeverReachesTheModelTest.bundle(),
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
        nudges.setPainChecks(providing(operations), providing(history), events);
        AthleteNow now = new AthleteNow(ROME, TODAY, LocalTime.of(9, 0));

        assertThat(nudges.askHowItIsNow(ATHLETE, now)).as("tutti e due già chiesti, nessuna carta indietro").isZero();
        verify(claims).takenAmong(ATHLETE, "PAIN_CHECK", List.of(injury, pain));
        verify(claims, never()).taken(ATHLETE, "PAIN_CHECK", pain);
        verify(claims, never()).taken(ATHLETE, "PAIN_CHECK", injury);

        when(operations.unansweredPainCheck(eq(ATHLETE), eq(conversation), any()))
                .thenReturn(Optional.of(new CoachOperations.PainCheckPayload("HAMSTRINGS", "LEFT", null)));
        assertThat(nudges.askHowItIsNow(ATHLETE, now)).as("la carta del femorale, lasciata indietro ieri").isEqualTo(1);
        verify(claims).release(ATHLETE, "PAIN_CHECK", pain);
        verify(claims, never()).release(ATHLETE, "PAIN_CHECK", injury);
        verify(chat).fromTheCoach(ATHLETE, "Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?", List.of(),
                null);
    }

    /**
     * Per ultima nel giro: un messaggio scritto dopo la carta la lascerebbe indietro, senza i bottoni
     * (CoachPendingActions.passedOver). Qui la notte corta e la carta nello stesso giro.
     */
    @Test
    @DisplayName("nel giro la carta è l'ultima cosa che il coach scrive")
    void theCardComesLast() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        AthleteClock clock = mock(AthleteClock.class);
        HealthSleepService sleep = mock(HealthSleepService.class);
        CoachOperations operations = mock(CoachOperations.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        UUID conversation = UUID.randomUUID();
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ROME, TODAY, LocalTime.of(9, 0)));
        when(clock.dayOfEating(ROME)).thenReturn(TODAY);
        when(sleep.nightForTheCondition(ATHLETE, TODAY)).thenReturn(Optional.of(300));
        when(chat.conversationOf(ATHLETE, null)).thenReturn(new ChatConversation(conversation, ATHLETE, "chat"));
        when(pains.open(ATHLETE)).thenReturn(List.of(hamstring(3)));
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(claims.claim(eq(ATHLETE), anyString(), anyString())).thenReturn(true);
        when(operations.proposePainCheck(ATHLETE, conversation, BodyArea.HAMSTRINGS, BodyArea.Side.LEFT, null))
                .thenReturn(Optional.of("Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?"));
        CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, mock(RacesWaitingForAResult.class), sleep,
                mock(DailyCheckInService.class), mock(app.myono.repository.NutritionEntryRepository.class),
                mock(app.myono.repository.PlannedSessionRepository.class), AStaleYesNeverReachesTheModelTest.bundle(),
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
        nudges.setPainChecks(providing(operations), providing(history), events);

        assertThat(nudges.catchUp(ATHLETE, java.util.Locale.ITALIAN)).isEqualTo(2);

        var order = org.mockito.Mockito.inOrder(chat);
        order.verify(chat).fromTheCoach(eq(ATHLETE), org.mockito.ArgumentMatchers.startsWith("Stanotte"), any(), any());
        order.verify(chat).fromTheCoach(eq(ATHLETE), eq("Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?"),
                eq(List.of()), any());
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providing(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(bean);
        return provider;
    }
}
