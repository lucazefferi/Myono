package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.PlannedSessionForm;
import app.myono.event.OtherSportNamed;
import app.myono.model.BodyArea;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.EffortRepository;
import app.myono.repository.NamedSportLoadRepository;
import app.myono.repository.NamedSportLoadRepository.Stored;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.service.SessionLoads.Intensity;
import app.myono.service.SessionLoads.Region;

/**
 * Il difetto del 14/11, con le parole di Luca, quindici anni di motocross: il coach gli scrive «Domani hai motocross: pur
 * essendo un carico leggero per le gambe, controlla il ginocchio destro», e lui <i>«In motocross ti assicuro che è tutto
 * tranne un carico leggero per le gambe, è devastante. Voglio capire perché ha interpretato il motocross come un'attività
 * di carico leggero»</i>.
 *
 * <p>Il perché: ogni «Altro» contava come la corsa (09/11), una corsa non dura è «legs light», e quella riga arrivava al
 * coach sotto al nome «Motocross». Ora il nome si legge una volta, in un vocabolario chiuso, e la lettura la usano tutti i
 * conti di Java ({@link NamedSports}, {@link SportNameReader}).
 *
 * <p>Il modello qui è finto e dice quello che un preparatore direbbe del motocross: gambe pesanti, busto e core medi, una
 * seduta dura. Quello che si prova è cosa ne fa Java.
 */
class ANamedSportIsReadOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 14);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    /** Quello che il modello finto risponde per il motocross. */
    private static final String MOTOCROSS = "{\"sport\":true,\"legs\":\"HEAVY\",\"upperBody\":\"MODERATE\","
            + "\"core\":\"MODERATE\",\"hardSession\":true,\"effort\":\"VIGOROUS\"}";

    /** La tabella, in memoria: per atleta e per chiave, e chi arriva secondo non scrive. */
    private static final class InMemory extends NamedSportLoadRepository {
        private final Map<String, Stored> rows = new HashMap<>();

        InMemory() {
            super(null);
        }

        @Override
        public Map<String, Stored> findByUserIdAndNameKeyIn(UUID userId, Collection<String> keys) {
            Map<String, Stored> found = new LinkedHashMap<>();
            keys.forEach(key -> Optional.ofNullable(rows.get(userId + ":" + key)).ifPresent(row -> found.put(key, row)));
            return found;
        }

        @Override
        public boolean writeOnce(UUID userId, String key, Stored read) {
            return rows.putIfAbsent(userId + ":" + key, read) == null;
        }
    }

    private final InMemory table = new InMemory();
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final NamedSports namedSports = new NamedSports(table, events);

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final ChatClient model = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
    private final SportNameReader reader = new SportNameReader(coach, budget, table, app.myono.TestJson.mapper());

    /** Un modello che c'è, con il tetto che lascia passare, e che risponde {@code reply}. */
    private void theModelAnswers(String reply) {
        when(coach.withoutTools()).thenReturn(Optional.of(model));
        when(budget.tryAcquireCallSlot(ATHLETE)).thenReturn(true);
        when(budget.reserveService(ATHLETE, "sport-name"))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(model.prompt().options(any(org.springframework.ai.chat.prompt.ChatOptions.Builder.class))
                .system(anyString()).user(anyString()).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
    }

    private static PlannedSession motocross(LocalDate day) {
        PlannedSession row = new PlannedSession(ATHLETE);
        row.describe(SportType.OTHER, day, null, null, (short) 90, null, null);
        row.nameTheSport("Motocross");
        return row;
    }

    /** Il blocco «oggi e domani» del coach, con le letture dei nomi vere e il resto finto. */
    private String theCoachReads(PlannedSession... rows) {
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(rows));
        SessionLoads loads = mock(SessionLoads.class);
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of());
        ScheduledSessions scheduled = new ScheduledSessions(planned, mock(TrainingPlanService.class), loads,
                mock(ExerciseTrends.class), mock(WorkoutSessionRepository.class),
                mock(app.myono.repository.TrainingPlanRepository.class), namedSports);
        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, List.of());
        return text.toString();
    }

    @Test
    @DisplayName("il motocross di domani non è più «legs light»: il coach legge gambe pesanti, busto e core medi")
    void motocrossIsNotALightLoadForTheLegs() {
        theModelAnswers(MOTOCROSS);
        assertThat(reader.read(ATHLETE, "Motocross")).isTrue();

        String block = theCoachReads(motocross(TODAY.plusDays(1)));

        assertThat(block).contains("OTHER: \"Motocross\"")
                .contains("loads: legs heavy, upper body moderate, core moderate")
                .doesNotContain("legs light")
                .contains(ScheduledSessions.OWN_SPORT_READ);
    }

    @Test
    @DisplayName("senza una lettura resta la regola della corsa, il coach giudica il nome da sé, e la lettura si chiede")
    void withoutAReadingTheRunRuleStays() {
        String block = theCoachReads(motocross(TODAY.plusDays(1)));

        assertThat(block).contains("loads: legs light").contains(ScheduledSessions.OWN_SPORT);
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Motocross"));
        assertThat(SessionLoads.ofSession(SportType.OTHER, null, null))
                .isEqualTo(SessionLoads.ofSession(SportType.RUNNING, null));
        assertThat(namedSports.metOf(ATHLETE, "Motocross")).as("il MET resta quello di «Altro», come la corsa").isEmpty();
    }

    @Test
    @DisplayName("un valore fuori dal vocabolario butta la lettura intera: non si scrive niente e resta la regola di prima")
    void aValueOutsideTheListIsDropped() {
        assertThat(reader.parse(MOTOCROSS)).contains(new Stored(true, "HEAVY", "MODERATE", "MODERATE", true, "VIGOROUS"));
        assertThat(reader.parse(MOTOCROSS.replace("\"HEAVY\"", "\"DEVASTATING\""))).as("un carico inventato").isEmpty();
        assertThat(reader.parse(MOTOCROSS.replace("\"VIGOROUS\"", "\"12 MET\""))).as("un numero al posto del valore").isEmpty();
        assertThat(reader.parse(MOTOCROSS.replace("\"hardSession\":true", "\"hardSession\":\"yes\""))).isEmpty();
        assertThat(reader.parse("{\"sport\":true,\"legs\":\"HEAVY\"}")).as("campi che mancano").isEmpty();
        assertThat(reader.parse("Motocross loads the legs heavily.")).as("non è JSON").isEmpty();
        assertThat(reader.parse(null)).isEmpty();
        assertThat(reader.parse(MOTOCROSS.replace("\"MODERATE\",\"core\"", "\"NONE\",\"core\"")))
                .as("NONE è un valore dell'elenco: niente carico").contains(
                        new Stored(true, "HEAVY", null, "MODERATE", true, "VIGOROUS"));

        theModelAnswers(MOTOCROSS.replace("\"HEAVY\"", "\"DEVASTATING\""));
        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();
        assertThat(table.rows).isEmpty();
        assertThat(theCoachReads(motocross(TODAY.plusDays(1)))).contains("loads: legs light");
    }

    @Test
    @DisplayName("un nome che non è uno sport si scrive come tale: resta la regola di prima, e non si richiede")
    void aNameThatIsNotASportIsRememberedAsSuch() {
        theModelAnswers("{\"sport\":false}");
        assertThat(reader.read(ATHLETE, "asdf qwerty")).isTrue();

        assertThat(namedSports.of(ATHLETE, "asdf qwerty")).isEmpty();
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("la lettura avviene una volta per nome: la seconda seduta, e lo stesso nome scritto diverso, non chiamano il modello")
    void theNameIsReadOnce() {
        theModelAnswers(MOTOCROSS);

        assertThat(reader.read(ATHLETE, "Motocross")).isTrue();
        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();
        assertThat(reader.read(ATHLETE, "  MOTOCROSS ")).isFalse();
        reader.onOtherSportNamed(new OtherSportNamed(ATHLETE, "motocross"));

        verify(budget, times(1)).reserveService(ATHLETE, "sport-name");
        assertThat(table.rows).hasSize(1);
        // E chi chiede la lettura la trova senza chiedere di leggerla di nuovo.
        assertThat(namedSports.of(ATHLETE, "motocross")).isPresent();
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("se il tetto rifiuta o il modello non c'è non si scrive niente, e non si riprova a ogni pagina")
    void aRefusalLeavesTheRuleOfBefore() {
        when(coach.withoutTools()).thenReturn(Optional.of(model));
        when(budget.tryAcquireCallSlot(ATHLETE)).thenReturn(true);
        when(budget.reserveService(ATHLETE, "sport-name"))
                .thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));

        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();
        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();

        assertThat(table.rows).isEmpty();
        verify(budget, times(1)).reserveService(ATHLETE, "sport-name");
        verify(budget, times(1)).releaseCallSlot(ATHLETE);
    }

    @Test
    @DisplayName("ogni conto usa la lettura: i distretti freschi, le zone di un dolore, il MET, la condizione")
    void everyCountUsesTheReading() {
        table.writeOnce(ATHLETE, "motocross", reader.parse(MOTOCROSS).orElseThrow());
        SportLoad read = namedSports.of(ATHLETE, "Motocross").orElseThrow();

        // I distretti: quelli letti, anche per una seduta che il calendario non chiama dura; e li vuole freschi.
        assertThat(SessionLoads.ofSession(SportType.OTHER, SessionKind.EASY_RUN, read).regions()).containsExactlyInAnyOrderEntriesOf(
                Map.of(Region.LOWER, Intensity.HEAVY, Region.UPPER, Intensity.MODERATE, Region.CORE, Intensity.MODERATE));
        assertThat(SessionLoads.wantsFresh(SportType.OTHER, SessionKind.EASY_RUN, null, read))
                .containsExactlyInAnyOrder(Region.LOWER, Region.UPPER, Region.CORE);
        assertThat(SessionLoads.ofSession(SportType.RUNNING, SessionKind.EASY_RUN, read)).as("la lettura è solo di «Altro»")
                .isEqualTo(SessionLoads.ofSession(SportType.RUNNING, SessionKind.EASY_RUN));

        // Le zone di un dolore: il ginocchio come per la corsa, e ora anche la spalla e la zona lombare.
        PainAdaptation.Planned session = new PainAdaptation.Planned(UUID.randomUUID(), SportType.OTHER, null, TODAY, null,
                (short) 90, null, null, null, "Motocross", read);
        assertThat(PainAdaptation.loadedBy(session)).contains(BodyArea.KNEE, BodyArea.SHOULDER, BodyArea.WRIST,
                BodyArea.LOWER_BACK, BodyArea.CORE);
        assertThat(PainAdaptation.loadedBy(new PainAdaptation.Planned(UUID.randomUUID(), SportType.OTHER, null, TODAY, null,
                (short) 90, null, null, null, "Motocross"))).as("senza lettura, le zone della corsa")
                .isEqualTo(PainAdaptation.loadedBy(SportType.RUNNING));

        // Il MET e il peso sulla condizione: i numeri sono di Java, dal valore letto.
        assertThat(namedSports.metOf(ATHLETE, "Motocross")).contains(SportLoad.Effort.VIGOROUS.met());
        assertThat(namedSports.metOf(ATHLETE, "padel")).as("una parola che Java conosce tiene il suo MET")
                .contains(new BigDecimal("7.0"));
        EffortRepository.Recent hour = new EffortRepository.Recent(UUID.randomUUID(), java.time.Instant.EPOCH, 3600, "other",
                null, null, null, null, "Motocross");
        assertThat(WorkoutCosts.costOf(hour, List.of(), Map.of(), null, read.effort().hourCost()).points())
                .isGreaterThan(WorkoutCosts.costOf(hour, List.of(), Map.of(), null).points());
    }

    @Test
    @DisplayName("programmare una seduta «Altro» chiede subito la lettura del nome; una corsa no")
    void schedulingASessionAsksForTheReading() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        PlannedSessionService planned = new PlannedSessionService(mock(PlannedSessionRepository.class),
                mock(ActivityRepository.class), mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));
        planned.setNamedSports(namedSports);
        String sunday = TODAY.plusDays(1).toString();

        assertThat(planned.schedule(ATHLETE, new PlannedSessionForm(sunday, null, "RUNNING", "8", null, null, null, null,
                null))).isNull();
        verify(events, never()).publishEvent(any(Object.class));

        assertThat(planned.schedule(ATHLETE, new PlannedSessionForm(sunday, null, "OTHER", null, "90", null, null, null,
                "Motocross"))).isNull();
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Motocross"));
    }
}
