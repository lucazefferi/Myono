package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.BoxAdvice;
import app.hybrx.model.DashboardBox;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * What the page is allowed to draw out of the store.
 *
 * <p>{@code stored} looked like the method with nothing in it to get wrong — one line, straight
 * through to a query — and it is where a real defect lived for as long as the eating card has
 * existed. Advice is stored per box, not per day, and the query reads every row whatever day it was
 * written on, deliberately: four of the five boxes want exactly that.
 *
 * <p>So last night's reading of the eating came back this morning and was drawn under tiles reading
 * 0 kcal, still quoting yesterday's dinner. Nothing in the freshness rules could see it: that
 * machinery decides when to spend a completion, and being current is not the same question as being
 * showable. Only the first one had an answer anywhere.
 *
 * <p>The rule is asserted here rather than only on {@code BoxAdvice} because the filter has to be on
 * the way out of the service: three controllers read through this one method, and a rule applied in
 * two of the three is the version an athlete finds.
 *
 * <p>The day the eating card is measured against is the day of eating, which begins at 04:00 — so
 * these tests also pin the boundary itself, and the fact that both boundaries come off a single
 * reading of the athlete's zone.
 */
class StoredAdviceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 3);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    private DashboardCommentRepository comments;
    private AthleteClock clock;
    private NutritionService nutrition;
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        comments = mock(DashboardCommentRepository.class);
        clock = mock(AthleteClock.class);
        nutrition = mock(NutritionService.class);
        service = new DashboardCommentService(
                comments,
                mock(OneShotCoach.class),
                mock(DashboardService.class),
                nutrition,
                mock(DailyEnergyService.class),
                mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class),
                mock(MemoryService.class),
                clock,
                mock(UserService.class),
                mock(TrainingHistoryService.class),
                mock(NextWorkoutService.class),
                mock(PlannedSessionService.class), mock(WeightLogService.class),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.hybrx.service.WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class))));
    }

    @Test
    @DisplayName("the eating advice is shown throughout the day of eating it is about")
    void todaysAdviceIsShown() {
        onFile(MONDAY, DashboardBox.NUTRITION);
        inDayOfEating(MONDAY);

        assertThat(service.stored(ATHLETE)).containsKey(DashboardBox.NUTRITION);
    }

    @Test
    @DisplayName("and is gone once that day has turned, without being deleted or rewritten")
    void yesterdaysAdviceIsNotShown() {
        onFile(MONDAY, DashboardBox.NUTRITION);
        inDayOfEating(TUESDAY);

        assertThat(service.stored(ATHLETE))
                .as("the row stays on file; the morning's advice is written over it at no extra cost")
                .doesNotContainKey(DashboardBox.NUTRITION);
    }

    /**
     * The boundary itself, at the hours it matters, through the real arithmetic.
     *
     * <p>03:30 is still the day before's eating — somebody finishing a late night has not started
     * tomorrow — and 04:30 is not. These are the only interesting cases the rule has, and the reason
     * {@code dayOfEatingAt} is a function of a named moment rather than of {@code now()}: mixed with
     * the wall clock, the one case the boundary exists for could only be asserted by running the
     * suite at half past three in the morning.
     *
     * <p>Four since 25/09: Davide, «finisce alle 04:00 ora locale, per i pasti e per l'allenamento»,
     * confirmed by Luca. It was five, then three ("modifichiamo orario di aggiornamento alle 03:00 ora
     * locale"); 03:30, which was the new day at three, is yesterday again - kept here as its own
     * assertion, because it is the hour the change is about.
     */
    @Test
    @DisplayName("half past three in the morning still belongs to yesterday's eating")
    void theBoundaryIsFourInTheMorning() {
        ZoneId rome = ZoneId.of("Europe/Rome");

        assertThat(AthleteClock.dayOfEatingAt(
                        LocalDate.of(2026, 8, 4).atTime(2, 30).atZone(rome)))
                .as("a late dinner belongs to the evening it is part of")
                .isEqualTo(LocalDate.of(2026, 8, 3));
        assertThat(AthleteClock.dayOfEatingAt(
                        LocalDate.of(2026, 8, 4).atTime(3, 30).atZone(rome)))
                .as("03:30 was the new day at three, and is yesterday at four")
                .isEqualTo(LocalDate.of(2026, 8, 3));
        assertThat(AthleteClock.dayOfEatingAt(
                        LocalDate.of(2026, 8, 4).atTime(4, 0).atZone(rome)))
                .as("04:00 exactly is the new day, not the old one")
                .isEqualTo(LocalDate.of(2026, 8, 4));
        assertThat(AthleteClock.dayOfEatingAt(
                        LocalDate.of(2026, 8, 4).atTime(4, 30).atZone(rome)))
                .as("breakfast starts the new one")
                .isEqualTo(LocalDate.of(2026, 8, 4));
    }

    /**
     * Il parere del cibo sparisce appena si registra un pasto (Luca, 03/10, con «Fino ad ora non hai mangiato nulla» scritto
     * alle 04:17 e ancora sulla carta alle 13:35, sopra 780 kcal: scelta la strada 1, «sparisce appena registri un pasto»).
     * Scritto prima dell'ultimo pasto della giornata non la descrive piu'; scritto dopo - il bottone - si'. Nessuna
     * riscrittura da sola: torna premendo «Come sto andando finora?».
     */
    @Test
    @DisplayName("il parere scritto prima di un pasto della giornata non si mostra; quello scritto dopo si'")
    void aMealLoggedAfterTheAdviceHidesIt() {
        Instant morning = Instant.parse("2026-08-03T02:17:00Z");
        Instant lunch = Instant.parse("2026-08-03T10:30:00Z");
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.NUTRITION, new BoxAdvice("Non hai mangiato nulla.", morning, MONDAY, false, 1, "facts"));
        when(comments.advice(ATHLETE)).thenReturn(stored);
        inDayOfEating(MONDAY);
        when(nutrition.lastMealAt(ATHLETE, MONDAY)).thenReturn(lunch);

        assertThat(service.stored(ATHLETE)).doesNotContainKey(DashboardBox.NUTRITION);

        Map<DashboardBox, BoxAdvice> asked = new EnumMap<>(DashboardBox.class);
        asked.put(DashboardBox.NUTRITION, new BoxAdvice("Sei a 780 kcal.", lunch.plusSeconds(600), MONDAY, false, 2, "facts"));
        when(comments.advice(ATHLETE)).thenReturn(asked);
        assertThat(service.stored(ATHLETE)).as("chiesto dopo il pasto, con il bottone").containsKey(DashboardBox.NUTRITION);

        when(nutrition.lastMealAt(ATHLETE, MONDAY)).thenReturn(null);
        // Una mappa nuova: stored() toglie dalla mappa che riceve, e quella di prima e' gia' senza il cibo.
        Map<DashboardBox, BoxAdvice> again = new EnumMap<>(DashboardBox.class);
        again.put(DashboardBox.NUTRITION, new BoxAdvice("Non hai mangiato nulla.", morning, MONDAY, false, 1, "facts"));
        when(comments.advice(ATHLETE)).thenReturn(again);
        assertThat(service.stored(ATHLETE)).as("senza pasti resta il parere del mattino").containsKey(DashboardBox.NUTRITION);
    }

    /**
     * The athlete's own day did not move with it.
     *
     * <p>They shared a constant until now, so this is what says they no longer do: the week's wrap-up
     * still turns at 05:00, which is the hour Davide named for it — "aggiornamento alle 05:00 così
     * evitiamo problema orario utc" — while the eating counter turns an hour earlier. Without an
     * assertion here, moving one of them again silently moves the other back.
     */
    @Test
    @DisplayName("the eating day turns at 04:00 and the athlete's own day still at 05:00")
    void theTwoBoundariesAreSeparate() {
        ZoneId rome = ZoneId.of("Europe/Rome");
        var fourThirty = LocalDate.of(2026, 8, 4).atTime(4, 30).atZone(rome);

        assertThat(AthleteClock.dayOfEatingAt(fourThirty)).isEqualTo(LocalDate.of(2026, 8, 4));
        assertThat(AthleteClock.wakingDayAt(fourThirty)).isEqualTo(LocalDate.of(2026, 8, 3));
    }

    /**
     * The boxes whose advice outlives a date, and the one whose stored text must never be drawn.
     *
     * <p>The last session's reading is about the last session until another one lands, and the
     * schedules card's is about the schedules; both carry a timestamp and stay true. Dating those
     * would blank half the dashboard every midnight and spend completions rewriting what was already
     * right.
     *
     * <p>The volume chart is dropped for a different reason, and it is the bug this assertion now
     * exists for. It gives no unprompted advice, so anything on file under it was written once —
     * months ago, in the first minute the card was ever drawn — and shown ever since as though it
     * were current. On a real screen that was a sentence stamped 03/08 00:19 still being read on the
     * evening of the 7th. Writing and showing are one permission: a box that does not write has
     * nothing to show.
     */
    @Test
    @DisplayName("a box that never writes shows nothing, and the rest survive the night")
    void onlyBoxesThatWriteAreShown() {
        Map<DashboardBox, BoxAdvice> everyBox = new EnumMap<>(DashboardBox.class);
        for (DashboardBox box : DashboardBox.values()) {
            everyBox.put(box, advice(MONDAY));
        }
        when(comments.advice(ATHLETE)).thenReturn(everyBox);
        inDayOfEating(TUESDAY);

        assertThat(service.stored(ATHLETE).keySet())
                .as("the eating card is dated and gone; the volume chart never had a voice")
                .containsExactlyInAnyOrder(
                        DashboardBox.LOAD,
                        DashboardBox.LAST_SESSION,
                        DashboardBox.PLANS);
    }

    /**
     * Each athlete's own day, not the server's.
     *
     * <p>Both boundaries come off <b>one</b> reading of the clock, which is the point of the
     * assertion: asking per box would be five reads of the same row and — worse — a page that
     * straddles 04:00 mid-render, showing a counter for one day under advice about another.
     *
     * <p>L'asserzione e' passata da {@code zoneOf} a {@code now} quando la lettura si e' unificata.
     * E' lo stesso controllo, sul metodo che adesso porta sia il fuso sia le due date: il valore
     * unico esiste proprio perche' non ci sia piu' niente da rileggere.
     */
    @Test
    @DisplayName("both day boundaries come from one reading of the athlete's clock")
    void oneZoneLookupForTheWholePage() {
        Map<DashboardBox, BoxAdvice> everyBox = new EnumMap<>(DashboardBox.class);
        for (DashboardBox box : DashboardBox.values()) {
            everyBox.put(box, advice(MONDAY));
        }
        when(comments.advice(ATHLETE)).thenReturn(everyBox);
        inDayOfEating(MONDAY);

        service.stored(ATHLETE);

        org.mockito.Mockito.verify(clock).now(ATHLETE);
        org.mockito.Mockito.verify(clock, org.mockito.Mockito.never()).today(ATHLETE);
        org.mockito.Mockito.verify(clock, org.mockito.Mockito.never()).zoneOf(ATHLETE);
    }

    private void onFile(LocalDate day, DashboardBox box) {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(box, advice(day));
        when(comments.advice(ATHLETE)).thenReturn(stored);
    }

    /**
     * Puts the athlete inside a given day of eating, whatever the wall clock says.
     *
     * <p>Mezzogiorno, e la data di alimentazione non si stabilisce piu' a parte: il servizio la
     * ricava dallo stesso istante da cui ricava il giorno di calendario, con l'aritmetica vera. Era
     * una seconda lettura dell'orologio, ed e' cosi' che una pagina finiva per mostrare un contatore
     * di un giorno sotto un consiglio di un altro.
     */
    private void inDayOfEating(LocalDate day) {
        ZoneId rome = ZoneId.of("Europe/Rome");
        when(clock.now(ATHLETE))
                .thenReturn(new app.hybrx.dto.AthleteNow(rome, day, java.time.LocalTime.NOON));
    }

    private static BoxAdvice advice(LocalDate day) {
        return new BoxAdvice("Hai mangiato 250 kcal.", Instant.now(), day, false, 1, "facts");
    }
}
