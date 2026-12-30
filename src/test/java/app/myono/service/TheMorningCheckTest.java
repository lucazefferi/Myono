package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteNow;
import app.myono.dto.ConditionToday;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.MorningCard;
import app.myono.model.MorningCheckState;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.DailyCheckInRepository;
import app.myono.repository.MorningCheckRepository;
import app.myono.repository.PainReportRepository;
import app.myono.repository.RecentTrainingRepository;

/**
 * Il controllo del mattino (fase C, docs/lavoro/SETTIMANA-ADATTIVA.md §5): la carta, il perché dal modello una volta al
 * giorno al più, la frase di Java quando serve, e «Approva» solo sulla giornata che la carta mostrava. Il motore vero
 * ({@link WeekAdaptation}); finti i repository, l'anello e il modello.
 */
class TheMorningCheckTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(7, 30));
    private static final String WHY = "<p>Ieri hai corso e le gambe sono ancora cariche.</p>";

    private final DashboardService dashboard = mock(DashboardService.class);
    private final WeekRearrangementService rearrangement = mock(WeekRearrangementService.class);
    private final RecentTrainingRepository recent = mock(RecentTrainingRepository.class);
    private final MorningCheckRepository store = mock(MorningCheckRepository.class);
    private final OneShotCoach coach = mock(OneShotCoach.class);
    private final PlanCalendar calendar = mock(PlanCalendar.class);
    private final DashboardSummary summary = mock(DashboardSummary.class);
    private final PainReportRepository pains = mock(PainReportRepository.class);
    private PainAdaptation.Planned quality;
    private MorningCheck morning;

    @BeforeEach
    void setUp() {
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        // Le preferenze ci sono sempre, come in UserService: qui nessuna, cioè due attività uguali di fila vanno bene.
        when(rearrangement.preferencesOf(ATHLETE)).thenReturn(new UserService.WeekPreferences(null, null, false));
        when(summary.readiness()).thenReturn(42);
        when(summary.condition()).thenReturn(new ConditionToday(List.of(ConditionToday.Reason.SLEEP_UNDER_6,
                ConditionToday.Reason.FATIGUE_4), Set.of(ConditionToday.Source.STEPS)));
        // Ieri una corsa: gambe; oggi le ripetute di un piano.
        when(recent.workouts(eq(ATHLETE), any(), any(), any()))
                .thenReturn(List.of(new RecentTrainingRepository.Done("RUNNING", TODAY.minusDays(1))));
        when(recent.gymExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of());
        quality = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, SessionKind.QUALITY, TODAY,
                new BigDecimal("8"), (short) 50, null);
        when(rearrangement.fromAPlanOn(ATHLETE, TODAY)).thenReturn(List.of(quality));
        when(rearrangement.apply(eq(ATHLETE), any())).thenReturn(new WeekRearrangementService.Applied(null, List.of()));
        when(store.of(ATHLETE, TODAY)).thenReturn(Optional.empty());
        when(coach.askForAdvice(eq(ATHLETE), eq(MorningCheck.FEATURE), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.answered(WHY));
        app.myono.repository.DomsRepository checkIns = mock(app.myono.repository.DomsRepository.class);
        when(checkIns.openFor(ATHLETE)).thenReturn(List.of());
        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        ExerciseCatalog catalog = mock(ExerciseCatalog.class);
        when(catalog.find(any())).thenReturn(Optional.empty());
        when(catalog.named(any())).thenReturn(Optional.empty());
        AthleteClock clock = mock(AthleteClock.class);
        morning = new MorningCheck(dashboard, rearrangement, new RecentlyTrained(recent, catalog, clock, org.mockito.Mockito.mock(NamedSports.class)), checkIns, pains,
                mock(GymPain.class), store,
                coach, calendar, AStaleYesNeverReachesTheModelTest.bundle());
    }

    private MorningCard card() {
        return morning.card(ATHLETE, NOW, Locale.ITALIAN).orElseThrow();
    }

    @Test
    @DisplayName("ieri una corsa e condizione 42: le ripetute di oggi il 20% in meno, con il perché del modello")
    void theCardProposesAndSaysWhy() {
        MorningCard card = card();

        assertThat(card.heading()).isEqualTo("Oggi alleggerisco una seduta");
        assertThat(card.whyHtml()).isEqualTo(WHY);
        assertThat(card.changes()).singleElement().satisfies(change -> {
            assertThat(change.day()).isEqualTo("Oggi · giovedì 29");
            assertThat(change.before()).isEqualTo("8 km");
            assertThat(change.after()).isEqualTo("6 km");
            assertThat(change.badge()).as("la percentuale era la regola (Luca, 02/11)").isEqualTo("più corta");
            assertThat(change.sub()).isEqualTo("Allenato ieri: gambe · condizione 42");
        });
        verify(store).propose(eq(ATHLETE), eq(TODAY), eq(card.fingerprint()), eq(WHY));
    }

    /**
     * Un dolore detto ieri al polpaccio: la riga sotto la seduta dice il dolore a parole, non il numero accanto a «più
     * corta» (Luca, 02/11: la fascia che decide è un segreto industriale). Il numero resta in «Cosa ho guardato», dove è
     * quello che l'atleta ha detto.
     */
    @Test
    @DisplayName("un dolore: la riga dice dove fa male, senza il numero")
    void aPainIsSaidInWords() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 5, TODAY.minusDays(1),
                TODAY.minusDays(1).atTime(20, 0).atZone(NOW.zone()).toInstant())));
        // Con l'anello a 55 le gambe di ieri valgono 2 (la tabella invertita del 02/12): decide il dolore, da solo.
        when(summary.readiness()).thenReturn(55);

        assertThat(card().changes()).singleElement().satisfies(change -> assertThat(change.sub())
                .isEqualTo("Dolore: polpaccio, lato destro · condizione 55"));
    }

    /**
     * 01/12, Davide: «Polpaccio, lato destro: 8 su 10», e il perché scritto dal modello chiedeva «polpaccio destro o
     * sinistro?»: nei fatti che riceveva il lato non c'era.
     */
    @Test
    @DisplayName("al modello il dolore con il lato, anche nella riga della seduta che cambia")
    void theModelKnowsTheSide() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 8, TODAY.minusDays(1),
                TODAY.minusDays(1).atTime(20, 0).atZone(NOW.zone()).toInstant())));

        String facts = morning.forTheModel(morning.facts(ATHLETE, NOW).orElseThrow(), Locale.ITALIAN);

        assertThat(facts).contains("Pain they reported: right calf 8/10.").contains("because right calf hurt.");
    }

    /**
     * 01/12: la chat aveva già cambiato le ripetute per il polpaccio destro, e la carta le proponeva da saltare per lo
     * stesso dolore. Il controllo del mattino chiede per quale dolore le sedute di oggi sono già state alleggerite.
     */
    @Test
    @DisplayName("una seduta già alleggerita per lo stesso dolore: il dolore non la decide di nuovo")
    void aSessionEasedForThePainIsLeftToTheTiredness() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 8, TODAY.minusDays(1),
                TODAY.minusDays(1).atTime(20, 0).atZone(NOW.zone()).toInstant())));
        when(rearrangement.easedForAPain(eq(ATHLETE), any())).thenReturn(java.util.Map.of(quality.id(),
                new app.myono.repository.PlannedSessionEaseRepository.Ease(null, (short) 50, null, (short) 40,
                        new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.CALF,
                                app.myono.model.BodyArea.Side.RIGHT), TODAY.atTime(7, 0).atZone(NOW.zone()).toInstant())));

        assertThat(morning.facts(ATHLETE, NOW).orElseThrow().decisions()).singleElement().satisfies(d -> {
            assertThat(d.fromPain()).isFalse();
            assertThat(d.action()).as("le gambe di ieri, con la condizione 42: solo il 20% in meno")
                    .isEqualTo(WeekAdaptation.Action.EASE);
        });
    }

    /**
     * 01/12, Davide: il sonno non arrivato (0h 00m) e il check-up di oggi «Da fare», e «Cosa ho guardato» diceva Sonno «in
     * ordine» e Check-up «in ordine»: era il check-up di ieri.
     */
    @Test
    @DisplayName("il check-up di ieri: la riga non dice «in ordine», dice che oggi non è fatto")
    void yesterdaysCheckUpIsNotInOrder() {
        when(summary.condition()).thenReturn(new ConditionToday(List.of(), Set.of(ConditionToday.Source.SLEEP,
                ConditionToday.Source.STEPS), null, false, 0));
        assertThat(card().looked().get(3)).satisfies(row -> {
            assertThat(row.text()).isEqualTo("non ancora fatto oggi");
            assertThat(row.state()).isEqualTo(MorningCard.State.MISSING);
        });
        assertThat(card().looked().get(2).text()).isEqualTo("non arrivato dal telefono");

        when(summary.condition()).thenReturn(new ConditionToday(List.of(ConditionToday.Reason.FATIGUE_4),
                Set.of(ConditionToday.Source.SLEEP, ConditionToday.Source.STEPS), null, false, 0));
        assertThat(card().looked().get(3).text()).isEqualTo("non ancora fatto oggi; dal precedente: stanco secondo il check-up");
    }

    @Test
    @DisplayName("«Cosa ho guardato» dice l'energia in fondo, dove c'è (30/12)")
    void theEnergyIsLooked() {
        when(summary.condition()).thenReturn(new ConditionToday(List.of(ConditionToday.Reason.ENERGY_LOW), Set.of(), null, true, 0,
                app.myono.dto.InstantEnergy.State.LOW));

        assertThat(card().looked().getLast()).satisfies(row -> {
            assertThat(row.key()).isEqualTo("energy");
            assertThat(row.text()).isEqualTo("medio: hai mangiato meno di quanto hai bruciato");
            assertThat(row.state()).isEqualTo(MorningCard.State.WEIGHS);
        });
    }

    @Test
    @DisplayName("«Cosa ho guardato»: sei fonti in ordine, a parole, e nessuna soglia né regola (i pasti no, dal 07/11)")
    void whatItLookedAt() {
        List<MorningCard.Looked> looked = card().looked();

        assertThat(looked).extracting(MorningCard.Looked::key)
                .containsExactly("load", "condition", "sleep", "checkup", "pain", "steps");
        assertThat(looked).extracting(MorningCard.Looked::state).containsExactly(MorningCard.State.WEIGHS,
                MorningCard.State.WEIGHS, MorningCard.State.WEIGHS, MorningCard.State.WEIGHS, MorningCard.State.OK,
                MorningCard.State.MISSING);
        assertThat(looked.get(0).text()).isEqualTo("ieri corsa");
        assertThat(looked.get(2).text()).as("le ore erano la soglia (02/11)").isEqualTo("molto poco sonno stanotte");
        assertThat(looked).extracting(MorningCard.Looked::text)
                .noneMatch(text -> text.contains("vale come") || text.contains("soglia") || text.contains("%")
                        || text.contains("(−") || text.contains(" ore") || text.contains("su 5"));
    }

    @Test
    @DisplayName("il modello al più una volta al giorno: con gli stessi fatti la carta rilegge il perché")
    void theModelOnceADay() {
        String fingerprint = card().fingerprint();
        when(store.of(ATHLETE, TODAY))
                .thenReturn(Optional.of(new MorningCheckRepository.Stored(fingerprint, WHY, MorningCheckState.PROPOSED)));

        assertThat(card().whyHtml()).isEqualTo(WHY);
        verify(coach, org.mockito.Mockito.times(1)).askForAdvice(any(), any(), any(), org.mockito.ArgumentMatchers.anyString(), any());
    }

    @Test
    @DisplayName("i fatti cambiano nel giorno: la proposta nuova ha la frase di Java, senza chiamare di nuovo il modello")
    void aChangedDayGetsTheFixedSentence() {
        when(store.of(ATHLETE, TODAY))
                .thenReturn(Optional.of(new MorningCheckRepository.Stored("vecchia", WHY, MorningCheckState.APPROVED)));

        assertThat(card().whyHtml()).startsWith("<p>Le zone allenate ieri (gambe) sono ancora cariche: oggi accorcio le ripetute");
        verify(coach, never()).askForAdvice(any(), any(), any(), org.mockito.ArgumentMatchers.anyString(), any());
    }

    @Test
    @DisplayName("il modello non risponde: la frase fissa, e la proposta resta")
    void theModelDownStillProposes() {
        when(coach.askForAdvice(any(), any(), any(), org.mockito.ArgumentMatchers.anyString(), any())).thenReturn(GymCoachReply.unavailable("x"));

        assertThat(card().whyHtml()).startsWith("<p>Le zone allenate ieri (gambe) sono ancora cariche");
    }

    @Test
    @DisplayName("già scelto oggi, con gli stessi fatti: niente carta")
    void alreadyChosen() {
        String fingerprint = card().fingerprint();
        when(store.of(ATHLETE, TODAY))
                .thenReturn(Optional.of(new MorningCheckRepository.Stored(fingerprint, WHY, MorningCheckState.KEPT)));

        assertThat(morning.card(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
    }

    @Test
    @DisplayName("la condizione che risale col riposo, con la stessa decisione, non rimostra una carta già scelta")
    void theConditionRisingDoesNotBringItBack() {
        String fingerprint = card().fingerprint();
        when(store.of(ATHLETE, TODAY))
                .thenReturn(Optional.of(new MorningCheckRepository.Stored(fingerprint, WHY, MorningCheckState.KEPT)));
        when(summary.readiness()).thenReturn(58);

        assertThat(morning.card(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
    }

    @Test
    @DisplayName("niente allenato ieri né l'altro ieri: niente carta, e il modello non si chiama")
    void nothingToChange() {
        when(recent.workouts(eq(ATHLETE), any(), any(), any())).thenReturn(List.of());

        assertThat(morning.card(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
        verify(coach, never()).askForAdvice(any(), any(), any(), org.mockito.ArgumentMatchers.anyString(), any());
        verify(store, never()).propose(any(), any(), any(), any());
    }

    @Test
    @DisplayName("«Approva» con l'impronta della carta applica il passo e chiude; con un'altra non scrive niente")
    void approveOnlyWhatWasSeen() {
        String fingerprint = card().fingerprint();
        when(store.close(ATHLETE, TODAY, fingerprint, MorningCheckState.APPROVED)).thenReturn(true);

        assertThat(morning.approve(ATHLETE, NOW, "un'altra", null, Locale.ITALIAN)).isEqualTo("morning.error.changed");
        verify(rearrangement, never()).apply(any(), any());

        assertThat(morning.approve(ATHLETE, NOW, fingerprint, null, Locale.ITALIAN)).isNull();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<WeekRearrangementService.Step>> steps = ArgumentCaptor.forClass(List.class);
        verify(rearrangement).apply(eq(ATHLETE), steps.capture());
        assertThat(steps.getValue()).singleElement().satisfies(step -> {
            assertThat(step.op()).isEqualTo("SHORTEN");
            assertThat(step.sessionId()).isEqualTo(quality.id());
        });
    }

    /**
     * Le ripetute di oggi saltate per il polpaccio a 8 (07/11): approvate, portano il nome del dolore, come con «Toglile».
     * Così tornano quando passa, e «Riorganizza» dello stesso giorno propone di rimetterle. Fino ad allora il controllo del
     * mattino le toglieva senza nome.
     */
    @Test
    @DisplayName("saltata per un dolore: approvata, la seduta porta il nome del dolore")
    void aSessionSkippedForAPainRemembersIt() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 8, TODAY.minusDays(1),
                TODAY.minusDays(1).atTime(20, 0).atZone(NOW.zone()).toInstant())));
        // La settimana, con le ripetute scritte a mano: senza un piano non c'è «Il piano non torna».
        app.myono.model.PlannedSession row = new app.myono.model.PlannedSession(ATHLETE);
        org.springframework.test.util.ReflectionTestUtils.setField(row, "id", quality.id());
        row.describe(SportType.RUNNING, TODAY, new BigDecimal("8"), (short) 50, null, null);
        WeekRearranger.Session session = new WeekRearranger.Session(quality.id(), SportType.RUNNING, SessionKind.QUALITY,
                TODAY, new BigDecimal("8"), true, null, 50);
        when(rearrangement.forTheWeek(eq(ATHLETE), any())).thenReturn(new WeekRearrangementService.ForTheWeek(
                List.of(row), new WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(session), TODAY,
                java.util.Map.of(), Set.of()));
        String fingerprint = card().fingerprint();
        when(store.close(ATHLETE, TODAY, fingerprint, MorningCheckState.APPROVED)).thenReturn(true);

        assertThat(morning.approve(ATHLETE, NOW, fingerprint, null, Locale.ITALIAN)).isNull();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<WeekRearrangementService.Step>> steps = ArgumentCaptor.forClass(List.class);
        verify(rearrangement).apply(eq(ATHLETE), steps.capture());
        assertThat(steps.getValue()).singleElement().satisfies(step -> assertThat(step.op()).isEqualTo("DROP"));
        verify(rearrangement).rememberDrop(ATHLETE, quality.id(), new app.myono.repository.PlannedSessionEaseRepository.ForPain(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT));
    }

    /**
     * Condizione 30 con le gambe di ieri: le ripetute di oggi saltano, e sono una seduta chiave. La settimana: venerdì un'ora,
     * sabato due, domenica riposo, e nient'altro.
     */
    private void theKeySessionSkips() {
        when(summary.readiness()).thenReturn(30);
        app.myono.model.PlannedSession row = new app.myono.model.PlannedSession(ATHLETE);
        org.springframework.test.util.ReflectionTestUtils.setField(row, "id", quality.id());
        row.describe(SportType.RUNNING, TODAY, new BigDecimal("8"), (short) 50, null, null);
        row.writtenBy(UUID.randomUUID());
        WeekRearranger.Session session = new WeekRearranger.Session(quality.id(), SportType.RUNNING, SessionKind.QUALITY,
                TODAY, new BigDecimal("8"), true, null, 50);
        when(rearrangement.forTheWeek(ATHLETE, TODAY.minusDays(3))).thenReturn(new WeekRearrangementService.ForTheWeek(
                List.of(row), new WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(session), TODAY,
                java.util.Map.of(TODAY.plusDays(1), 60, TODAY.plusDays(2), 120, TODAY.plusDays(3), 0), Set.of()));
    }

    @Test
    @DisplayName("le ripetute saltano: «Il piano non torna», con i km della settimana e le soluzioni")
    void theKeySessionOpensTheBox() {
        theKeySessionSkips();

        app.myono.dto.PlanConflict conflict = card().conflict();

        assertThat(conflict).isNotNull();
        assertThat(conflict.why()).isEqualTo(
                "Le ripetute sono una seduta chiave della settimana: senza, arrivi a 0 km, e il piano ne chiede 8.");
        assertThat(conflict.options()).extracting(app.myono.dto.PlanConflict.Option::text).containsExactly(
                "Spostarle a venerdì, che ha 1 h", "Accorciarle a 4 km oggi", "Accettare la settimana più leggera");
    }

    @Test
    @DisplayName("«Approva» con «Spostarle» sposta e non fa saltare; senza una scelta non applica niente")
    void approveTheChosenSolution() {
        theKeySessionSkips();
        String fingerprint = card().fingerprint();
        when(store.close(ATHLETE, TODAY, fingerprint, MorningCheckState.APPROVED)).thenReturn(true);

        assertThat(morning.approve(ATHLETE, NOW, fingerprint, null, Locale.ITALIAN)).isEqualTo("morning.error.changed");
        verify(rearrangement, never()).apply(any(), any());

        assertThat(morning.approve(ATHLETE, NOW, fingerprint, "move", Locale.ITALIAN)).isNull();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<WeekRearrangementService.Step>> steps = ArgumentCaptor.forClass(List.class);
        verify(rearrangement).apply(eq(ATHLETE), steps.capture());
        assertThat(steps.getValue()).singleElement().satisfies(step -> {
            assertThat(step.op()).isEqualTo("MOVE");
            assertThat(step.toDay()).isEqualTo(TODAY.plusDays(1).toString());
        });
        verify(calendar, never()).replanFrom(any(), any(), any(), any());
    }

    @Test
    @DisplayName("al modello i fatti e la decisione presa, senza regole: il perché lo scrive lui, la scelta no")
    void theModelGetsTheFacts() {
        String facts = morning.forTheModel(morning.facts(ATHLETE, NOW).orElseThrow(), Locale.ITALIAN);

        assertThat(facts).contains("Condition today: 42 out of 100.").contains("Trained yesterday: running.")
                .contains("slept very little last night, tired, says the check-up").contains("Not known today: steps.")
                .contains("already decided").contains("shorter (8 km -> 6 km)");
        assertThat(facts).as("i punti tolti, il tetto, le soglie e la percentuale sono la regola, e al modello non arrivano")
                .doesNotContain("takes off").doesNotContain("(-10)").doesNotContain("at most 30")
                .doesNotContain("under 6 hours").doesNotContain("4 out of 5").doesNotContain("%");
        assertThat(MorningCheck.RULES).as("il divieto di dire la regola è quello di ogni superficie, non una copia")
                .doesNotContain("Never mention a rule");
    }

    /**
     * Luca, 02/11: <i>«gli allenamenti pesanti e le gare dei giorni prima devono contare un giorno dopo»</i>. La gara
     * segnata con il risultato scritto a mano non è una riga di {@code activities}: fino a qui il giorno dopo non pesava.
     */
    @Test
    @DisplayName("ieri una gara segnata, senza la corsa dell'orologio: le ripetute di oggi si alleggeriscono lo stesso")
    void aRaceWithoutTheWatchCounts() {
        when(recent.workouts(eq(ATHLETE), any(), any(), any())).thenReturn(List.of());
        when(recent.races(eq(ATHLETE), any(), any())).thenReturn(List.of(
                new RecentTrainingRepository.Race("RUNNING", TODAY.minusDays(1), "Corsa dei Santi")));

        MorningCard card = card();

        assertThat(card.changes()).singleElement()
                .satisfies(change -> assertThat(change.sub()).isEqualTo("Allenato ieri: gambe · condizione 42"));
        assertThat(card.looked().get(0).text()).isEqualTo("ieri corsa");
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): niente carta e nessuna chiamata; «Approva» scritto a mano dice il piano che serve")
    void theFreePlanHasNoMorningCard() {
        morning.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));

        assertThat(morning.card(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
        assertThat(morning.approve(ATHLETE, NOW, "qualunque", null, Locale.ITALIAN)).isEqualTo("plan.feature.adaptiveWeek");
        verify(coach, never()).askForAdvice(any(), any(), any(), org.mockito.ArgumentMatchers.anyString(), any());
        verify(store, never()).propose(any(), any(), any(), any());
        verify(rearrangement, never()).apply(any(), any());
    }

    @Test
    @DisplayName("Pro, prova e Senza limiti: la carta del mattino come sempre")
    void thePaidPlansHaveTheMorningCard() {
        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            morning.setPlanFeatures(TestPlans.on(plan));
            assertThat(morning.card(ATHLETE, NOW, Locale.ITALIAN)).as("%s", plan).isPresent();
        }
    }
}
