package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import app.myono.dto.AthleteNow;
import app.myono.model.MacroCycle;
import app.myono.model.PlanPurpose;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * A plan of a written sport (12/12, Luca: «deve capire che disciplina è e smistarla sensatamente nel piano di allenamento e
 * creare anche schede e allenamenti di discipline nostre ma volte al miglioramento e preparazione nella disciplina
 * aggiunta»): the sport's own sessions carry its name, and the gym and the run that prepare it are written beside them.
 */
class AWrittenSportHasItsPlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Monday 2 November. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);

    @Test
    @DisplayName("calcio due volte a settimana: due sedute di calcio con il nome, e in più una palestra e una corsa (12/12)")
    @SuppressWarnings("unchecked")
    void theSportAndWhatPreparesIt() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        PlanCalendar calendar = new PlanCalendar(plans, new MacroCycleService(plans, clock, true),
                sessions, mock(PlannedSessionService.class), mock(UserDisciplineRepository.class),
                mock(app.myono.repository.MacroCycleDayRepository.class), mock(TrainingPlanService.class),
                clock, words,
                mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
                mock(app.myono.repository.MacroCycleCardRepository.class), mock(PlanTests.class));
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        MacroCycle plan = new MacroCycle(ATHLETE, null, MONDAY, MONDAY.plusWeeks(4).minusDays(1));
        plan.startFrom((short) 2, null, new BigDecimal("25"), (short) 300);
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), null, null, "Calcio");
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(saved.capture());
        List<PlannedSession> rows = new ArrayList<>();
        saved.getValue().forEach(rows::add);
        List<PlannedSession> second = rows.stream()
                .filter(row -> !row.getPlannedOn().isBefore(MONDAY.plusWeeks(1))
                        && row.getPlannedOn().isBefore(MONDAY.plusWeeks(2)))
                .toList();
        assertThat(second).extracting(PlannedSession::getSport).containsExactlyInAnyOrder(SportType.OTHER,
                SportType.OTHER, SportType.STRENGTH, SportType.RUNNING);
        assertThat(second).filteredOn(row -> row.getSport() == SportType.OTHER).allSatisfy(row -> {
            assertThat(row.getSportName()).isEqualTo("Calcio");
            assertThat(row.getNote()).startsWith("Calcio · 90′ · Con la squadra");
        });
        assertThat(second).filteredOn(row -> row.getSport() == SportType.RUNNING)
                .as("la seconda settimana ha il secondo giro della corsa: le ripetute brevi (12/12)")
                .allSatisfy(row -> assertThat(row.getNote()).startsWith("Ripetute brevi · "));
        assertThat(rows).filteredOn(row -> row.getSport() != SportType.OTHER)
                .allSatisfy(row -> assertThat(row.getSportName()).isNull());
    }
}
