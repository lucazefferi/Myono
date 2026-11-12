package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.WeekAtAGlance;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.PlannedSessionService.AgendaDay;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La settimana dell'agenda è intera, e i giorni passati dicono cosa è successo.
 *
 * <p><b>Chiesto così:</b> <i>"mostra sempre settimana intera con attività completate come in
 * homepage"</i>, con la schermata di un sabato: due colonne sole, sabato e domenica, e nient'altro.
 *
 * <p><b>È la terza volta che questa riga si muove</b>, quindi vale la pena fissare cosa la tiene
 * ferma stavolta. È partita dal lunedì, poi da oggi — <i>"i giorni passati eliminali da questa
 * vista, non ha senso vedere cose scadute"</i> — e adesso di nuovo dal lunedì. Non è
 * un'oscillazione: quello che è cambiato è <b>cosa c'è dentro un giorno passato</b>. Allora mostrava
 * il programma, cioè un cerchio che si poteva toccare, trascinare e saltare e che non serviva più a
 * niente; adesso mostra il consuntivo, che è una cosa che si viene qui a guardare.
 *
 * <p>Le due proprietà che si possono perdere in silenzio sono quelle che questa classe tiene: che le
 * colonne siano <b>sette</b>, e che l'esito di un giorno passato sia <b>lo stesso che dice la
 * home</b> — comprese le attività che nessuno aveva programmato.
 */
class TheWholeWeekIsOnTheAgendaTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Un sabato, cioè il giorno in cui il difetto si vedeva peggio: due colonne su sette. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 19);
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    private PlannedSessionRepository sessions;
    private ActivityRepository activities;
    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        service = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class));
    }

    private static PlannedSession planned(LocalDate day, SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, null, null, null, null);
        return session;
    }

    private static Activity recorded(LocalDate day, SportType sport) {
        return new Activity(UUID.randomUUID(), ATHLETE,
                day.atTime(18, 0).atZone(ROME).toInstant(), sport.name());
    }

    private void thereIs(List<PlannedSession> booked, List<Activity> done) {
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(booked);
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class))).thenReturn(done);
    }

    private AgendaDay dayOf(LocalDate day) {
        return service.week(ATHLETE, 0).stream()
                .filter(column -> column.day().equals(day))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("sette colonne, dal lunedì alla domenica, anche di sabato")
    void theWeekIsWhole() {
        thereIs(List.of(), List.of());

        List<AgendaDay> week = service.week(ATHLETE, 0);

        assertThat(week).hasSize(7);
        assertThat(week.get(0).day()).isEqualTo(MONDAY);
        assertThat(week.get(6).day()).isEqualTo(MONDAY.plusDays(6));
    }

    @Test
    @DisplayName("un giorno passato porta cosa è stato fatto, con la spunta")
    void aPastDayCarriesWhatHappened() {
        LocalDate tuesday = MONDAY.plusDays(1);
        thereIs(List.of(planned(tuesday, SportType.STRENGTH)),
                List.of(recorded(tuesday, SportType.STRENGTH)));

        assertThat(dayOf(tuesday).recorded())
                .extracting(WeekAtAGlance.Sport::name, WeekAtAGlance.Sport::done)
                .containsExactly(org.assertj.core.api.Assertions.tuple("strength", true));
    }

    /**
     * <i>"Come in homepage"</i> vuol dire anche questo: un allenamento che nessuno aveva programmato
     * è successo lo stesso. Era già stato riportato per il calendario del mese, con le stesse parole
     * — <i>"a calendario non risulta l'allenamento non programmato che ho fatto ieri"</i>.
     */
    @Test
    @DisplayName("e anche quello che nessuno aveva programmato")
    void aWorkoutNobodyPlannedIsThereToo() {
        LocalDate wednesday = MONDAY.plusDays(2);
        thereIs(List.of(), List.of(recorded(wednesday, SportType.WALKING)));

        assertThat(dayOf(wednesday).recorded())
                .extracting(WeekAtAGlance.Sport::name, WeekAtAGlance.Sport::done)
                .containsExactly(org.assertj.core.api.Assertions.tuple("walking", true));
    }

    /**
     * Una seduta passata senza niente di registrato è una seduta non fatta, e si legge come tale — lo
     * stesso segno della striscia della home, perché è la stessa lettura: la calcola la funzione che
     * disegna la home, non una seconda scritta qui.
     */
    @Test
    @DisplayName("una seduta passata e mai fatta resta, segnata come saltata")
    void aMissedSessionIsMarkedAsSuch() {
        LocalDate wednesday = MONDAY.plusDays(2);
        thereIs(List.of(planned(wednesday, SportType.RUNNING)), List.of());

        assertThat(dayOf(wednesday).recorded())
                .extracting(WeekAtAGlance.Sport::name, WeekAtAGlance.Sport::missed,
                        WeekAtAGlance.Sport::done)
                .containsExactly(org.assertj.core.api.Assertions.tuple("running", true, false));
    }

    /**
     * <b>Un giorno in cui ci si è allenati non è riposo.</b> La colonna scrive RIPOSO quando è
     * libera, e finché "libera" guardava solo il programma, un lunedì di palestra non programmata
     * aveva la sua sagoma sotto la parola RIPOSO. È la stessa bugia che la domenica della gara diceva
     * prima che le date segnate entrassero in questo conto.
     */
    @Test
    @DisplayName("un giorno con qualcosa di fatto non è libero")
    void aDayWithAWorkoutIsNotFree() {
        LocalDate monday = MONDAY;
        thereIs(List.of(), List.of(recorded(monday, SportType.STRENGTH)));

        assertThat(dayOf(monday).isFree()).isFalse();
        assertThat(dayOf(MONDAY.plusDays(4)).isFree())
                .as("e un giorno in cui non c'e' stato niente lo resta")
                .isTrue();
    }

    /** Davanti non c'è niente da raccontare: il consuntivo riguarda i giorni andati. */
    @Test
    @DisplayName("i giorni davanti restano il programma, non un consuntivo")
    void theDaysAheadAreStillThePlan() {
        LocalDate sunday = MONDAY.plusDays(6);
        thereIs(List.of(planned(sunday, SportType.RUNNING)), List.of());

        assertThat(dayOf(sunday).sessions()).hasSize(1);
        assertThat(dayOf(sunday).recorded())
                .extracting(WeekAtAGlance.Sport::missed, WeekAtAGlance.Sport::done)
                .as("in programma e ancora da fare: ne' saltata ne' fatta")
                .containsExactly(org.assertj.core.api.Assertions.tuple(false, false));
    }
}
