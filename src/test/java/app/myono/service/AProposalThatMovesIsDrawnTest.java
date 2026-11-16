package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AdaptedWeek;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;

/**
 * F6 (DA-FARE §49, 31/10): una proposta della chat che sposta sedute si disegna con le due file e le frecce di «Riorganizza»,
 * dai suoi passi. Prima era una frase e «Sì / No».
 */
class AProposalThatMovesIsDrawnTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AdaptedWeekService service = new AdaptedWeekService(mock(WeekRearrangementService.class),
            mock(PlanCalendar.class), AStaleYesNeverReachesTheModelTest.bundle(),
            sessions);
    private final PlannedSession quality = row(SportType.RUNNING, SessionKind.QUALITY, MONDAY.plusDays(1), "8");
    private final PlannedSession gym = row(SportType.STRENGTH, null, MONDAY.plusDays(2), null);

    private static PlannedSession row(SportType sport, SessionKind kind, LocalDate day, String km) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : new BigDecimal(km), (short) 50, null, null);
        session.classify(kind);
        return session;
    }

    private WeekRearrangementService.Step move(PlannedSession row, LocalDate to) {
        return new WeekRearrangementService.Step("MOVE", row.getId(), row.getPlannedOn().toString(), row.getDistanceKm(),
                to.toString(), row.getDistanceKm());
    }

    @Test
    @DisplayName("le ripetute da martedì a lunedì: la freccia, la tinta sui due giorni, il perché corto")
    void aMoveIsDrawn() {
        when(sessions.between(eq(ATHLETE), eq(MONDAY), eq(MONDAY.plusDays(6)))).thenReturn(List.of(quality, gym));

        AdaptedWeek week = service.ofSteps(ATHLETE, List.of(move(quality, MONDAY)), Locale.ITALIAN).orElseThrow();

        assertThat(week.changes()).singleElement().satisfies(change -> {
            assertThat(change.op()).isEqualTo(AdaptedWeek.Op.MOVE);
            assertThat(change.from()).isEqualTo(1);
            assertThat(change.to()).isZero();
            assertThat(change.title()).startsWith("Le ripetute");
            assertThat(change.why()).isEqualTo("Da martedì a lunedì.");
        });
        assertThat(week.plan().get(1).look()).isEqualTo("c0");
        assertThat(week.adapted().get(0).items()).singleElement()
                .satisfies(item -> assertThat(item.sport()).isEqualTo(SportType.RUNNING));
        assertThat(week.adapted().get(1).items()).isEmpty();
        assertThat(week.adapted().get(2).items()).hasSize(1);
    }

    @Test
    @DisplayName("senza uno spostamento, o con una seduta portata alla settimana dopo, niente disegno: resta la frase")
    void onlyMovesInsideTheWeekAreDrawn() {
        when(sessions.between(any(), any(), any())).thenReturn(List.of(quality, gym));
        var drop = new WeekRearrangementService.Step("DROP", gym.getId(), gym.getPlannedOn().toString(), null, null, null);

        assertThat(service.ofSteps(ATHLETE, List.of(drop), Locale.ITALIAN)).isEmpty();
        assertThat(service.ofSteps(ATHLETE, List.of(move(quality, MONDAY.plusDays(8))), Locale.ITALIAN)).isEmpty();
        assertThat(service.ofSteps(ATHLETE, List.of(move(quality, MONDAY), drop), Locale.ITALIAN)).hasValueSatisfying(
                week -> assertThat(week.changes()).extracting(AdaptedWeek.Change::op)
                        .containsExactly(AdaptedWeek.Op.MOVE, AdaptedWeek.Op.DROP));
    }

    @Test
    @DisplayName("una seduta saltata rifatta in un altro giorno si disegna come uno spostamento, con la sua freccia")
    void aReopenOnAnotherDayIsDrawnAsAMove() {
        when(sessions.between(eq(ATHLETE), eq(MONDAY), eq(MONDAY.plusDays(6)))).thenReturn(List.of(quality, gym));
        var reopen = new WeekRearrangementService.Step("REOPEN", quality.getId(), quality.getPlannedOn().toString(),
                quality.getDistanceKm(), MONDAY.plusDays(3).toString(), null);

        AdaptedWeek week = service.ofSteps(ATHLETE, List.of(reopen), Locale.ITALIAN).orElseThrow();

        assertThat(week.changes()).singleElement().satisfies(change -> {
            assertThat(change.op()).isEqualTo(AdaptedWeek.Op.MOVE);
            assertThat(change.from()).isEqualTo(1);
            assertThat(change.to()).isEqualTo(3);
        });
        assertThat(week.adapted().get(3).items()).singleElement()
                .satisfies(item -> assertThat(item.sport()).isEqualTo(SportType.RUNNING));
    }
}
