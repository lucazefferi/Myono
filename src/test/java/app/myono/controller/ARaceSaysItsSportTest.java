package app.myono.controller;

import app.myono.dto.RaceCourse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.service.DashboardService;
import app.myono.service.RaceRuns;
import app.myono.util.RateLimiter;

/**
 * Una gara dice il suo sport (M6, 01/11). Senza, valeva come una corsa per tutti: la vigilia e il giorno dopo nel
 * riorganizzatore, la corsa all'ora della gara, il controllo del mattino - una gara di nuoto spostava le corse. Il campo
 * lo chiede lo script quando il tipo è «Gara»; il confine è il server, sulle due strade che scrivono una gara a mano.
 */
class ARaceSaysItsSportTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 11, 15);

    private static AthleteEventController controller(AthleteEventService events) {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        return new AthleteEventController(events, mock(AthleteResultService.class), mock(RaceRuns.class), currentUser,
                mock(CurrentAthlete.class), new RateLimiter(), 30);
    }

    @Test
    @DisplayName("segnare una gara senza sport: niente si scrive, e il foglio dice di sceglierlo; un evento senza va bene")
    void aNewRaceWithoutItsSportIsRefused() {
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.add(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(UUID.randomUUID()));
        AthleteEventController controller = controller(events);

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        controller.add(DAY, "RACE", "Gara del parco", null, "", null, null, null, null, null, null, null, refused);
        assertThat(refused.getFlashAttributes().get("eventError")).isEqualTo("event.error.sport");
        verify(events, never()).add(any(), any(), any(), any(), any(), any(), any(), any(), any());

        controller.add(DAY, "OTHER", "Matrimonio", null, "", null, null, null, null, null, null, "piano", new RedirectAttributesModelMap());
        controller.add(DAY, "RACE", "Gara del parco", null, "SWIMMING", null, null, null, null, null, null, "piano",
                new RedirectAttributesModelMap());
        verify(events).add(ATHLETE, DAY, EventKind.OTHER, "Matrimonio", null, null, null, null, RaceCourse.NONE);
        verify(events).add(ATHLETE, DAY, EventKind.RACE, "Gara del parco", null, SportType.SWIMMING, null, null, RaceCourse.NONE);
    }

    @Test
    @DisplayName("correggere una gara: un modulo senza sport tiene quello che aveva, e una gara che resterebbe senza non si salva")
    void anEditKeepsTheSport() {
        AthleteEventRepository rows = mock(AthleteEventRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(DAY.minusDays(10));
        AthleteEventService service = new AthleteEventService(rows, clock,
                mock(DashboardService.class), mock(AthleteResultService.class), mock(RaceRuns.class));
        AthleteEvent swim = new AthleteEvent(ATHLETE, DAY, EventKind.RACE, "Traversata", null, SportType.SWIMMING);
        AthleteEvent old = new AthleteEvent(ATHLETE, DAY, EventKind.RACE, "Gara di prima", null, null);
        when(rows.findByIdAndUserId(swim.getId(), ATHLETE)).thenReturn(Optional.of(swim));
        when(rows.findByIdAndUserId(old.getId(), ATHLETE)).thenReturn(Optional.of(old));

        assertThat(service.change(ATHLETE, swim.getId(), DAY.plusDays(1), EventKind.RACE, "Traversata del lago", null,
                null, null, null)).isEqualTo(AthleteEventService.Change.CHANGED);
        assertThat(swim.getSport()).isEqualTo(SportType.SWIMMING);
        assertThat(swim.getTitle()).isEqualTo("Traversata del lago");

        assertThat(service.change(ATHLETE, old.getId(), DAY, EventKind.RACE, "Gara di prima", null, null, null, null))
                .as("segnata prima del 01/11 senza sport: lo prende alla prima correzione")
                .isEqualTo(AthleteEventService.Change.NO_SPORT);
        assertThat(service.change(ATHLETE, old.getId(), DAY, EventKind.RACE, "Gara di prima", null, SportType.TRAIL,
                null, null)).isEqualTo(AthleteEventService.Change.CHANGED);
        assertThat(old.getSport()).isEqualTo(SportType.TRAIL);
    }

    /** 29/12: where a race is and how long, on its sheet and from a new plan. */
    @Test
    @DisplayName("il luogo, i chilometri e il dislivello: un numero che non si legge si dice, uno vuoto toglie, e chi non ne parla non tocca niente")
    void whereItIsAndHowLong() {
        AthleteEventService events = mock(AthleteEventService.class);
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        controller(events).add(DAY, "RACE", "Trail del Conero", null, "TRAIL", null, null, null, "ventuno", "900", "Sirolo", null, refused);
        assertThat(refused.getFlashAttributes().get("eventError")).isEqualTo("event.error.course");
        verify(events, never()).add(any(), any(), any(), any(), any(), any(), any(), any(), any());
        controller(events).add(DAY, "RACE", "Trail del Conero", null, "TRAIL", null, null, null, "21,5", "900", "Sirolo", null,
                new RedirectAttributesModelMap());
        RaceCourse conero = new RaceCourse(new java.math.BigDecimal("21.5"), 900, "Sirolo");
        verify(events).add(ATHLETE, DAY, EventKind.RACE, "Trail del Conero", null, SportType.TRAIL, null, null, conero);

        AthleteEventRepository rows = mock(AthleteEventRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(DAY.minusDays(10));
        AthleteEventService service = new AthleteEventService(rows, clock, mock(DashboardService.class), mock(AthleteResultService.class),
                mock(RaceRuns.class));
        AthleteEvent race = new AthleteEvent(ATHLETE, DAY, EventKind.RACE, "Trail del Conero", "Discesa ripida", SportType.TRAIL);
        when(rows.findByIdAndUserId(race.getId(), ATHLETE)).thenReturn(Optional.of(race));
        service.tell(ATHLETE, race.getId(), SportType.TRAIL, conero, null);
        assertThat(race.course()).isEqualTo(conero);
        assertThat(race.getNote()).as("senza dettagli la nota di prima resta").isEqualTo("Discesa ripida");
        service.tell(ATHLETE, race.getId(), null, new RaceCourse(null, 1100, null), "Partenza alle 8");
        assertThat(race.course()).isEqualTo(new RaceCourse(new java.math.BigDecimal("21.5"), 1100, "Sirolo"));
        assertThat(race.getNote()).isEqualTo("Partenza alle 8");
        assertThat(race.getSport()).isEqualTo(SportType.TRAIL);

        service.change(ATHLETE, race.getId(), DAY, EventKind.RACE, "Conero", null, null, null, null);
        assertThat(race.course().climb()).as("il coach in chat non parla del percorso").isEqualTo(1100);
        service.change(ATHLETE, race.getId(), DAY, EventKind.RACE, "Conero", null, null, null, null, RaceCourse.NONE);
        assertThat(race.course().isEmpty()).as("svuotato sul foglio").isTrue();
    }
}
