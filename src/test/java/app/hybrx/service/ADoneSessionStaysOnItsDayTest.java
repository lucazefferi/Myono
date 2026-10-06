package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Una seduta fatta resta sul giorno in cui è stata fatta (scan, giro 3, S-168).
 *
 * <p>L'agenda offriva «Sposta» anche su una seduta chiusa da una corsa, e il server la spostava: la
 * corsa di martedì chiudeva la seduta di martedì, la seduta finiva a giovedì, e la carta «prossimo
 * allenamento» contava due giorni di corsa dove la percentuale della settimana ne contava uno.
 */
class ADoneSessionStaysOnItsDayTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 22);

    @Test
    @DisplayName("spostare una seduta fatta è rifiutato, e il giorno non cambia")
    void aDoneSessionDoesNotMove() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, TODAY, null, null, null, null, null);
        run.fulfilledBy(UUID.randomUUID());
        when(sessions.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));

        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(2))).isEqualTo("planned.error.done");
        assertThat(run.getPlannedOn()).isEqualTo(TODAY);
        // Il salvataggio della settimana manda tutte le sedute: una fatta rimasta dov'era non è un errore.
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY)).isNull();
    }

    /**
     * E nemmeno dal riquadro «perché l'hai saltata?»: la risposta «l'ho spostata» spostava la seduta
     * direttamente, senza guardare se era fatta e senza i limiti di data - anche al 2023 (scan, giro
     * 4). Ora passa dalla stessa strada dello «Sposta».
     */
    @Test
    @DisplayName("«l'ho spostata» non sposta una seduta fatta, né su un giorno fuori dall'agenda")
    void theWhyBoxMovesOnlyWhatTheAgendaWould() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));

        PlannedSession done = new PlannedSession(ATHLETE);
        done.describe(SportType.RUNNING, TODAY.minusDays(1), null, null, null, null, null);
        done.fulfilledBy(UUID.randomUUID());
        when(sessions.findByIdAndUserId(done.getId(), ATHLETE)).thenReturn(Optional.of(done));
        planned.explainSkip(ATHLETE, done.getId(), app.hybrx.model.SkipReason.MOVED, null, TODAY.plusDays(2));
        assertThat(done.getPlannedOn()).isEqualTo(TODAY.minusDays(1));

        PlannedSession open = new PlannedSession(ATHLETE);
        open.describe(SportType.RUNNING, TODAY.minusDays(1), null, null, null, null, null);
        when(sessions.findByIdAndUserId(open.getId(), ATHLETE)).thenReturn(Optional.of(open));
        planned.explainSkip(ATHLETE, open.getId(), app.hybrx.model.SkipReason.MOVED, null, LocalDate.of(2023, 1, 1));
        assertThat(open.getPlannedOn()).as("il 2023 non è un giorno dell'agenda").isEqualTo(TODAY.minusDays(1));
        planned.explainSkip(ATHLETE, open.getId(), app.hybrx.model.SkipReason.MOVED, null, TODAY.plusDays(1));
        assertThat(open.getPlannedOn()).isEqualTo(TODAY.plusDays(1));
    }

    /**
     * Resa, dal taglio 3 (26/09): i comandi stanno nel frammento del pannello, e una lettura del
     * sorgente di una pagina che non li contiene piu' restava verde per la ragione sbagliata. Dal 06/10
     * il giorno si cambia dalla casella «Giorno», che apre il foglio «Quando»: una seduta fatta non ha
     * ne' l'uno ne' l'altro.
     */
    @Test
    @DisplayName("e l'agenda non la offre: nessun foglio «Quando», niente «Sposta», niente trascinamento")
    void theAgendaDoesNotOfferIt() throws IOException {
        app.hybrx.dto.PlannedSessionView fatta = new app.hybrx.dto.PlannedSessionView(
                UUID.randomUUID(), SportType.RUNNING, app.hybrx.view.AgendaPages.OGGI, null,
                null, (short) 40, null, null, null, app.hybrx.model.PlannedStatus.DONE, null, 41);
        app.hybrx.dto.PlannedSessionView aperta = app.hybrx.view.AgendaPages.corsa(
                app.hybrx.view.AgendaPages.OGGI.plusDays(1));
        String page = app.hybrx.view.AgendaPages.planned(model -> model.put("agendaWeek",
                app.hybrx.view.AgendaPages.settimana(fatta, aperta)));
        String panel = app.hybrx.view.AgendaPages.element(page, "id=\"seduta-" + fatta.id() + "\"");
        assertThat(panel).isNotEmpty()
                .doesNotContain("data-sheet-open=\"quando-" + fatta.id() + "\"")
                .doesNotContain(">Sposta<");
        assertThat(page).as("e il foglio non c'e'").doesNotContain("id=\"quando-" + fatta.id() + "\"");
        assertThat(page).as("che per una seduta aperta c'e'")
                .contains("data-sheet-open=\"quando-" + aperta.id() + "\"");
        assertThat(page).as("e nessun campo del giorno da riscrivere trascinando")
                .doesNotContain("name=\"day-" + fatta.id() + "\"");
        assertThat(page)
                .as("che per una seduta aperta c'e': rinominato il campo, l'assenza qui sopra restava"
                        + " vera per sempre")
                .contains("name=\"day-" + aperta.id() + "\"");
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script).contains("item.classList.contains('agenda-item-done')");
    }
}
