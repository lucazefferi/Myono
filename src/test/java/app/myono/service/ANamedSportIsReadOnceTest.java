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
import app.myono.model.Activity;
import app.myono.model.BodyArea;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.EffortRepository;
import app.myono.repository.NamedSportLoadRepository;
import app.myono.repository.NamedSportLoadRepository.Stored;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.RecentTrainingRepository;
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
            + "\"core\":\"MODERATE\",\"hardSession\":true,\"effort\":\"VIGOROUS\",\"measuredByDistance\":true}";

    /** La tabella, in memoria: per atleta e per chiave, e chi arriva secondo non scrive. Conta le letture. */
    private static final class InMemory extends NamedSportLoadRepository {
        private final Map<String, Stored> rows = new HashMap<>();
        private int finds;

        InMemory() {
            super(null);
        }

        @Override
        public Map<String, Stored> findByUserIdAndNameKeyIn(UUID userId, Collection<String> keys) {
            finds++;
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
    private final AthleteClock clock = romeClock();
    private final ManualActivityService manual = mock(ManualActivityService.class);
    private final SportNameReader reader = new SportNameReader(coach, budget, table, app.myono.TestJson.mapper(), clock,
            namedSports, manual);

    private static AthleteClock romeClock() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        return clock;
    }

    /** Un modello che c'è, con il tetto che lascia passare. */
    private void theModelIsThere() {
        when(coach.withoutTools()).thenReturn(Optional.of(model));
        when(budget.tryAcquireCallSlot(ATHLETE)).thenReturn(true);
        when(budget.reserveService(ATHLETE, "sport-name"))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
    }

    /** Lo stesso, che risponde {@code reply}. */
    private void theModelAnswers(String reply) {
        theModelIsThere();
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

    private ScheduledSessions scheduled(PlannedSessionRepository planned, SessionLoads loads) {
        return new ScheduledSessions(planned, mock(TrainingPlanService.class), loads,
                mock(ExerciseTrends.class), mock(WorkoutSessionRepository.class),
                mock(app.myono.repository.TrainingPlanRepository.class), namedSports);
    }

    /** Il blocco «oggi e domani» del coach, con le letture dei nomi vere e il resto finto. */
    private String theCoachReads(PlannedSession... rows) {
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(rows));
        SessionLoads loads = mock(SessionLoads.class);
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of());
        StringBuilder text = new StringBuilder();
        scheduled(planned, loads).appendTo(text, ATHLETE, TODAY, ROME, List.of());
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

    /**
     * Il caso di Luca per intero: il motocross accanto a un'altra seduta dura per le gambe. Con «Altro» come la corsa non
     * dura non c'era nessun conflitto, da nessuna delle due parti.
     */
    /**
     * <b>La lettura arrivata rifà calorie e carico</b> (15/11, Luca: <i>«Se sport è riconosciuto stima sennò va bene come
     * corsa in soglia»</i>). Il primo motocross scritto a mano si salva come una corsa in soglia, perché il nome non è
     * ancora letto; quando la lettura arriva, chi l'ha scritta lo dice a chi ha salvato l'allenamento. Una volta sola, e
     * niente per un nome letto «non è uno sport», che resta in soglia.
     */
    @Test
    @DisplayName("la lettura scritta rifà calorie e carico degli allenamenti con quel nome; «non è uno sport» no")
    void theReadingThatLandsRepricesTheWorkouts() {
        theModelAnswers(MOTOCROSS);
        assertThat(reader.read(ATHLETE, "Motocross")).isTrue();
        verify(manual).repriceFromTheName(ATHLETE, "Motocross", NamedSports.loadOf(reader.parse(MOTOCROSS).orElseThrow())
                .orElseThrow());

        theModelAnswers("{\"sport\":false}");
        assertThat(reader.read(ATHLETE, "Pippo")).isTrue();
        verify(manual, never()).repriceFromTheName(eq(ATHLETE), eq("Pippo"), any());
    }

    @Test
    @DisplayName("il conflitto si dice nei due versi: il motocross oggi prima delle ripetute, e la palestra di gambe prima del motocross")
    void theClashIsSaidBothWays() {
        table.writeOnce(ATHLETE, "motocross", reader.parse(MOTOCROSS).orElseThrow());
        PlannedSession intervals = new PlannedSession(ATHLETE);
        intervals.describe(SportType.RUNNING, TODAY.plusDays(1), null, new BigDecimal("8"), null, null, null);
        intervals.classify(SessionKind.QUALITY);

        assertThat(theCoachReads(motocross(TODAY), intervals)).as("oggi il motocross carica pesante le gambe delle ripetute")
                .contains("CLASH: tomorrow's session wants fresh legs");

        UUID legsCard = UUID.randomUUID();
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, TODAY, null, null, (short) 60, legsCard, null);
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(gym, motocross(TODAY.plusDays(1))));
        SessionLoads loads = mock(SessionLoads.class);
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of(legsCard, new SessionLoads.Load(
                Map.of(Region.LOWER, Intensity.HEAVY), Map.of(), List.of(), true)));
        StringBuilder text = new StringBuilder();
        scheduled(planned, loads).appendTo(text, ATHLETE, TODAY, ROME, List.of());
        assertThat(text.toString()).as("il motocross di domani vuole fresche le gambe che la palestra di oggi carica")
                .contains("CLASH: tomorrow's session wants fresh legs");
    }

    @Test
    @DisplayName("l'impronta del blocco cambia quando la lettura arriva: i riquadri della Home scritti prima si riscrivono")
    void theFingerprintMovesWhenTheReadingArrives() {
        ScheduledSessions scheduled = scheduled(mock(PlannedSessionRepository.class), mock(SessionLoads.class));
        List<PlannedSession> tomorrow = List.of(motocross(TODAY.plusDays(1)));

        String before = scheduled.fingerprint(ATHLETE, tomorrow);
        assertThat(scheduled.fingerprint(ATHLETE, tomorrow)).as("senza novità resta ferma").isEqualTo(before);

        // La lettura arriva dal lettore, come in produzione: è lui a dire a NamedSports che il nome adesso c'è.
        theModelAnswers(MOTOCROSS);
        assertThat(reader.read(ATHLETE, "Motocross")).isTrue();
        assertThat(scheduled.fingerprint(ATHLETE, tomorrow)).isNotEqualTo(before);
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
    @DisplayName("un nome non letto si chiede una volta, non una per ogni conto che lo cerca")
    void oneRequestForAName() {
        namedSports.of(ATHLETE, "Motocross");
        namedSports.of(ATHLETE, List.of("motocross", "MOTOCROSS"));
        namedSports.metOf(ATHLETE, "Motocross");
        theCoachReads(motocross(TODAY.plusDays(1)));

        verify(events, times(1)).publishEvent(any(Object.class));
        assertThat(table.finds).as("e la tabella si legge una volta: la Home non paga una lettura per conto").isEqualTo(1);

        UUID another = UUID.randomUUID();
        namedSports.of(another, "Motocross");
        verify(events).publishEvent(new OtherSportNamed(another, "Motocross"));
    }

    @Test
    @DisplayName("un valore fuori dal vocabolario non lascia nessun valore: il nome resta «non letto» e vale la regola di prima")
    void aValueOutsideTheListIsDropped() {
        assertThat(reader.parse(MOTOCROSS)).contains(new Stored(true, "HEAVY", "MODERATE", "MODERATE", true, "VIGOROUS", true));
        Optional<Stored> unread = Optional.of(SportNameReader.UNREAD);
        assertThat(reader.parse(MOTOCROSS.replace("\"HEAVY\"", "\"DEVASTATING\""))).as("un carico inventato").isEqualTo(unread);
        assertThat(reader.parse(MOTOCROSS.replace("\"VIGOROUS\"", "\"12 MET\""))).as("un numero al posto del valore")
                .isEqualTo(unread);
        assertThat(reader.parse(MOTOCROSS.replace("\"hardSession\":true", "\"hardSession\":\"yes\""))).isEqualTo(unread);
        assertThat(reader.parse("{\"sport\":true,\"legs\":\"HEAVY\"}")).as("campi che mancano").isEqualTo(unread);
        assertThat(reader.parse("Motocross loads the legs heavily.")).as("non è JSON").isEqualTo(unread);
        assertThat(reader.parse(null)).as("nessuna risposta: niente da scrivere, si riprova").isEmpty();
        assertThat(reader.parse("  ")).isEmpty();
        assertThat(reader.parse(MOTOCROSS.replace("\"MODERATE\",\"core\"", "\"NONE\",\"core\"")))
                .as("NONE è un valore dell'elenco: niente carico").contains(
                        new Stored(true, "HEAVY", null, "MODERATE", true, "VIGOROUS", true));
        assertThat(SportNameReader.UNREAD).as("una riga «non letta» non porta valori")
                .isEqualTo(new Stored(false, null, null, null, false, null, false));
    }

    /**
     * Fino alla revisione una risposta inservibile non scriveva niente, e il nome si richiedeva ogni trenta minuti e a ogni
     * deploy: le dodici chiamate di servizio dell'atleta se ne andavano per un nome solo.
     */
    @Test
    @DisplayName("una risposta arrivata ma inservibile si scrive come «non letto»: il nome non si richiede più, e resta la corsa")
    void anUnusableAnswerIsRemembered() {
        theModelAnswers(MOTOCROSS.replace("\"HEAVY\"", "\"DEVASTATING\""));

        assertThat(reader.read(ATHLETE, "Motocross")).isTrue();

        assertThat(table.rows).containsEntry(ATHLETE + ":motocross", SportNameReader.UNREAD);
        assertThat(theCoachReads(motocross(TODAY.plusDays(1)))).contains("loads: legs light");
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("un errore del fornitore non scrive niente: il nome si potrà richiedere")
    void aProviderErrorWritesNothing() {
        theModelIsThere();
        when(model.prompt().options(any(org.springframework.ai.chat.prompt.ChatOptions.Builder.class))
                .system(anyString()).user(anyString()).call().chatResponse())
                .thenThrow(new IllegalStateException("503"));

        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();

        assertThat(table.rows).isEmpty();
        verify(budget).releaseCallSlot(ATHLETE);
    }

    @Test
    @DisplayName("al più tre letture di nomi al giorno per atleta, contate dal registro: la quarta non chiama il modello")
    void threeReadingsADay() {
        theModelAnswers(MOTOCROSS);
        when(budget.serviceCallsSince(ATHLETE, "sport-name", TODAY.atStartOfDay(ROME).toInstant()))
                .thenReturn(SportNameReader.READS_PER_DAY);

        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();

        verify(budget, never()).reserveService(any(), anyString());
        verify(budget, never()).tryAcquireCallSlot(any());
        assertThat(table.rows).isEmpty();

        when(budget.serviceCallsSince(ATHLETE, "sport-name", TODAY.atStartOfDay(ROME).toInstant()))
                .thenReturn(SportNameReader.READS_PER_DAY - 1);
        assertThat(reader.read(ATHLETE, "Vela")).as("sotto il tetto si legge").isTrue();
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
        int findsAfterTheFirst = table.finds;
        assertThat(reader.read(ATHLETE, "Motocross")).isFalse();
        assertThat(reader.read(ATHLETE, "  MOTOCROSS ")).isFalse();
        reader.onOtherSportNamed(new OtherSportNamed(ATHLETE, "motocross"));

        verify(budget, times(1)).reserveService(ATHLETE, "sport-name");
        assertThat(table.rows).hasSize(1);
        assertThat(table.finds).as("chiesto da poco: nemmeno la query sulla tabella").isEqualTo(findsAfterTheFirst);
        // E chi chiede la lettura la trova senza chiedere di leggerla di nuovo.
        assertThat(namedSports.of(ATHLETE, "motocross")).isPresent();
        verify(events, never()).publishEvent(any(Object.class));
    }

    /**
     * Le due strade scrivevano due nomi: una seduta tiene il nome ripulito ({@code PlannedSession.cleanSportName}), il
     * modulo a mano lo tiene com'è. «Motocross 🏍» scritto a mano era un'altra chiave, e un'altra chiamata.
     */
    @Test
    @DisplayName("il nome ha una forma sola: «Motocross 🏍» a mano e «Motocross» in programma sono una chiave, e al modello va il nome pulito")
    void oneNameOneKey() {
        assertThat(NamedSports.keyOf("Motocross 🏍")).isEqualTo("motocross");
        assertThat(NamedSports.keyOf("  (MOTOCROSS)  ")).isEqualTo("motocross");
        assertThat(NamedSports.keyOf("moto   cross")).isEqualTo("moto cross");
        assertThat(NamedSports.keyOf("🏍")).as("niente che resti").isNull();
        assertThat(NamedSports.keyOf(null)).isNull();
        String sentence = "Motocross a Maggiora con gli amici del club 🏍🏍";
        assertThat(sentence.length()).isGreaterThan(app.myono.dto.TextLimits.OTHER_SPORT_NAME);
        assertThat(NamedSports.keyOf(sentence)).as("una frase non è un nome, nemmeno tagliata a quaranta").isNull();
        assertThat(NamedSports.keyOf("x".repeat(app.myono.dto.TextLimits.OTHER_SPORT_NAME))).isNotNull();

        namedSports.of(ATHLETE, "Motocross 🏍");
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Motocross"));

        // Il modello finto risponde solo al nome pulito: a ogni altro testo non dà una risposta, e niente si scrive.
        theModelIsThere();
        when(model.prompt().options(any(org.springframework.ai.chat.prompt.ChatOptions.Builder.class))
                .system(anyString()).user(eq("THE NAME THEY WROTE: \"Motocross\"")).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(MOTOCROSS)))));
        assertThat(reader.read(ATHLETE, "\"Motocross\" 🏍")).isTrue();
        assertThat(table.rows).containsOnlyKeys(ATHLETE + ":motocross");
    }

    /**
     * DECISIONI 2026-11-15 (5) lo diceva e il codice no: il filtro era {@code SportType.normalize(...) == OTHER}, che prende
     * ogni sport che l'app non conosce - «Yoga», «AlpineSki» di un orologio - e il loro titolo andava al modello.
     */
    @Test
    @DisplayName("il titolo di un'attività importata non è un nome di sport: non si legge e non va al modello")
    void anImportedTitleIsNotRead() {
        assertThat(NamedSports.namedByTheAthlete("OTHER", Activity.SOURCE_MANUAL)).isTrue();
        assertThat(NamedSports.namedByTheAthlete("other", Activity.SOURCE_IN_APP)).isTrue();
        assertThat(NamedSports.namedByTheAthlete("OTHER", Activity.SOURCE_FIT_UPLOAD)).as("un file con uno sport sconosciuto").isFalse();
        assertThat(NamedSports.namedByTheAthlete("Yoga", "HEALTHKIT")).isFalse();
        assertThat(NamedSports.namedByTheAthlete("AlpineSki", Activity.SOURCE_MANUAL)).isFalse();
        assertThat(NamedSports.namedByTheAthlete("OTHER", null)).isFalse();
        assertThat(NamedSports.namedByTheAthlete(null, Activity.SOURCE_MANUAL)).isFalse();

        RecentTrainingRepository recent = mock(RecentTrainingRepository.class);
        LocalDate yesterday = TODAY.minusDays(1);
        when(recent.workouts(ATHLETE, TODAY.minusDays(2), yesterday, ROME)).thenReturn(List.of(
                new RecentTrainingRepository.Done("Yoga", yesterday, "Morning Yoga", "HEALTHKIT"),
                new RecentTrainingRepository.Done("AlpineSki", yesterday, "Sciata a Cervinia con papà", "HEALTH_CONNECT"),
                new RecentTrainingRepository.Done("OTHER", yesterday, "Giro in barca", Activity.SOURCE_FIT_UPLOAD)));
        RecentlyTrained trained = new RecentlyTrained(recent, mock(ExerciseCatalog.class), clock, namedSports);

        trained.of(ATHLETE, TODAY, ROME);
        verify(events, never()).publishEvent(any(Object.class));
        assertThat(table.finds).as("nemmeno una lettura della tabella").isZero();

        when(recent.workouts(ATHLETE, TODAY.minusDays(2), yesterday, ROME)).thenReturn(List.of(
                new RecentTrainingRepository.Done("OTHER", yesterday, "Motocross", Activity.SOURCE_MANUAL)));
        trained.of(ATHLETE, TODAY, ROME);
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Motocross"));
    }

    /** Un esempio compilato nel prompt è una risposta pronta da copiare, e la prova di sopra controllerebbe l'esempio. */
    @Test
    @DisplayName("il prompt non contiene una risposta già fatta: nessuna sua riga è una lettura valida")
    void thePromptCarriesNoReadyAnswer() {
        assertThat(SportNameReader.INSTRUCTIONS).doesNotContain(MOTOCROSS);
        for (String line : SportNameReader.INSTRUCTIONS.split("\n")) {
            if (line.strip().startsWith("{")) {
                assertThat(reader.parse(line.strip())).as("la riga della forma: %s", line)
                        .isEqualTo(Optional.of(SportNameReader.UNREAD));
            }
        }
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
        assertThat(SessionLoads.ofSession(SportType.OTHER, SessionKind.EASY_RUN, read).regions())
                .containsExactlyInAnyOrderEntriesOf(Map.of(Region.LOWER, Intensity.HEAVY, Region.UPPER, Intensity.MODERATE,
                        Region.CORE, Intensity.MODERATE));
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
                null, null, null, null, "Motocross", Activity.SOURCE_MANUAL);
        assertThat(WorkoutCosts.costOf(hour, List.of(), Map.of(), null, read.effort().hourCost()).points())
                .isGreaterThan(WorkoutCosts.costOf(hour, List.of(), Map.of(), null).points());
    }

    /**
     * Luca, 15/11: <i>«metti gps anche per motocross così uno sa quanti km ha fatto (tieni presente che sono giri ad anello)
     * (anche per enduro, ciclismo ecc coach deve capire che sport è e applicare gps se ha senso)»</i>. La lettura del nome
     * lo dice, nella stessa chiamata; la pagina dal vivo lo userà dopo.
     */
    @Test
    @DisplayName("la lettura dice anche se lo sport si misura in distanza: il motocross sì, il padel no, un nome non letto no")
    void theReadingSaysWhetherItIsMeasuredByDistance() {
        String padel = MOTOCROSS.replace("\"measuredByDistance\":true", "\"measuredByDistance\":false");
        table.writeOnce(ATHLETE, "motocross", reader.parse(MOTOCROSS).orElseThrow());
        table.writeOnce(ATHLETE, "padel", reader.parse(padel).orElseThrow());
        table.writeOnce(ATHLETE, "asdf", SportNameReader.UNREAD);

        assertThat(namedSports.measuredByDistance(ATHLETE, "Motocross")).isTrue();
        assertThat(namedSports.of(ATHLETE, "Motocross")).get().extracting(SportLoad::byDistance).isEqualTo(true);
        assertThat(namedSports.measuredByDistance(ATHLETE, "Padel")).isFalse();
        assertThat(namedSports.measuredByDistance(ATHLETE, "asdf")).as("non è uno sport").isFalse();
        assertThat(namedSports.measuredByDistance(ATHLETE, "Enduro")).as("non ancora letto: resta a tempo").isFalse();
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Enduro"));

        // Il server lo valida come gli altri campi: senza, o con un valore che non è sì o no, niente lettura.
        assertThat(reader.parse(MOTOCROSS.replace(",\"measuredByDistance\":true", "")))
                .as("il campo manca").contains(SportNameReader.UNREAD);
        assertThat(reader.parse(MOTOCROSS.replace("\"measuredByDistance\":true", "\"measuredByDistance\":\"laps\"")))
                .contains(SportNameReader.UNREAD);
        assertThat(SportNameReader.UNREAD.byDistance()).isFalse();
        assertThat(SportNameReader.INSTRUCTIONS).contains("\"measuredByDistance\":<true|false>");
        // Mai per uno sport su un mezzo a motore (Luca, 15/11, poche ore dopo aver chiesto il GPS per il motocross: «annulla
        // totalmente il GPS dal motocross perché nessuno gira in moto col telefono. Sbaglio io, errore mio»).
        String byDistance = SportNameReader.INSTRUCTIONS.substring(
                SportNameReader.INSTRUCTIONS.indexOf("- \"measuredByDistance\""),
                SportNameReader.INSTRUCTIONS.indexOf("- Only these values"));
        String isTrue = byDistance.substring(0, byDistance.indexOf("False"));
        String isFalse = byDistance.substring(byDistance.indexOf("False"));
        assertThat(isTrue).as("a forza umana, all'aperto").contains("mountain biking", "cross-country skiing", "kayaking",
                "rowing").doesNotContainIgnoringCase("motocross").doesNotContainIgnoringCase("enduro");
        assertThat(isFalse).as("ogni sport su un mezzo a motore").containsIgnoringCase("motor")
                .contains("motocross", "enduro", "trial", "quad", "kart").contains("nobody rides with a phone");
        // E non sposta l'impronta né il carico: è un dato per la pagina dal vivo, non per il coach.
        SportLoad read = namedSports.of(ATHLETE, "Motocross").orElseThrow();
        assertThat(read.load()).isEqualTo(new SportLoad(read.lower(), read.upper(), read.core(), read.hard(),
                read.effort()).load());
    }

    /**
     * La pagina dal vivo chiede se un nome ha gia' la sua lettura, per sapere se aspettarla (15/11, revisione: richiedeva
     * cinque volte anche uno yoga gia' letto). Letto e' letto, qualunque cosa dica; mai letto no, e chiederlo fa partire
     * la lettura come ogni altra domanda.
     */
    @Test
    @DisplayName("un nome letto - in distanza, non in distanza, o «non è uno sport» - è già letto; uno mai visto no, e si chiede")
    void aNameIsReadWhateverTheReadingSays() {
        String padel = MOTOCROSS.replace("\"measuredByDistance\":true", "\"measuredByDistance\":false");
        table.writeOnce(ATHLETE, "motocross", reader.parse(MOTOCROSS).orElseThrow());
        table.writeOnce(ATHLETE, "padel", reader.parse(padel).orElseThrow());
        table.writeOnce(ATHLETE, "asdf", SportNameReader.UNREAD);

        assertThat(namedSports.alreadyRead(ATHLETE, "Motocross")).isTrue();
        assertThat(namedSports.alreadyRead(ATHLETE, "Padel")).isTrue();
        assertThat(namedSports.alreadyRead(ATHLETE, "asdf")).as("letto: non è uno sport").isTrue();
        assertThat(namedSports.alreadyRead(ATHLETE, "Enduro")).isFalse();
        verify(events).publishEvent(new OtherSportNamed(ATHLETE, "Enduro"));
        assertThat(namedSports.alreadyRead(ATHLETE, "   ")).as("non è un nome: niente da aspettare").isTrue();
        assertThat(namedSports.alreadyRead(UUID.randomUUID(), "Motocross")).as("la lettura è per atleta").isFalse();
    }

    /** Le colonne dei sette giorni leggevano solo la lettura: un «Padel» salvato con 7,0 si disegnava con un altro MET. */
    @Test
    @DisplayName("un MET solo per lo stesso allenamento: le parole che Java conosce vincono sulla lettura, anche per chi ha le letture in mano")
    void oneMetForAWorkout() {
        SportLoad light = new SportLoad(Intensity.LIGHT, null, null, false, SportLoad.Effort.LIGHT);

        assertThat(NamedSports.metOf(light, "Padel")).contains(new BigDecimal("7.0"));
        assertThat(NamedSports.metOf(light, "Motocross")).contains(SportLoad.Effort.LIGHT.met());
        assertThat(NamedSports.metOf((SportLoad) null, "Motocross")).isEmpty();

        table.writeOnce(ATHLETE, "padel", new Stored(true, "LIGHT", null, null, false, "LIGHT"));
        assertThat(namedSports.metOf(ATHLETE, "Padel")).contains(new BigDecimal("7.0"));
    }

    @Test
    @DisplayName("programmare una seduta «Altro» chiede subito la lettura del nome; una corsa no")
    void schedulingASessionAsksForTheReading() {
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
