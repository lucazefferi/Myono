package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.GymBrief;
import app.hybrx.dto.GymBriefForm;
import app.hybrx.dto.GymBuilderPage;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymPlace;
import app.hybrx.model.GymSplit;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * <b>Il builder delle schede</b> (04/10, Luca: <i>«Hybrx prima di creare la scheda deve raccogliere più
 * dati; il builder deve permettere di creare o una singola scheda o più schede in base ai giorni selezionati;
 * deve tener conto di stile di vita e orari e del profilo»</i>, e sul mock <i>«calendario sì, regole come
 * oggi»</i>): cosa la pagina mostra della settimana dopo, cosa arriva al modello, e cosa finisce in calendario.
 */
class TheGymBuilderTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** Domenica 4 ottobre: la settimana dopo comincia lunedì 5. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 4);
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private final GymPlanWriter writer = mock(GymPlanWriter.class);
    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final LifestyleHours hours = mock(LifestyleHours.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final GymPlanFromCatalog fromCatalog = mock(GymPlanFromCatalog.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final MemoryService memory = mock(MemoryService.class);
    private final GymBuilder builder = builder(true);

    private GymBuilder builder(boolean fromTheCatalogue) {
        return new GymBuilder(writer, fromCatalog, fromTheCatalogue, plans, planned, hours, users,
                mock(HistoryAndRecordsService.class), events, memory, clock);
    }

    private static PlannedSessionView session(SportType sport, LocalDate on, SessionKind kind, String km) {
        return new PlannedSessionView(UUID.randomUUID(), sport, on, null, km == null ? null : new BigDecimal(km),
                null, null, null, null, PlannedStatus.PLANNED, null, null, kind);
    }

    private static GymBrief brief(boolean oneCard, DayOfWeek... days) {
        return new GymBrief(List.of(days), oneCard, GymSplit.COACH_DECIDES, 45, GymFocus.COACH_DECIDES,
                GymExperience.COACH_DECIDES, GymPlace.FULL_GYM, null);
    }

    // ---------- la pagina ----------

    /**
     * Sotto ogni giorno quando si può allenare, o l'altra seduta che c'è già; spuntato il giorno che ha già
     * una palestra; e l'avviso sul giorno prima delle ripetute, che è la regola con cui il server già
     * riorganizza la settimana.
     */
    @Test
    @DisplayName("la settimana dopo: le ore, l'altra seduta, la palestra già spuntata, l'avviso prima delle ripetute")
    void thePageShowsNextWeek() {
        when(hours.trainingWindows(ATHLETE, MONDAY))
                .thenReturn(Arrays.asList("19–21", null, null, null, null, null, null));
        when(planned.plannedBetween(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of(
                session(SportType.RUNNING, MONDAY.plusDays(1), SessionKind.EASY_RUN, "8"),
                session(SportType.STRENGTH, MONDAY.plusDays(2), null, null),
                session(SportType.RUNNING, MONDAY.plusDays(4), SessionKind.QUALITY, "10")));

        GymBuilderPage page = builder.page(ATHLETE, TODAY, Locale.ITALIAN);

        assertThat(page.days()).extracting(GymBuilderPage.Day::id)
                .containsExactly("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");
        assertThat(page.days().get(0).date()).isEqualTo(MONDAY);
        assertThat(page.days().get(0).window()).isEqualTo("19–21");
        assertThat(page.days().get(1).other()).isEqualTo(SportType.RUNNING);
        assertThat(page.days()).extracting(GymBuilderPage.Day::picked)
                .containsExactly(false, false, true, false, false, false, false);
        assertThat(page.warnings()).singleElement().satisfies(warning -> {
            assertThat(warning.id()).isEqualTo("THURSDAY");
            assertThat(warning.gymDay()).isEqualTo("giovedì");
            assertThat(warning.hardDay()).isEqualTo("venerdì");
            assertThat(warning.kind()).isEqualTo(SessionKind.QUALITY);
        });
        assertThat(page.facts().hours()).as("gli orari ci sono: una fascia basta").isTrue();
    }

    // ---------- cosa arriva al modello ----------

    /**
     * Le sedute attorno ai giorni scelti, il giorno prima e il giorno dopo, scritte dal server: il modello
     * non deve dedurre che venerdì c'è il lungo da una data.
     */
    @Test
    @DisplayName("al modello vanno le altre sedute accanto ai giorni scelti, e non le altre")
    void theModelHearsTheSessionsAround() {
        when(planned.plannedBetween(ATHLETE, MONDAY.minusDays(1), MONDAY.plusDays(7))).thenReturn(List.of(
                session(SportType.RUNNING, MONDAY.plusDays(4), SessionKind.QUALITY, "10"),
                session(SportType.RUNNING, MONDAY.plusDays(6), SessionKind.LONG_RUN, "18"),
                session(SportType.STRENGTH, MONDAY.plusDays(3), null, null)));

        List<String> around = builder.around(ATHLETE, TODAY, brief(false, DayOfWeek.THURSDAY));

        assertThat(around).containsExactly("Friday 2026-10-09: running, quality, 10 km");
    }

    // ---------- il bisogno (passo A del catalogo) ----------

    /**
     * Quello che un personal trainer chiederebbe, dai dati che Hybrx ha: le discipline pesate in sedute (anche da chi ha
     * scritto solo i chilometri), lo sport dell'obiettivo, la gara vicina, le gambe leggere il giorno prima delle
     * ripetute, le abitudini, gli esercizi già fatti con un carico.
     */
    /**
     * Il lungo si riconosce contro le corse della sua settimana: la pagina legge da lunedì a domenica, le gambe leggere
     * due giorni di più, e un 18 km della domenica prima faceva del 16 km di questa domenica una corsa facile - la
     * pagina avvisava per sabato, e la scheda di sabato aveva le gambe pesanti. Trovato dallo scan del ramo (05/10).
     */
    @Test
    @DisplayName("il lungo della domenica è lo stesso per l'avviso e per le gambe leggere, con la settimana prima")
    void theLongRunIsTheSameForTheWarningAndTheLegs() {
        PlannedSessionView longRun = session(SportType.RUNNING, MONDAY.plusDays(6), null, "16");
        PlannedSessionView before = session(SportType.RUNNING, MONDAY.minusDays(1), null, "18");
        when(hours.trainingWindows(ATHLETE, MONDAY))
                .thenReturn(Arrays.asList(null, null, null, null, null, null, null));
        when(planned.plannedBetween(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of(longRun));
        when(planned.plannedBetween(ATHLETE, MONDAY.minusDays(2), MONDAY.plusDays(8)))
                .thenReturn(List.of(before, longRun));
        when(users.getDisciplines(ATHLETE)).thenReturn(List.of());
        when(users.getGoals(ATHLETE)).thenReturn(List.of());

        assertThat(builder.page(ATHLETE, TODAY, Locale.ITALIAN).warnings())
                .extracting(GymBuilderPage.Warning::id).containsExactly("SATURDAY");
        assertThat(builder.needs(ATHLETE, TODAY, brief(false, DayOfWeek.SATURDAY)).lightLegsDays())
                .containsExactly(DayOfWeek.SATURDAY);
    }

    /**
     * I km arrivano dal database con due decimali ({@code NUMERIC(6,2)}, «20.00»): divisi tenendo la scala erano 2,50
     * sedute, e l'intero 2 - chi corre 20-24 km non contava come corridore. Trovato dallo scan del ramo (05/10).
     */
    @Test
    @DisplayName("i km con i decimali del database si arrotondano come quelli senza: 20,00 km sono tre sedute")
    void kmWithDecimalsRoundLikeWholeOnes() {
        assertThat(GymBuilder.sessionsOf(new app.hybrx.dto.AthleteDiscipline(SportType.RUNNING,
                new BigDecimal("20.00"), null))).isEqualTo(3);
        assertThat(GymBuilder.sessionsOf(new app.hybrx.dto.AthleteDiscipline(SportType.RUNNING,
                new BigDecimal("30.00"), null))).isEqualTo(4);
        assertThat(GymBuilder.sessionsOf(new app.hybrx.dto.AthleteDiscipline(SportType.RUNNING,
                new BigDecimal("3.00"), null))).as("una seduta almeno").isEqualTo(1);
    }

    @Test
    @DisplayName("il bisogno: sedute dai km, lo sport dell'obiettivo, la gara vicina, le gambe leggere, le abitudini")
    void theNeedsComeFromWhatHybrxKnows() {
        when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                new app.hybrx.dto.AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), null),
                new app.hybrx.dto.AthleteDiscipline(SportType.SWIMMING, null, 1),
                new app.hybrx.dto.AthleteDiscipline(SportType.STRENGTH, null, 2)));
        when(users.getGoals(ATHLETE)).thenReturn(List.of(app.hybrx.model.AthleteGoal.WEIGHT_LOSS,
                app.hybrx.model.AthleteGoal.MARATHON));
        when(memory.habitKeys(ATHLETE)).thenReturn(java.util.Set.of("adherence.strength.missed",
                "checkin.sleep.poor"));
        when(plans.catalogIdsWithALoad(ATHLETE)).thenReturn(java.util.Set.of("Barbell_Squat"));
        when(planned.plannedBetween(ATHLETE, MONDAY.minusDays(2), MONDAY.plusDays(8))).thenReturn(List.of(
                session(SportType.RUNNING, MONDAY.plusDays(4), SessionKind.QUALITY, "10")));
        when(events.between(ATHLETE, TODAY, TODAY.plusDays(GymBuilder.RACE_SOON_DAYS))).thenReturn(List.of(
                new app.hybrx.dto.AthleteEventView(UUID.randomUUID(), TODAY.plusDays(10),
                        app.hybrx.model.EventKind.RACE, "Mezza", null, SportType.RUNNING, 10, null, null, null, false)));

        app.hybrx.dto.GymNeeds needs = builder.needs(ATHLETE, TODAY,
                brief(false, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY));

        assertThat(needs.disciplines()).as("40 km sono cinque sedute; la palestra non e' una disciplina accanto")
                .containsExactlyInAnyOrderEntriesOf(Map.of(SportType.RUNNING, 5, SportType.SWIMMING, 1));
        assertThat(needs.goalSport()).as("il primo obiettivo con uno sport: il peso no").isEqualTo(SportType.RUNNING);
        assertThat(needs.raceSoon()).as("una mezza fra dieci giorni").isTrue();
        assertThat(needs.lightLegsDays()).as("giovedi', il giorno prima delle ripetute")
                .containsExactly(DayOfWeek.THURSDAY);
        assertThat(needs.lowAdherence()).isTrue();
        assertThat(needs.lowRecovery()).isTrue();
        assertThat(needs.withALoad()).containsExactly("Barbell_Squat");
    }

    @Test
    @DisplayName("una gara di un altro sport non mette la palestra in mantenimento, e senza abitudini niente cala")
    void anotherSportsRaceIsNotSoon() {
        when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                new app.hybrx.dto.AthleteDiscipline(SportType.CYCLING, null, 3)));
        when(memory.habitKeys(ATHLETE)).thenReturn(java.util.Set.of());
        when(events.between(ATHLETE, TODAY, TODAY.plusDays(GymBuilder.RACE_SOON_DAYS))).thenReturn(List.of(
                new app.hybrx.dto.AthleteEventView(UUID.randomUUID(), TODAY.plusDays(5),
                        app.hybrx.model.EventKind.RACE, "Mezza", null, SportType.RUNNING, 5, null, null, null, false)));

        app.hybrx.dto.GymNeeds needs = builder.needs(ATHLETE, TODAY, brief(false, DayOfWeek.MONDAY));

        assertThat(needs.raceSoon()).isFalse();
        assertThat(needs.lowAdherence()).isFalse();
        assertThat(needs.lowRecovery()).isFalse();
        assertThat(needs.lightLegsDays()).isEmpty();
    }

    @Test
    @DisplayName("la proposta viene dal catalogo, e con l'interruttore spento dallo scrittore di prima")
    void theSwitchPicksTheWriter() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(memory.habitKeys(ATHLETE)).thenReturn(java.util.Set.of());
        GymBrief brief = brief(false, DayOfWeek.MONDAY);

        builder.propose(ATHLETE, brief);
        verify(fromCatalog).draft(eq(ATHLETE), eq(brief), any(), any());
        verify(writer, never()).draft(any(), any(GymBrief.class), any());

        builder(false).propose(ATHLETE, brief);
        verify(writer).draft(eq(ATHLETE), eq(brief), any());
    }

    // ---------- il calendario ----------

    @Test
    @DisplayName("una scheda sola va in tutti i giorni scelti, dalla settimana dopo, per quattro settimane")
    void oneCardGoesOnEveryDay() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        UUID card = UUID.randomUUID();

        builder.putOnTheCalendar(ATHLETE, List.of(card),
                brief(true, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY));

        verify(planned).planGymCards(ATHLETE, Map.of(DayOfWeek.TUESDAY, card, DayOfWeek.THURSDAY, card,
                DayOfWeek.SATURDAY, card), 45, MONDAY, GymBuilder.CALENDAR_WEEKS);
    }

    @Test
    @DisplayName("una scheda per giorno: la prima al primo giorno scelto, e così via")
    void oneCardPerDayInOrder() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        UUID push = UUID.randomUUID();
        UUID pull = UUID.randomUUID();

        builder.putOnTheCalendar(ATHLETE, List.of(push, pull), brief(false, DayOfWeek.MONDAY, DayOfWeek.THURSDAY));

        verify(planned).planGymCards(ATHLETE, Map.of(DayOfWeek.MONDAY, push, DayOfWeek.THURSDAY, pull), 45,
                MONDAY, GymBuilder.CALENDAR_WEEKS);
    }

    /**
     * Il modello ne ha scritte due su tre: un giorno senza esercizi si scarta, e quale non si sa. Date per
     * posizione, la scheda del sabato finirebbe sul giovedì: meglio nessuna in calendario, e lo si dice.
     */
    @Test
    @DisplayName("meno schede dei giorni chiesti: niente calendario, invece di una scheda sul giorno sbagliato")
    void fewerCardsThanDaysStayOffTheCalendar() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);

        int written = builder.putOnTheCalendar(ATHLETE, List.of(UUID.randomUUID(), UUID.randomUUID()),
                brief(false, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY));

        assertThat(written).isZero();
        verify(planned, never()).planGymCards(any(), any(), anyInt(), any(), anyInt());
    }

    // ---------- la creazione ----------

    /** Le schede proposte si creano tutte, con il loro perché; il calendario solo se chiesto. */
    @Test
    @DisplayName("creare le schede proposte: tutte insieme, con il perché, e in calendario solo se chiesto")
    void createAllKeepsTheWordsAndAsksBeforeTheCalendar() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(plans.createBuilderPlans(eq(ATHLETE), any())).thenReturn(Optional.of(
                new TrainingPlanService.CoachPlansWritten(2, 2, List.of(first, second))));
        List<GymPlanWriter.Day> days = List.of(day("Spinta"), day("Trazione"));
        GymBrief brief = brief(false, DayOfWeek.MONDAY, DayOfWeek.THURSDAY);

        assertThat(builder.createAll(ATHLETE, days, brief, false).cards()).isEqualTo(2);
        verify(planned, never()).planGymCards(any(), any(), anyInt(), any(), anyInt());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrainingPlanService.CoachPlanDraft>> drafts = ArgumentCaptor.forClass(List.class);
        verify(plans).createBuilderPlans(eq(ATHLETE), drafts.capture());
        assertThat(drafts.getValue()).extracting(TrainingPlanService.CoachPlanDraft::summary)
                .containsExactly("Perché Spinta.", "Perché Trazione.");

        builder.createAll(ATHLETE, days, brief, true);
        verify(planned).planGymCards(ATHLETE, Map.of(DayOfWeek.MONDAY, first, DayOfWeek.THURSDAY, second), 45,
                MONDAY, GymBuilder.CALENDAR_WEEKS);
    }

    @Test
    @DisplayName("se le schede non si creano, la frase lo dice e il calendario non si tocca")
    void aRefusedCreationSaysSo() {
        when(plans.createBuilderPlans(eq(ATHLETE), any())).thenReturn(Optional.empty());

        GymBuilder.Created created = builder.createAll(ATHLETE, List.of(day("Spinta")),
                brief(false, DayOfWeek.MONDAY), true);

        assertThat(created.errorKey()).isEqualTo("plan.brief.error.notCreated");
        verify(planned, never()).planGymCards(any(), any(), anyInt(), any(), anyInt());
    }

    private static GymPlanWriter.Day day(String name) {
        return new GymPlanWriter.Day(name, "Perché " + name + ".",
                List.of(new ScannedExercise("Panca", List.of(new ScannedSet("8", null, null)), null)));
    }

    // ---------- le sedute in calendario ----------

    /**
     * Una palestra per giorno scelto, con la sua scheda e la sua durata; il giorno che ne ha già una si
     * salta, e le righe partono insieme.
     */
    @Test
    @DisplayName("in calendario: la scheda e la durata su ogni giorno, saltando quello con una palestra già")
    void theSessionsCarryTheCardAndTheLength() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService service = new PlannedSessionService(sessions,
                mock(app.hybrx.repository.ActivityRepository.class), mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));
        PlannedSession gymAlready = new PlannedSession(ATHLETE);
        gymAlready.describe(SportType.STRENGTH, MONDAY.plusDays(1), null, null, null, null, null);
        when(sessions.between(ATHLETE, MONDAY, MONDAY.plusDays(13))).thenReturn(List.of(gymAlready));
        UUID push = UUID.randomUUID();
        UUID pull = UUID.randomUUID();

        int written = service.planGymCards(ATHLETE, Map.of(DayOfWeek.TUESDAY, push, DayOfWeek.THURSDAY, pull),
                45, MONDAY, 2);

        assertThat(written).isEqualTo(3);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PlannedSession>> saved = ArgumentCaptor.forClass(List.class);
        verify(sessions).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(PlannedSession::getPlannedOn)
                .containsExactly(MONDAY.plusDays(3), MONDAY.plusDays(8), MONDAY.plusDays(10));
        assertThat(saved.getValue()).extracting(PlannedSession::getPlanId).containsExactly(pull, push, pull);
        assertThat(saved.getValue()).allSatisfy(session -> {
            assertThat(session.getSport()).isEqualTo(SportType.STRENGTH);
            assertThat(session.getDurationMin()).isEqualTo((short) 45);
        });
    }

    // ---------- il modulo ----------

    @Test
    @DisplayName("il modulo: almeno un giorno, al più sei, e quello che non si riconosce torna al suo valore")
    void theFormIsReadOnTheServer() {
        GymBriefForm none = new GymBriefForm();
        assertThat(none.read().errorKey()).isEqualTo("plan.brief.error.noDay");

        GymBriefForm seven = new GymBriefForm();
        seven.setGymDays(new ArrayList<>(Arrays.stream(DayOfWeek.values()).map(DayOfWeek::name).toList()));
        assertThat(seven.read().errorKey()).isEqualTo("plan.brief.error.tooManyDays");

        GymBriefForm typed = new GymBriefForm();
        typed.setGymDays(List.of("SATURDAY", "tuesday", "someday"));
        typed.setGymCards("one");
        typed.setGymMinutes("1000");
        typed.setGymExperience("<script>");
        typed.setGymPlace("home_dumbbells");
        typed.setGymPreferences("x".repeat(400));
        GymBrief brief = typed.read().brief();
        assertThat(brief.days()).as("in ordine di settimana, non di arrivo")
                .containsExactly(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        assertThat(brief.oneCard()).isTrue();
        assertThat(brief.cards()).isEqualTo(1);
        assertThat(brief.minutes()).isEqualTo(GymBrief.DEFAULT_MINUTES);
        assertThat(brief.experience()).isEqualTo(GymExperience.COACH_DECIDES);
        assertThat(brief.place()).isEqualTo(GymPlace.HOME_DUMBBELLS);
        assertThat(brief.preferences()).hasSize(app.hybrx.dto.TextLimits.GYM_PREFERENCES);
    }

    // ---------- il blocco del brief ----------

    /**
     * Solo dati, in inglese come il resto del prompt: i giorni per nome, una scheda o una per giorno e in che
     * ordine, la durata, l'esperienza e il luogo quando sono detti, le parole dell'atleta fra virgolette.
     */
    @Test
    @DisplayName("il brief al modello: i giorni, quante schede e in che ordine, la durata, chi è, dove, cosa vuole")
    void theBriefBlockSaysWhatWasAsked() {
        GymBrief asked = new GymBrief(List.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY), false, GymSplit.COACH_DECIDES,
                75, GymFocus.COACH_DECIDES, GymExperience.BEGINNER, GymPlace.HOME_DUMBBELLS,
                "niente \"stacco\" da terra");

        String block = GymPlanWriter.briefBlock(asked, List.of("Friday 2026-10-09: running, quality, 10 km"));

        assertThat(block)
                .contains("One card per day, in this order: Tuesday, Saturday. The first card is for Tuesday")
                .contains("about 75 minutes including the warm-up")
                .contains(GymExperience.BEGINNER.instruction())
                .contains(GymPlace.HOME_DUMBBELLS.instruction())
                .contains("in their own words: \"niente 'stacco' da terra\"")
                .contains("- Friday 2026-10-09: running, quality, 10 km");

        String plain = GymPlanWriter.briefBlock(brief(true, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), List.of());
        assertThat(plain)
                .contains("ONE card, a complete session, to repeat on each of these days: Monday, Wednesday.")
                .contains("- none planned")
                .as("quello che non è stato detto non si inventa")
                .doesNotContain("Experience in the gym").doesNotContain("Where they train")
                .doesNotContain("in their own words").doesNotContain("null");
    }
}
