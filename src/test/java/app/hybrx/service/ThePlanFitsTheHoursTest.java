package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AdaptedWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.DayMoment;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.WeekAvailabilityRepository;

/**
 * La settimana del piano a lungo termine messa nei giorni degli orari (Luca, 29/10: «La settimana deve di default [essere]
 * caricata con le attività previste dal piano a lungo termine, modificata in base alle disponibilità dell'utente», con «Va
 * bene così»; docs/lavoro/SETTIMANA-ADATTIVA.md, fase B2).
 *
 * <p>Dal servizio della pagina giù fino a {@link WeekRearranger}, senza mock in mezzo: finti solo i repository, il profilo e
 * l'orologio, e le righe sono entità vere che la conferma sposta davvero.
 */
class ThePlanFitsTheHoursTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID CYCLE = UUID.randomUUID();
    /** Giovedì 29 ottobre: la settimana che si guarda è la prossima, dal 2 novembre. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private static final LocalDate MON = LocalDate.of(2026, 11, 2);

    private final PlannedSessionRepository repository = mock(PlannedSessionRepository.class);
    private final WeekAvailabilityRepository hours = mock(WeekAvailabilityRepository.class);
    private final List<PlannedSession> rows = new ArrayList<>();
    private AdaptedWeekService adapted;
    private WeekRearrangementService rearrangement;
    private PlannedSession quality;
    private PlannedSession walk;

    private static PlannedSession row(SportType sport, SessionKind kind, LocalDate day, String km, int minutes,
            boolean fromThePlan) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : new BigDecimal(km), (short) minutes, null, null);
        session.classify(kind);
        if (fromThePlan) {
            session.writtenBy(CYCLE);
        }
        return session;
    }

    /** Lunedì 90′ la sera, martedì no, mercoledì 2 h, giovedì no, venerdì 1 h, sabato 3 h il mattino, domenica no. */
    private static List<DayAvailability> theHours() {
        return Arrays.stream(DayOfWeek.values()).map(day -> switch (day) {
            case MONDAY -> new DayAvailability(day, 90, Set.of(DayMoment.EVENING), null);
            case WEDNESDAY -> new DayAvailability(day, 120, Set.of(DayMoment.MORNING, DayMoment.EVENING), null);
            case FRIDAY -> new DayAvailability(day, 60, Set.of(DayMoment.AFTERNOON), null);
            case SATURDAY -> new DayAvailability(day, 180, Set.of(DayMoment.MORNING), null);
            default -> DayAvailability.rest(day);
        }).toList();
    }

    @BeforeEach
    void setUp() {
        quality = row(SportType.RUNNING, SessionKind.QUALITY, MON.plusDays(1), "8", 50, true);
        PlannedSession gym = row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(2), null, 60, true);
        PlannedSession longRun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(5), "18", 110, true);
        // Scritta a mano, su un giorno che gli orari dicono di riposo: è dell'atleta, e il motore ci gira intorno.
        walk = row(SportType.WALKING, null, MON.plusDays(3), null, 30, false);
        rows.addAll(List.of(quality, gym, walk, longRun));

        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(rows);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(ask -> {
            java.util.Collection<UUID> ids = ask.getArgument(1);
            return rows.stream().filter(r -> ids.contains(r.getId())).toList();
        });
        when(hours.inForce(eq(ATHLETE), any()))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(MON.minusWeeks(1), true, theHours())));
        UserService users = mock(UserService.class);
        when(users.getWeekPreferences(ATHLETE))
                .thenReturn(new UserService.WeekPreferences(false));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        WeekAvailabilityService availability = new WeekAvailabilityService(hours);
        rearrangement = new WeekRearrangementService(repository, users, clock,
                mock(PlannedSessionService.class), mock(HeavyLegs.class), mock(MemoryService.class), mock(GymPain.class),
                mock(app.hybrx.repository.AthleteEventRepository.class), mock(app.hybrx.repository.DailyCheckInRepository.class),
                mock(app.hybrx.repository.PlannedSessionEaseRepository.class), availability);
        adapted = new AdaptedWeekService(rearrangement, availability, AStaleYesNeverReachesTheModelTest.bundle());
    }

    private AdaptedWeek week() {
        return adapted.of(ATHLETE, MON, Locale.ITALIAN).orElseThrow();
    }

    @Test
    @DisplayName("martedì non si allena: le ripetute vanno dove c'è il tempo, e il perché è a parole, senza soglie")
    void aRestDayMovesTheSessionAndSaysWhy() {
        AdaptedWeek week = week();

        assertThat(week.moves()).hasSize(1);
        AdaptedWeek.Change move = week.moves().get(0);
        assertThat(move.from()).isEqualTo(1);
        assertThat(move.look()).as("il primo spostamento ha la tinta più chiara").isEqualTo("c0");
        assertThat(move.title()).isEqualTo("Le ripetute · 8 km");
        assertThat(move.why()).startsWith("Da martedì a ").contains("Martedì non ti alleni.")
                .doesNotContain("dolore").doesNotContain("vale come").doesNotContainPattern("\\d+%");
        assertThat(week.plan().get(1).look()).as("il giorno lasciato nel piano porta la sua tinta").isEqualTo("c0");
        assertThat(week.plan().get(1).touches()).isEqualTo("0");
        AdaptedWeek.Day landed = week.adapted().get(move.to());
        assertThat(landed.look()).isEqualTo("c0");
        assertThat(landed.items()).extracting(AdaptedWeek.Item::sport).contains(SportType.RUNNING);
        assertThat(week.adapted().get(1).items()).as("martedì resta vuoto").isEmpty();
        assertThat(move.path()).startsWith("M150 2 C 150 26, ");
    }

    @Test
    @DisplayName("il giorno d'arrivo dice il suo tempo e quando: le ripetute a lunedì, «Lunedì hai 1 h 30′: sera.»")
    void theDayItLandsOnSaysItsTime() {
        AdaptedWeek.Change move = week().moves().get(0);

        assertThat(move.to()).as("il giorno più vicino con il tempo, e senza la palestra").isZero();
        assertThat(move.why()).isEqualTo("Da martedì a lunedì. Martedì non ti alleni. Lunedì hai 1 h 30′: sera.");
    }

    @Test
    @DisplayName("un lento spostato al giorno prima del lungo si accorcia, e il perché sta sul giorno dove arriva")
    void aShorterRunSaysWhyWhereItLands() {
        // Il lento di giovedì (riposo) e la palestra di venerdì: venerdì ha un'ora, il lento ci va e il giorno dopo c'è il lungo.
        rows.add(row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(3), "6", 40, true));
        rows.add(row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(4), null, 60, true));
        AdaptedWeek week = week();

        AdaptedWeek.Change shorter = week.changes().stream().filter(c -> c.op() == AdaptedWeek.Op.SHORTEN).findFirst()
                .orElseThrow();
        AdaptedWeek.Change itsMove = week.moves().stream().filter(m -> m.from() == shorter.from()).findFirst().orElseThrow();
        assertThat(shorter.to()).as("il giorno dove il lento finisce").isEqualTo(itsMove.to()).isNotEqualTo(shorter.from());
        assertThat(shorter.title()).isEqualTo("Il lento · 6 km → 4 km");
        assertThat(week.adapted().get(shorter.to()).touches().split(" ")).as("toccando il giorno d'arrivo si legge anche questo")
                .contains(String.valueOf(shorter.k()), String.valueOf(itsMove.k()));
        assertThat(week.adapted().get(shorter.to()).isEased()).isTrue();
    }

    @Test
    @DisplayName("i giorni «Non mi alleno» degli orari sono i giorni in cui non si allena mai, anche per la chat")
    void theRestDaysAreTheNeverDays() {
        // Luca, 29/10: «unifica i giorni in cui non mi alleno». Una cosa sola, scelta negli orari settimana per settimana; la
        // chat, sulla settimana di oggi, li dice nel riepilogo della proposta («niente di martedì, giovedì, domenica»).
        assertThat(rearrangement.propose(ATHLETE, Set.of(), null, null).habits().never())
                .containsExactlyInAnyOrder(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SUNDAY);
    }

    @Test
    @DisplayName("una seduta scritta a mano non si sposta, nemmeno su un giorno di riposo")
    void aHandWrittenSessionStays() {
        AdaptedWeek week = week();

        assertThat(week.changes()).noneMatch(c -> c.from() == 3);
        assertThat(week.adapted().get(3).items()).extracting(AdaptedWeek.Item::sport).containsExactly(SportType.WALKING);
        assertThat(week.stays()).as("palestra, lungo e camminata restano: un filo dritto").containsExactly(2, 3, 5);
    }

    @Test
    @DisplayName("orari mai impostati, o nessuna seduta di un piano: niente da adattare")
    void nothingToFit() {
        when(hours.inForce(eq(ATHLETE), any())).thenReturn(Optional.empty());
        assertThat(adapted.of(ATHLETE, MON, Locale.ITALIAN)).isEmpty();

        when(hours.inForce(eq(ATHLETE), any()))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(MON, false, theHours())));
        rows.removeIf(r -> r.getMacroCycleId() != null);
        assertThat(adapted.of(ATHLETE, MON, Locale.ITALIAN)).isEmpty();
    }

    @Test
    @DisplayName("«Va bene così» sposta e conferma, ma solo se la settimana è quella che la pagina mostrava")
    void itAppliesWhatWasSeen() {
        String seen = week().fingerprint();

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, "un'altra")).isEqualTo("adapted.error.changed");
        assertThat(quality.getPlannedOn()).isEqualTo(MON.plusDays(1));
        verify(hours, never()).save(any(), any(), any(), anyBoolean());

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, seen)).isNull();
        assertThat(quality.getPlannedOn()).isNotEqualTo(MON.plusDays(1));
        assertThat(quality.isMoved()).isTrue();
        verify(hours).save(eq(ATHLETE), eq(MON), any(), eq(true));
    }

    @Test
    @DisplayName("«Tieni il piano com'era» conferma la settimana e non sposta niente")
    void keepingThePlanMovesNothing() {
        assertThat(adapted.confirm(ATHLETE, TODAY, MON, false, null)).isNull();

        assertThat(quality.getPlannedOn()).isEqualTo(MON.plusDays(1));
        verify(hours).save(eq(ATHLETE), eq(MON), any(), eq(true));
    }

    @Test
    @DisplayName("il controllo del mattino guarda solo le sedute di un piano: quella scritta a mano non la tocca")
    void theMorningCheckLeavesTheHandWrittenAlone() {
        assertThat(rearrangement.fromAPlanOn(ATHLETE, MON.plusDays(3))).extracting(PainAdaptation.Planned::id)
                .doesNotContain(walk.getId()).contains(quality.getId());
    }

    @Test
    @DisplayName("una settimana oltre il mese impostabile non si conferma")
    void tooFarIsRefused() {
        assertThat(adapted.confirm(ATHLETE, TODAY, MON.plusWeeks(8), true, "")).isEqualTo("availability.error.confirm");
        verify(hours, never()).save(any(), any(), any(), anyBoolean());
    }
}
