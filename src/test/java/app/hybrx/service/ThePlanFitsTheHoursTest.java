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
    private final PlanCalendar calendar = mock(PlanCalendar.class);
    private final app.hybrx.repository.AthleteEventRepository events = mock(app.hybrx.repository.AthleteEventRepository.class);
    private final UserService users = mock(UserService.class);
    private AdaptedWeekService adapted;
    private WeekRearrangementService rearrangement;
    private final app.hybrx.repository.PlannedSessionEaseRepository eases =
            mock(app.hybrx.repository.PlannedSessionEaseRepository.class);
    private final app.hybrx.repository.PainReportRepository pains = mock(app.hybrx.repository.PainReportRepository.class);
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
            case MONDAY -> new DayAvailability(day, 90, null);
            case WEDNESDAY -> new DayAvailability(day, 120, null);
            case FRIDAY -> new DayAvailability(day, 60, null);
            case SATURDAY -> new DayAvailability(day, 180, null);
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
        when(users.getWeekPreferences(ATHLETE))
                .thenReturn(new UserService.WeekPreferences(false, null));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        WeekAvailabilityService availability = new WeekAvailabilityService(hours);
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        rearrangement = new WeekRearrangementService(repository, users, clock,
                mock(PlannedSessionService.class), mock(HeavyLegs.class), mock(MemoryService.class), mock(GymPain.class),
                events, mock(app.hybrx.repository.DailyCheckInRepository.class), eases, availability, pains);
        adapted = new AdaptedWeekService(rearrangement, availability, calendar, AStaleYesNeverReachesTheModelTest.bundle(),
                repository);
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
        assertThat(move.path()).startsWith("M150 2 C 150 30, ").as("fino in fondo alla banda, senza punta").endsWith(" 48");
    }

    @Test
    @DisplayName("il giorno d'arrivo dice il suo tempo: le ripetute a lunedì, «Lunedì hai 1 h 30′.» (il «quando» fino al 02/11)")
    void theDayItLandsOnSaysItsTime() {
        AdaptedWeek.Change move = week().moves().get(0);

        assertThat(move.to()).as("il giorno più vicino con il tempo, e senza la palestra").isZero();
        assertThat(move.why()).isEqualTo("Da martedì a lunedì. Martedì non ti alleni. Lunedì hai 1 h 30′.");
    }

    @Test
    @DisplayName("un lento chiesto il giorno prima del lungo si accorcia, e il perché sta sul giorno dove arriva")
    void aShorterRunSaysWhyWhereItLands() {
        // Il lento di giovedì (riposo) chiesto venerdì, il giorno prima del lungo: venerdì ha un'ora, la palestra di venerdì
        // lascia il posto. Chiesto, perché da solo il motore non mette due corse di fila (30/10).
        PlannedSession easy = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(3), "6", 40, true);
        rows.add(easy);
        rows.add(row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(4), null, 60, true));
        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, new app.hybrx.dto.WeekRequest(Set.of(),
                java.util.Map.of(easy.getId(), MON.plusDays(4)), java.util.Map.of()), Locale.ITALIAN).orElseThrow().week();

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
        assertThat(week.moves()).extracting(AdaptedWeek.Change::from).as("palestra, lungo e camminata restano")
                .doesNotContain(2, 3, 5);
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
    @DisplayName("«Applica» sposta e conferma, ma solo se la settimana è quella che la pagina mostrava")
    void itAppliesWhatWasSeen() {
        String seen = week().fingerprint();

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, "un'altra", null, Locale.ITALIAN)).isEqualTo("adapted.error.changed");
        assertThat(quality.getPlannedOn()).isEqualTo(MON.plusDays(1));
        verify(hours, never()).save(any(), any(), any(), anyBoolean());

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, seen, null, Locale.ITALIAN)).isNull();
        assertThat(quality.getPlannedOn()).isNotEqualTo(MON.plusDays(1));
        assertThat(quality.isMoved()).isTrue();
        verify(hours).save(eq(ATHLETE), eq(MON), any(), eq(true));
    }

    @Test
    @DisplayName("una corsa del piano saltata si riprende sui lenti, e una volta sola")
    void aSkippedRunIsWonBackOnce() {
        // M1, 30/10 (DA-FARE §49): la riconciliazione riprendeva solo i km che toglieva lei, e un lento saltato era perso in
        // silenzio. Lunedì il lento del piano è saltato; mercoledì (due ore, con la palestra) ha un altro lento, che può crescere
        // di un quinto. Venerdì no: è il giorno prima del lungo, e lì non si allunga niente.
        PlannedSession skipped = row(SportType.RUNNING, SessionKind.EASY_RUN, MON, "6", 40, true);
        skipped.skip(app.hybrx.model.SkipReason.CHOSE_NOT_TO);
        PlannedSession wednesday = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(2), "6", 40, true);
        rows.addAll(List.of(skipped, wednesday));

        AdaptedWeek week = week();
        assertThat(week.changes()).as("il lento di mercoledì si allunga").anyMatch(c -> c.op() == AdaptedWeek.Op.EXTEND
                && c.from() == 2);

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), null, Locale.ITALIAN)).isNull();
        assertThat(wednesday.getDistanceKm()).isGreaterThan(new BigDecimal("6"));
        assertThat(skipped.isVolumeRecovered()).as("i km di lunedì sono ripresi").isTrue();
        assertThat(week().changes()).as("e non si riprendono una seconda volta")
                .noneMatch(c -> c.op() == AdaptedWeek.Op.EXTEND);
    }

    @Test
    @DisplayName("«Lascia com'è» conferma la settimana e non sposta niente")
    void keepingThePlanMovesNothing() {
        assertThat(adapted.confirm(ATHLETE, TODAY, MON, false, null, null, Locale.ITALIAN)).isNull();

        assertThat(quality.getPlannedOn()).isEqualTo(MON.plusDays(1));
        verify(hours).save(eq(ATHLETE), eq(MON), any(), eq(true));
    }

    /**
     * Una settimana piena: lunedì la palestra (un'ora su 90 minuti), mercoledì e venerdì un lento, sabato il lungo, e un lento
     * il giovedì, che è riposo e non ha un giorno dove stare - due corse in un giorno costano più di un lento perso.
     */
    private PlannedSession aFullWeek() {
        rows.clear();
        PlannedSession thursday = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(3), "8", 48, true);
        rows.addAll(List.of(row(SportType.STRENGTH, SessionKind.STRENGTH, MON, null, 60, true),
                row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(2), "8", 48, true), thursday,
                row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(4), "8", 48, true),
                row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(5), "18", 110, true)));
        return thursday;
    }

    @Test
    @DisplayName("il lento che salta: i suoi km li riprende il lento di mercoledì, al più un quinto, nel tempo del giorno")
    void theLostKmComeBack() {
        PlannedSession thursday = aFullWeek();
        PlannedSession wednesday = rows.get(1);
        AdaptedWeek week = week();

        assertThat(week.changes()).extracting(AdaptedWeek.Change::op)
                .containsExactly(AdaptedWeek.Op.DROP, AdaptedWeek.Op.EXTEND);
        AdaptedWeek.Change longer = week.changes().get(1);
        assertThat(longer.title()).isEqualTo("Il lento · 8 km → 9,5 km");
        assertThat(longer.from()).as("non il lento di venerdì, la vigilia del lungo").isEqualTo(2);
        assertThat(week.adapted().get(2).isLonger()).isTrue();
        assertThat(week.conflict()).as("un lento non è una seduta chiave").isNull();

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), null, Locale.ITALIAN)).isNull();
        assertThat(wednesday.getDistanceKm()).isEqualByComparingTo("9.5");
        assertThat(wednesday.getDurationMin()).isEqualTo((short) 57);
        assertThat(thursday.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.SKIPPED);
    }

    @Test
    @DisplayName("nello scarico prima di una gara segnata il lento perso non si riprende")
    void notInTheTaper() {
        aFullWeek();
        app.hybrx.model.AthleteEvent race = mock(app.hybrx.model.AthleteEvent.class);
        when(race.getKind()).thenReturn(app.hybrx.model.EventKind.RACE);
        when(race.getEventOn()).thenReturn(MON.plusDays(13));
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(eq(ATHLETE), any(), any())).thenReturn(List.of(race));

        assertThat(week().changes()).extracting(AdaptedWeek.Change::op).containsExactly(AdaptedWeek.Op.DROP);
    }

    /**
     * M1b (DA-FARE §49, 02/11): una seduta chiave saltata si riprendeva solo come km sparsi sui lenti. Luca: le due soluzioni
     * nel riquadro, e sceglie l'atleta - rifarla in un giorno libero della settimana, o accettare la settimana più leggera.
     */
    @Test
    @DisplayName("le ripetute saltate: «Il piano non torna», rifarle in un giorno libero o accettare la settimana più leggera")
    void aSkippedKeySessionAsks() {
        quality.skip(app.hybrx.model.SkipReason.CHOSE_NOT_TO);
        AdaptedWeek week = week();

        assertThat(week.conflict()).isNotNull();
        assertThat(week.conflict().why()).startsWith("Le ripetute di martedì sono saltate");
        assertThat(week.conflict().options()).extracting(app.hybrx.dto.PlanConflict.Option::code)
                .as("rifarle, o la settimana più leggera; accorciarle no").contains("move", "accept")
                .doesNotContain("shorten");
        assertThat(week.conflict().options().get(0).text()).startsWith("Rifarle ");
        assertThat(week.changes()).as("i loro km non vanno sui lenti").noneMatch(c -> c.op() == AdaptedWeek.Op.EXTEND);

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), "move", Locale.ITALIAN)).isNull();
        assertThat(quality.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.PLANNED);
        assertThat(quality.getPlannedOn()).isNotEqualTo(MON.plusDays(1));
    }

    /**
     * <b>Tolta oggi per un dolore, «Riorganizza» propone di rimetterla</b> (07/11, Luca: <i>«Seduta saltata per dolore,
     * riorganizza, deve proporre di rimetterla. Dipende quando. Riorganizza stesso giorno? Sì»</i>, e alla domanda: solo se il
     * dolore non la carica più). Le ripetute tolte oggi tornano, con la loro riga «torna», e «Applica» le riapre; non c'è «Il
     * piano non torna», perché tornano. Con il polpaccio ancora a 5 restano tolte, e si chiede come prima.
     */
    @Test
    @DisplayName("tolta oggi per un dolore che non la carica più: «Riorganizza» la rimette, e «Applica» la riapre")
    void aSessionDroppedTodayForAPainComesBack() {
        quality.skip(app.hybrx.model.SkipReason.CHOSE_NOT_TO);
        when(eases.droppedSince(eq(ATHLETE), any(), any())).thenReturn(Set.of(quality.getId()));
        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(Set.of(), java.util.Map.of(), java.util.Map.of());

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week();
        assertThat(week.changes()).filteredOn(c -> c.op() == AdaptedWeek.Op.BACK).singleElement()
                .satisfies(back -> {
                    assertThat(back.title()).startsWith("Le ripetute");
                    assertThat(back.why()).startsWith("Tolta oggi per il dolore, che non la carica più: torna ");
                });
        assertThat(week.back()).isEqualTo(1);
        assertThat(week.conflict()).as("tornano: niente «Il piano non torna»").isNull();
        assertThat(week.plan().get(1).items()).as("nel piano barrate, dov'erano").singleElement()
                .satisfies(item -> assertThat(item.dropped()).isTrue());
        assertThat(week.adapted().stream().flatMap(d -> d.items().stream()))
                .as("nella settimana ci sono").anyMatch(item -> item.sport() == SportType.RUNNING && item.km() != null
                        && item.km().compareTo(new BigDecimal("8")) == 0);

        assertThat(adapted.applyRequest(ATHLETE, MON, request, week.fingerprint(), null, Locale.ITALIAN)).isNull();
        assertThat(quality.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("tolta oggi, ma il dolore la carica ancora: resta tolta, e si chiede come prima")
    void aSessionThePainStillLoadsStaysOff() {
        quality.skip(app.hybrx.model.SkipReason.CHOSE_NOT_TO);
        when(eases.droppedSince(eq(ATHLETE), any(), any())).thenReturn(Set.of(quality.getId()));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new app.hybrx.repository.PainReportRepository.PainReport(
                app.hybrx.model.BodyArea.CALF, app.hybrx.model.BodyArea.Side.LEFT, 5, TODAY, null, null)));
        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(Set.of(), java.util.Map.of(), java.util.Map.of());

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week();
        assertThat(week.back()).isZero();
        assertThat(week.conflict()).as("le ripetute saltate: si chiede come prima").isNotNull();
        assertThat(quality.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.SKIPPED);
    }

    @Test
    @DisplayName("le ripetute saltate, «Accettare la settimana più leggera»: restano saltate, e non si chiede più")
    void aSkippedKeySessionCanBeLetGo() {
        quality.skip(app.hybrx.model.SkipReason.CHOSE_NOT_TO);
        AdaptedWeek week = week();

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), "accept", Locale.ITALIAN)).isNull();
        assertThat(quality.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.SKIPPED);
        assertThat(quality.isVolumeRecovered()).isTrue();
        assertThat(week().conflict()).as("non si chiede una seconda volta").isNull();
    }

    @Test
    @DisplayName("il lungo che non sta in nessun giorno: «Il piano non torna», con i km e le soluzioni che tengono le regole")
    void theLongRunThatDoesNotFit() {
        rows.removeIf(r -> r.getSessionKind() == SessionKind.LONG_RUN);
        PlannedSession longRun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(5), "18", 200, true);
        rows.add(longRun);
        when(calendar.canReplan(eq(ATHLETE), eq(CYCLE), eq(MON))).thenReturn(true);
        AdaptedWeek week = week();

        assertThat(week.conflict()).isNotNull();
        assertThat(week.conflict().why())
                .isEqualTo("Il lungo è la seduta chiave della settimana: senza, arrivi a 8 km, e il piano ne chiede 26.");
        assertThat(week.conflict().options()).extracting(app.hybrx.dto.PlanConflict.Option::code)
                .as("nessun giorno ha 200 minuti: niente da spostare").containsExactly("shorten", "accept", "replan");
        assertThat(week.conflict().options().get(0).text()).isEqualTo("Accorciarlo a 16 km sabato, che ha 3 h");

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), null, Locale.ITALIAN))
                .as("senza una scelta non si applica niente").isEqualTo("adapted.error.changed");
        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), "move", Locale.ITALIAN))
                .as("una soluzione che non c'è").isEqualTo("adapted.error.changed");
        assertThat(longRun.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.PLANNED);

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week.fingerprint(), "shorten", Locale.ITALIAN)).isNull();
        assertThat(longRun.getDistanceKm()).isEqualByComparingTo("16");
        assertThat(longRun.getPlannedOn()).isEqualTo(MON.plusDays(5));
        verify(calendar, never()).replanFrom(any(), any(), any(), any());
    }

    @Test
    @DisplayName("«Ripianificare il resto del blocco»: il lungo salta e il piano si riscrive dal lunedì dopo")
    void replanTheRest() {
        rows.removeIf(r -> r.getSessionKind() == SessionKind.LONG_RUN);
        PlannedSession longRun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(5), "18", 200, true);
        rows.add(longRun);
        when(calendar.canReplan(eq(ATHLETE), eq(CYCLE), eq(MON))).thenReturn(true);

        assertThat(adapted.confirm(ATHLETE, TODAY, MON, true, week().fingerprint(), "replan", Locale.ITALIAN)).isNull();

        assertThat(longRun.getStatus()).isEqualTo(app.hybrx.model.PlannedStatus.SKIPPED);
        verify(calendar).replanFrom(ATHLETE, CYCLE, MON.plusWeeks(1), Locale.ITALIAN);
    }

    // ---------- «Ripianifica la settimana» (30/10): quello che l'atleta chiede a parole ----------

    private static app.hybrx.dto.WeekRequest cannot(LocalDate... days) {
        return new app.hybrx.dto.WeekRequest(Set.of(days), java.util.Map.of(), java.util.Map.of());
    }

    @Test
    @DisplayName("«mercoledì non posso»: la palestra lascia mercoledì, e il perché dice che l'ha detto lui")
    void aDayTheyCannot() {
        PlannedSession gym = rows.get(1);
        AdaptedWeekService.Preview preview = adapted.ofRequest(ATHLETE, MON, cannot(MON.plusDays(2)), Locale.ITALIAN)
                .orElseThrow();

        assertThat(preview.possible()).isTrue();
        AdaptedWeek.Change itsMove = preview.week().moves().stream().filter(m -> m.from() == 2).findFirst().orElseThrow();
        assertThat(itsMove.why()).contains("Mercoledì non puoi, me l'hai detto.");
        assertThat(preview.week().adapted().get(2).items()).as("mercoledì resta vuoto").isEmpty();
        assertThat(preview.week().adapted().get(2).rest()).as("e si scrive «riposo»").isTrue();
        assertThat(preview.week().adapted().get(0).rest()).as("lunedì ha un'ora e mezza: non è un riposo").isFalse();
        assertThat(gym.getPlannedOn()).as("l'anteprima non scrive").isEqualTo(MON.plusDays(2));
    }

    @Test
    @DisplayName("«venerdì ho solo mezz'ora»: il lento da 40 minuti lascia venerdì; senza un giorno libero salta, e si chiede")
    void aDayWithLessTime() {
        rows.add(row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(4), "6", 40, true));
        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(Set.of(), java.util.Map.of(),
                java.util.Map.of(MON.plusDays(4), 30));

        AdaptedWeekService.Preview preview = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow();
        AdaptedWeek week = preview.week();

        assertThat(week.adapted().get(4).items()).as("venerdì non tiene un lento da 40").isEmpty();
        // Luca, 02/11: «non va bene mettere due sedute assieme nello stesso giorno, doveva sacrificarne una», e la domanda.
        assertThat(week.changes()).as("nessun giorno libero: salta, invece di finire accanto a un'altra seduta")
                .anyMatch(c -> c.from() == 4 && c.op() == AdaptedWeek.Op.DROP);
        assertThat(preview.doublesWouldKeep()).as("con due sedute in un giorno resterebbe: si chiede").isEqualTo(1);

        AdaptedWeekService.Preview together = adapted.ofRequest(ATHLETE, MON, request.doubling(true), Locale.ITALIAN)
                .orElseThrow();
        assertThat(together.doublesWouldKeep()).as("risposto: non si chiede più").isZero();
        assertThat(together.week().changes()).filteredOn(c -> c.from() == 4 && c.op() == AdaptedWeek.Op.MOVE).singleElement()
                .satisfies(move -> assertThat(move.why()).contains("Venerdì hai solo 30′, me l'hai detto."));
    }

    @Test
    @DisplayName("una seduta scritta a mano su un riposo degli orari lascia il suo giorno, anche se la richiesta non lo nomina")
    void theHandWrittenFollowsTheHours() {
        // Fino al 02/11 restava, se la richiesta non nominava il suo giorno. Luca: «Ora sembra che le disponibilità in stile di
        // vita e orari non vengano considerate»: con una richiesta - anche senza parole - gli orari valgono per tutte.
        assertThat(adapted.ofRequest(ATHLETE, MON, cannot(MON.plusDays(2)), Locale.ITALIAN).orElseThrow().week().changes())
                .as("giovedì è un riposo degli orari: la camminata lo lascia").anyMatch(c -> c.from() == 3);
        assertThat(adapted.ofRequest(ATHLETE, MON, cannot(MON.plusDays(3)), Locale.ITALIAN).orElseThrow().week().changes())
                .as("«giovedì non posso»: la camminata lascia giovedì - salta, la prima cosa che cede")
                .anyMatch(c -> c.from() == 3 && c.op() == AdaptedWeek.Op.DROP);
    }

    @Test
    @DisplayName("«Applica»: i passi dell'anteprima, solo con la sua impronta, e gli orari non si confermano")
    void applyWhatWasPreviewed() {
        PlannedSession gym = rows.get(1);
        app.hybrx.dto.WeekRequest request = cannot(MON.plusDays(2));
        String seen = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week().fingerprint();

        assertThat(adapted.applyRequest(ATHLETE, MON, request, "un'altra", null, Locale.ITALIAN))
                .isEqualTo("replan.error.changed");
        assertThat(gym.getPlannedOn()).isEqualTo(MON.plusDays(2));

        assertThat(adapted.applyRequest(ATHLETE, MON, request, seen, null, Locale.ITALIAN)).isNull();
        assertThat(gym.getPlannedOn()).isNotEqualTo(MON.plusDays(2));
        verify(hours, never()).save(any(), any(), any(), anyBoolean());
    }

    /**
     * «Applica» su una settimana che va già bene (04/11, Luca: <i>«Dice solo mostra anteprima e non permette di salvarla»</i>):
     * dopo «Riorganizza» il bottone è sempre «Applica», e su una settimana che non cambia rispondeva «la settimana è cambiata
     * intanto». Ora è fatto, senza scrivere niente; un'impronta diversa resta un rifiuto.
     */
    @Test
    @DisplayName("«Applica» su una settimana che non cambia: fatto, niente scritto; con un'altra impronta resta il rifiuto")
    void aWeekThatFitsIsApplied() {
        app.hybrx.dto.WeekRequest nothing = new app.hybrx.dto.WeekRequest(java.util.Set.of(), java.util.Map.of(),
                java.util.Map.of());
        // Prima la settimana si sistema sugli orari, come col primo «Applica»; poi «Riorganizza» non ha più niente da fare.
        String first = adapted.ofRequest(ATHLETE, MON, nothing, Locale.ITALIAN).orElseThrow().week().fingerprint();
        assertThat(adapted.applyRequest(ATHLETE, MON, nothing, first, null, Locale.ITALIAN)).isNull();
        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, nothing, Locale.ITALIAN).orElseThrow().week();
        assertThat(week.changesNothing()).as("sistemata, la settimana va già bene").isTrue();
        List<LocalDate> before = rows.stream().map(PlannedSession::getPlannedOn).toList();

        assertThat(adapted.applyRequest(ATHLETE, MON, nothing, "un'altra", null, Locale.ITALIAN))
                .isEqualTo("replan.error.changed");
        assertThat(adapted.applyRequest(ATHLETE, MON, nothing, week.fingerprint(), null, Locale.ITALIAN)).isNull();
        assertThat(rows.stream().map(PlannedSession::getPlannedOn).toList()).isEqualTo(before);
    }

    @Test
    @DisplayName("una seduta spostata a mano: «Applica» prima chiede; «Spostale» applica, «Lasciale così» la tiene ferma")
    void theHandMovedAreAskedFirst() {
        // Luca, 30/10: «Applica deve avvisare "hai spostato manualmente delle sedute, vuoi spostarle o preferisci lasciarle
        // così?"».
        PlannedSession gym = rows.get(1);
        gym.moveTo(MON.plusDays(3));
        gym.moveByHand(MON.plusDays(2));
        app.hybrx.dto.WeekRequest request = cannot(MON.plusDays(2));
        String seen = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week().fingerprint();

        assertThat(adapted.applyRequest(ATHLETE, MON, request, seen, null, Locale.ITALIAN))
                .isEqualTo(AdaptedWeekService.HAND_MOVED);
        assertThat(gym.getPlannedOn()).as("chiedere non scrive niente").isEqualTo(MON.plusDays(2));

        AdaptedWeek kept = adapted.ofRequest(ATHLETE, MON, request.answering(false), Locale.ITALIAN).orElseThrow().week();
        assertThat(kept.changes()).as("«Lasciale così»: resta dove l'ha messa").noneMatch(c -> c.from() == 2);

        assertThat(adapted.applyRequest(ATHLETE, MON, request.answering(true), seen, null, Locale.ITALIAN)).isNull();
        assertThat(gym.getPlannedOn()).as("«Spostale»: quello che si è visto").isNotEqualTo(MON.plusDays(2));
        assertThat(gym.isMovedByHand()).as("il giorno nuovo non è delle sue mani").isFalse();
    }

    @Test
    @DisplayName("il lungo chiesto domenica, giorno di riposo degli orari: ci va, perché l'ha chiesto lui")
    void aSessionOnTheDayAsked() {
        PlannedSession longRun = rows.get(3);
        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(Set.of(),
                java.util.Map.of(longRun.getId(), MON.plusDays(6)), java.util.Map.of());

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week();

        AdaptedWeek.Change move = week.moves().stream().filter(m -> m.from() == 5).findFirst().orElseThrow();
        assertThat(move.to()).isEqualTo(6);
        assertThat(move.why()).contains("L'hai chiesto tu.");
    }

    @Test
    @DisplayName("due sedute chieste in due giorni: la palestra a venerdì e le ripetute a lunedì, tutte e due «L'hai chiesto tu»")
    void twoSessionsAsked() {
        // Luca, 30/10: «Ripianifica deve spostare anche più sedute alla volta».
        PlannedSession gym = rows.get(1);
        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(Set.of(),
                java.util.Map.of(gym.getId(), MON.plusDays(4), quality.getId(), MON), java.util.Map.of());

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, request, Locale.ITALIAN).orElseThrow().week();

        assertThat(week.moves()).extracting(AdaptedWeek.Change::from, AdaptedWeek.Change::to)
                .contains(org.assertj.core.groups.Tuple.tuple(2, 4), org.assertj.core.groups.Tuple.tuple(1, 0));
        assertThat(week.moves()).filteredOn(m -> m.from() == 2 || m.from() == 1)
                .allSatisfy(m -> assertThat(m.why()).contains("L'hai chiesto tu."));
    }

    @Test
    @DisplayName("domenica c'è una gara segnata: «sabato non posso» non porta la seduta di sabato sulla gara")
    void notOnTheRaceDay() {
        // Luca, 30/10, con l'anteprima che portava la palestra di sabato sulla domenica della 10k di Chiavari: «Domenica ho
        // una gara fissata non deve propormi di spostare altri allenamenti in quel giorno». La gara è una data segnata, non
        // una seduta: il riorganizzatore non la vedeva.
        app.hybrx.model.AthleteEvent race = mock(app.hybrx.model.AthleteEvent.class);
        when(race.getKind()).thenReturn(app.hybrx.model.EventKind.RACE);
        when(race.getEventOn()).thenReturn(MON.plusDays(6));
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(eq(ATHLETE), any(), any())).thenReturn(List.of(race));
        // Domenica ha due ore negli orari, come nella settimana di Luca: senza la gara il lungo di sabato ci andrebbe.
        List<DayAvailability> withSunday = theHours().stream().map(day -> day.day() == DayOfWeek.SUNDAY
                ? new DayAvailability(DayOfWeek.SUNDAY, 120, null) : day).toList();
        when(hours.inForce(eq(ATHLETE), any()))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(MON.minusWeeks(1), true, withSunday)));

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, cannot(MON.plusDays(5)), Locale.ITALIAN).orElseThrow().week();

        assertThat(week.changes()).as("niente va sulla domenica della gara").noneMatch(c -> c.op() == AdaptedWeek.Op.MOVE && c.to() == 6);
        assertThat(week.adapted().get(6).items()).isEmpty();
        assertThat(week.changes()).as("la seduta di sabato lascia comunque sabato").anyMatch(c -> c.from() == 5);
        assertThat(week.plan().get(6).race()).as("la gara si vede nella fila del piano («Gara mostrare nel piano»)").isTrue();
        assertThat(week.adapted().get(6).race()).as("e in quella adattata").isTrue();
        assertThat(week.adapted().get(6).rest()).as("una gara non è un riposo").isFalse();
        assertThat(week.adapted().get(5).race()).isFalse();
    }

    @Test
    @DisplayName("la settimana di Luca: dopo la gara di corsa della domenica niente corsa il lunedì, e con «mai» niente uguali di fila")
    void afterTheRaceAndNeverTwoInARow() {
        // Luca, 30/10, con l'anteprima di «Non mettere mai due attività uguali consecutive, martedì mercoledì giovedì non posso
        // allenarmi, la domenica prima ho una gara di corsa!»: la palestra sabato e domenica, e la corsa il lunedì dopo la gara.
        // «Faccio una gara di corsa, avrò già le gambe rotte. Mai mettere due attività consecutive se non lo specifico io.»
        // Dal 30/10 «mai» è una scelta in «Organizza» (Davide: senza, una settimana ne regge sette), e Luca l'ha fatta.
        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(false, true));
        rows.clear();
        rows.addAll(List.of(row(SportType.RUNNING, SessionKind.EASY_RUN, MON, "8", 50, true),
                row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(1), null, 60, true),
                row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(3), null, 60, true),
                row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(3), "16", 95, true),
                row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(5), "10", 60, true),
                row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(5), null, 60, true)));
        app.hybrx.model.AthleteEvent race = mock(app.hybrx.model.AthleteEvent.class);
        when(race.getKind()).thenReturn(app.hybrx.model.EventKind.RACE);
        when(race.getEventOn()).thenReturn(MON.minusDays(1));
        when(race.getSport()).thenReturn(SportType.RUNNING);
        // Solo se la lettura arriva alla domenica prima del lunedì: la gara è fuori dalla settimana.
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(eq(ATHLETE), any(), any())).thenAnswer(read -> {
            LocalDate from = read.getArgument(1);
            return from.isAfter(MON.minusDays(1)) ? List.of() : List.of(race);
        });
        List<DayAvailability> everyDay = Arrays.stream(DayOfWeek.values())
                .map(day -> new DayAvailability(day, 180, null)).toList();
        when(hours.inForce(eq(ATHLETE), any()))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(MON.minusWeeks(1), true, everyDay)));

        AdaptedWeek week = adapted.ofRequest(ATHLETE, MON, cannot(MON.plusDays(1), MON.plusDays(2), MON.plusDays(3)),
                Locale.ITALIAN).orElseThrow().week();

        java.util.function.BiPredicate<Integer, SportType> has = (col, sport) -> week.adapted().get(col).items().stream()
                .anyMatch(item -> !item.dropped() && item.sport() == sport);
        assertThat(has.test(0, SportType.RUNNING)).as("il lunedì dopo la gara di corsa: niente corsa").isFalse();
        for (int col = 0; col < 6; col++) {
            assertThat(has.test(col, SportType.RUNNING) && has.test(col + 1, SportType.RUNNING))
                    .as("due corse di fila, colonne %d e %d", col, col + 1).isFalse();
            assertThat(has.test(col, SportType.STRENGTH) && has.test(col + 1, SportType.STRENGTH))
                    .as("due palestre di fila, colonne %d e %d", col, col + 1).isFalse();
        }
        assertThat(week.adapted().stream().flatMap(day -> day.items().stream())
                .anyMatch(item -> !item.dropped() && item.km() != null && item.km().compareTo(new BigDecimal("16")) == 0))
                .as("il lungo resta: salta prima un lento").isTrue();
    }

    @Test
    @DisplayName("«Quando approvo io»: separate come con «mai», e se così una seduta salta si chiede; con il sì stanno di fila")
    void theAthleteApprovesTwoInARow() {
        // Luca, 05/11, sul modulo «Nuovo piano»: «Aggiungi qua un bottone "quando approvo io"».
        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(false, true, true));
        rows.clear();
        rows.addAll(List.of(row(SportType.STRENGTH, SessionKind.STRENGTH, MON, null, 60, true),
                row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(3), null, 60, true)));
        List<DayAvailability> everyDay = Arrays.stream(DayOfWeek.values())
                .map(day -> new DayAvailability(day, 180, null)).toList();
        when(hours.inForce(eq(ATHLETE), any()))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(MON.minusWeeks(1), true, everyDay)));
        // Liberi solo lunedì e martedì: la palestra di giovedì ha soltanto martedì, il giorno dopo l'altra.
        app.hybrx.dto.WeekRequest onlyMondayAndTuesday = cannot(MON.plusDays(2), MON.plusDays(3), MON.plusDays(4),
                MON.plusDays(5), MON.plusDays(6));

        AdaptedWeekService.Preview apart = adapted.ofRequest(ATHLETE, MON, onlyMondayAndTuesday, Locale.ITALIAN).orElseThrow();
        assertThat(apart.week().changes()).as("separate, come con «mai»: una salta")
                .anyMatch(c -> c.op() == AdaptedWeek.Op.DROP);
        assertThat(apart.alikeWouldKeep()).as("e di fila resterebbe: si chiede").isEqualTo(1);

        AdaptedWeekService.Preview inARow = adapted.ofRequest(ATHLETE, MON, onlyMondayAndTuesday.allowingAlike(true),
                Locale.ITALIAN).orElseThrow();
        assertThat(inARow.alikeWouldKeep()).as("risposto: non si chiede più").isZero();
        assertThat(inARow.week().changes()).as("con il sì non salta niente").noneMatch(c -> c.op() == AdaptedWeek.Op.DROP);
        assertThat(inARow.week().adapted().get(1).items()).as("la palestra va martedì, il giorno dopo l'altra")
                .anyMatch(item -> item.sport() == SportType.STRENGTH);

        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(false, true));
        assertThat(adapted.ofRequest(ATHLETE, MON, onlyMondayAndTuesday, Locale.ITALIAN).orElseThrow().alikeWouldKeep())
                .as("con «Mai» non si chiede: salta e basta").isZero();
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
        assertThat(adapted.confirm(ATHLETE, TODAY, MON.plusWeeks(8), true, "", null, Locale.ITALIAN)).isEqualTo("availability.error.confirm");
        verify(hours, never()).save(any(), any(), any(), anyBoolean());
    }
}
