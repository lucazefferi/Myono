package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.PlannedWeekCount;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * La casella «Questa settimana» conta il calendario, da qualunque sezione arrivi.
 *
 * <p><b>Il difetto</b> (Luca, 01/10, con la home di Davide): 17% e «0 / 3 Camminata, e altre 1» in una
 * settimana con lunedi' palestra, martedi' e giovedi' le corse del piano per la 10k, tutte fatte. La
 * casella misurava solo gli obiettivi della pagina Discipline - tre camminate, tre palestre - e le corse
 * del piano non erano fra quelli: <i>«qualsiasi allenamento programmato da qualsiasi sezione deve venire
 * conteggiato»</i>. Le risposte alle due domande: il calendario sempre, gli obiettivi solo a calendario
 * vuoto; e una seduta saltata conta come non fatta.
 */
class TheWeekCountsTheCalendarTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private UserDisciplineRepository disciplines;
    private PlannedSessionRepository calendar;
    private ActivityQueryRepository activities;
    private app.hybrx.repository.WeekProgressRepository weekProgress;
    private DashboardService dashboard;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityQueryRepository.class);
        weekProgress = mock(app.hybrx.repository.WeekProgressRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        calendar = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.now(ROME));
        when(activities.weeklyVolumes(any(), anyInt(), any(), any())).thenReturn(List.of());
        when(activities.trainingLoadOverLastDays(any(), anyInt())).thenReturn(0.0);
        // Gli obiettivi di Davide: tre camminate e tre palestre a settimana.
        List<AthleteDiscipline> obiettivi = List.of(
                new AthleteDiscipline(SportType.WALKING, null, 3),
                new AthleteDiscipline(SportType.STRENGTH, null, 3));
        when(disciplines.findFor(ATHLETE)).thenReturn(obiettivi);
        when(disciplines.findForWeek(eq(ATHLETE), any())).thenReturn(obiettivi);
        dashboard = new DashboardService(activities, disciplines, calendar, clock, weekProgress, NoCondition.provider());
    }

    private DashboardSummary.PlannedWeek settimana() {
        return dashboard.summaryFor(ATHLETE).plannedWeek();
    }

    @Test
    @DisplayName("le corse del piano per la gara contano, anche se non sono fra gli obiettivi")
    void theRacePlansRunsCount() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        // Il calendario della settimana dello screenshot: tre corse (due fatte, la gara domenica), due
        // palestre (una fatta), una camminata da fare.
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 3, 2),
                new PlannedWeekCount(SportType.STRENGTH, 2, 1),
                new PlannedWeekCount(SportType.WALKING, 1, 0)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters())
                .as("una riga per sport del calendario, fatte su programmate")
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("WALKING 0/1", "STRENGTH 1/2", "RUNNING 2/3");
        assertThat(week.counters())
                .as("in sedute: il calendario conta sedute")
                .allMatch(row -> row.unit() == DashboardSummary.DisciplineProgress.Unit.SESSIONS);
        assertThat(Math.round(week.ratio() * 100))
                .as("sedute fatte su programmate (07/11; era la media fra gli sport, il 39%): 3 su 6")
                .isEqualTo(50);
        assertThat(week.counters())
                .as("l'obiettivo delle tre camminate non vale piu' quando il calendario c'e'")
                .noneMatch(row -> row.sport() == SportType.WALKING && row.planned() == 3);
    }

    @Test
    @DisplayName("a calendario vuoto restano gli obiettivi della pagina Discipline")
    void anEmptyCalendarFallsBackToTheTargets() {
        when(calendar.countBySportBetween(eq(ATHLETE), any(), any())).thenReturn(List.of());

        assertThat(settimana().counters())
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("WALKING 0/3", "STRENGTH 0/3");
    }

    /**
     * Gli obiettivi dichiarati come il calendario (16/10). Luca, con la corsa data per saltata il giorno del trail e la
     * settimana che invece lo contava: <i>«trail running deve valere come una corsa [...] allinea tutto»</i>. «3 corse e
     * 15 km» con un trail martedì e una corsa giovedì sono due corse e la somma dei km; un trail con un obiettivo suo
     * resta suo.
     */
    @Test
    @DisplayName("a calendario vuoto, il trail conta per l'obiettivo della corsa, giorni e km")
    void aTrailCountsForTheRunningTarget() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(eq(ATHLETE), any(), any())).thenReturn(List.of());
        List<AthleteDiscipline> corsa = List.of(new AthleteDiscipline(SportType.RUNNING,
                new java.math.BigDecimal("15"), 3));
        when(disciplines.findForWeek(eq(ATHLETE), any())).thenReturn(corsa);
        when(weekProgress.since(eq(ATHLETE), any(), eq(ROME))).thenReturn(java.util.Map.of(
                SportType.TRAIL, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 4020,
                        java.util.Set.of(lunedi.plusDays(1))),
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 6000,
                        java.util.Set.of(lunedi.plusDays(3)))));

        assertThat(settimana().counters())
                .extracting(row -> row.sport() + " " + row.unit() + " " + Math.round(row.done() * 100) / 100.0)
                .containsExactly("RUNNING SESSIONS 2.0", "RUNNING KILOMETRES 10.02");

        when(disciplines.findForWeek(eq(ATHLETE), any())).thenReturn(List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3), new AthleteDiscipline(SportType.TRAIL, null, 1)));
        assertThat(settimana().counters())
                .as("con un obiettivo suo, il trail conta per sé")
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("RUNNING 1/3", "TRAIL 1/1");
    }

    /**
     * Quello fatto fuori calendario conta come in piu' (Luca, 02/10). Due corse in calendario, fatte tutte e
     * due, e una terza il sabato che nessuno aveva programmato: 3 su 2, la settimana oltre il 100%. Prima
     * restava 2 su 2, e l'avviso «piu' del previsto» non poteva piu' scattare.
     */
    @Test
    @DisplayName("una corsa fuori calendario conta come in piu', e la settimana passa il 100%")
    void anUnplannedRunCountsAsExtra() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 21000)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("RUNNING 3/2");
        assertThat(week.ratio()).isGreaterThan(1.0);
    }

    /**
     * Luca, 13/10, con «0 / 3 Corsa» e sotto «1 Trail running in più»: «Non considera il trail running come corsa». Con la
     * corsa in calendario e il trail no, i giorni di trail sono giorni di corsa, e un giorno con tutte e due ne fa uno.
     */
    @Test
    @DisplayName("con la corsa in calendario, un trail è una corsa fatta, non «1 Trail running in più»")
    void aTrailCountsAsARunWhenTheRunIsPlanned() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 3, 0)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 5000,
                        java.util.Set.of(lunedi)),
                SportType.TRAIL, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 12000,
                        java.util.Set.of(lunedi, lunedi.plusDays(1)))));

        assertThat(settimana().counters())
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .as("lunedì una corsa e un trail, martedì un trail: due giorni di corsa, e il trail non è «in più»")
                .containsExactly("RUNNING 2/3");
    }

    /**
     * Uno sport fatto che il calendario non ha entra lo stesso, e si aggiunge alle fatte (Luca, 08/10: «Il fatto
     * conta sempre e alza la media, se faccio più del previsto supero il 100%»). Due corse in calendario, fatte,
     * e una nuotata che nessuno aveva programmato: «Nuoto 1 in più» accanto a «Corsa 2/2», e il 150%. Dal 05/10
     * all'08/10 la nuotata era una riga 1/1 e la settimana restava al 100%.
     */
    @Test
    @DisplayName("uno sport fatto e mai in calendario si aggiunge alle fatte, e la settimana passa il 100%")
    void aSportNeverPlannedCountsAsDone() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 14000),
                SportType.SWIMMING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 1500)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("RUNNING 2/2", "SWIMMING 1/0");
        assertThat(week.counters().get(1).isExtra()).isTrue();
        assertThat(week.counters().get(1).unitSuffix()).isEqualTo("extra");
        assertThat(week.ratio()).isEqualTo(1.5);
    }

    /**
     * Il caso segnalato il 05/10: corsa 0/2, palestra 0/1 e una camminata da 2 km programmata e fatta (16 km)
     * davano 33%. Cancellata la seduta di camminata, la casella diceva 0%: *«Cancellare un'attivita'
     * programmata non deve rendere invisibili le altre»*. La camminata fatta resta, 1 su 1.
     */
    @Test
    @DisplayName("cancellare la seduta di una camminata fatta non toglie la camminata dalla settimana, ma non copre quello che manca")
    void deletingThePlannedWalkKeepsTheWalk() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 0),
                new PlannedWeekCount(SportType.STRENGTH, 1, 0)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.WALKING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 16000)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .contains("WALKING 1/0");
        assertThat(Math.round(week.ratio() * 100))
                .as("0 programmate su 3: la camminata fuori calendario non copre le corse e la palestra che mancano (08/10)")
                .isEqualTo(0);
    }

    /**
     * La frase dell'08/10, per intero: tutto il programma fatto, e in piu' una palestra non programmata. La
     * settimana e' oltre il 100%: 3 corse su 3 e una palestra fanno 4 su 3, il 133%.
     */
    @Test
    @DisplayName("fatto tutto il previsto e qualcosa in piu', la settimana supera il 100%")
    void moreThanPlannedPassesTheHundred() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 3, 3)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 21000),
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 0)));

        assertThat(Math.round(settimana().ratio() * 100)).isEqualTo(133);
    }

    /**
     * <b>Un test è una seduta del programma</b> (07/11, Luca, sulla Home di Davide con «100% programma» e il test dei 5 km di
     * oggi ancora da correre: <i>«il test di corsa non viene conteggiato nel programma, un test va considerato come un
     * allenamento qualsiasi solo con inserimento dei risultati»</i>). Una palestra in calendario, il test di forza di venerdì
     * fatto e il test dei 5 km di sabato, senza sedute loro: palestra 2/2 e corsa 0/1, due sedute su tre, il 67%. Era «2 / 1
     * Palestra», il 100% del programma con la corsa del test fuori.
     */
    @Test
    @DisplayName("i test senza una seduta loro contano fra le programmate: 2/2 palestra e 0/1 corsa, non 2/1 palestra")
    void aTestIsASessionOfTheWeek() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.STRENGTH, 1, 1)));
        when(calendar.testsWithoutTheirSessionBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.STRENGTH, 1, 0), new PlannedWeekCount(SportType.RUNNING, 1, 0)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 0)));

        var week = settimana();
        assertThat(week.disciplines()).extracting(row -> row.sport() + " " + Math.round(row.done()) + "/" + Math.round(row.planned()))
                .containsExactlyInAnyOrder("STRENGTH 2/2", "RUNNING 0/1");
        // Sedute fatte su programmate (07/11, Luca: «(100/n sedute programmate)*n sedute effettuate»): due su tre.
        assertThat(Math.round(week.ratio() * 100)).isEqualTo(67);
    }

    /**
     * <b>Il programma ha la precedenza su tutto</b> (Luca, 08/10, con la cattura: «1 / 2 Corsa», «2 Camminata in più», «2 / 2
     * Palestra» e 125%): <i>«mi segnava già 100% con una corsa su due, no! Solo le attività programmate rientrano nella percentuale,
     * se faccio otto camminate comunque non posso essere al 125% se manca una corsa»</i>. La media delle programmate è 75%, e le
     * camminate in più non la alzano finché una corsa manca.
     */
    @Test
    @DisplayName("quello che si fa in più non copre una seduta che manca: 1/2 corsa, 2/2 palestra e due camminate fanno 75%, non 125%")
    void theExtrasDoNotCoverAMissingSession() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 1),
                new PlannedWeekCount(SportType.STRENGTH, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 7000),
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 0),
                SportType.WALKING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(8, 40000)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(Math.round(week.ratio() * 100)).as("otto camminate non valgono una corsa").isEqualTo(75);
        // La tessera sdoppiata (Luca, 08/10): il programma al 75%, il carico totale con tutto quello che si è fatto in più.
        assertThat(Math.round(week.programmeRatio() * 100)).as("il programma").isEqualTo(75);
        assertThat(Math.round(week.totalRatio() * 100)).as("il carico totale: 75% + 8 camminate su 4 sedute").isEqualTo(275);
        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .as("e si vedono lo stesso, sotto").contains("WALKING 8/0");
    }

    @Test
    @DisplayName("nemmeno più sedute del previsto in uno sport coprono un altro sport che manca; a programma fatto sì")
    void moreOfOneSportDoesNotCoverAnotherOne() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 1),
                new PlannedWeekCount(SportType.STRENGTH, 2, 3)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 7000),
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 0)));

        assertThat(Math.round(settimana().ratio() * 100)).as("la terza palestra non vale la seconda corsa").isEqualTo(75);

        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 14000),
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 0)));

        assertThat(Math.round(settimana().ratio() * 100)).as("fatte tutte e quattro, la quinta è in più: 1 + 1/4").isEqualTo(125);
        assertThat(Math.round(settimana().programmeRatio() * 100)).as("il programma si ferma al 100").isEqualTo(100);
        assertThat(Math.round(settimana().totalRatio() * 100)).as("il carico totale no").isEqualTo(125);
    }

    @Test
    @DisplayName("due sedute chiuse nello stesso giorno restano due, anche se il giorno e' uno")
    void twoSessionsOnOneDayStayTwo() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.STRENGTH, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 0)));

        assertThat(settimana().counters()).extracting(row -> (int) row.done()).containsExactly(2);
    }
}
