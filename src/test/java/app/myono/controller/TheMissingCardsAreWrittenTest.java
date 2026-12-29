package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import app.myono.model.GymFocus;
import app.myono.model.SportType;

/**
 * Le schede di palestra che mancano a un piano le scrive Myono come schede vere (02/11, Luca: *«Le schede "Nuove", o quelle
 * che mancano, le scrive Myono come schede vere»*): tutte, o quelle che mancano accanto alle schede dell'atleta. Senza palestra,
 * niente; e se durante l'attesa il coach non ha risposto, si scrivono al sì.
 */
class TheMissingCardsAreWrittenTest {

    private final NewPlanForTests plan = new NewPlanForTests();

    /** Four days with these cards of the athlete's: two gyms and two runs to stay in shape, three and one to get stronger. */
    private void with(String why, List<UUID> mine) {
        plan.because(why);
        plan.on(List.of("MONDAY", "TUESDAY", "THURSDAY", "SATURDAY"), null, null, mine.stream().map(UUID::toString).toList(),
                new RedirectAttributesModelMap());
    }

    private GymBrief asked(int count, List<UUID> beside) {
        ArgumentCaptor<GymBrief> brief = ArgumentCaptor.forClass(GymBrief.class);
        verify(plan.gymBuilder).draftForAPlan(eq(NewPlanForTests.ATHLETE), eq(count), eq(beside), brief.capture());
        return brief.getValue();
    }

    @Test
    @DisplayName("senza schede dell'atleta le scrive tutte Myono, per il motivo del piano e sapendo delle corse accanto")
    void newOnesAreAllWritten() {
        with("STRONGER", List.of());
        plan.runTheJobs();
        GymBrief brief = asked(3, List.of());
        assertThat(brief.focus()).as("«Diventare più forte»").isEqualTo(GymFocus.STRENGTH);
        assertThat(brief.daysByThePlan()).as("i giorni sono quelli del piano").isTrue();
        assertThat(brief.beside()).as("la corsa accanto: di chi sono le gambe (23/12)")
                .containsExactly(new app.myono.dto.DisciplineMix.Part(SportType.RUNNING, 1));
    }

    @Test
    @DisplayName("con una scheda sua per due palestre, Myono scrive quella che manca, accanto alla sua")
    void theMissingOnesAreWritten() {
        UUID legs = UUID.randomUUID();
        with("FIT", List.of(legs));
        plan.runTheJobs();
        // Accanto alla scheda scelta: quella che manca la completa (03/11, «hai Gambe → scrive una parte alta»).
        asked(1, List.of(legs));
    }

    @Test
    @DisplayName("due schede per due palestre, o un piano senza palestra: Myono non scrive niente, e la proposta si vede subito")
    void nothingIsMissing() {
        with("FIT", List.of(UUID.randomUUID(), UUID.randomUUID()));
        assertThat(plan.queued).isEmpty();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        plan.trains(SportType.RUNNING);
        plan.asked();
        assertThat(plan.queued).isEmpty();
        plan.yes();
        verify(plan.gymBuilder, never()).writeForAPlan(any(), anyInt(), anyList(), any());
        verify(plan.proposals, never()).writeCards(any(), any(), any(), any());
    }

    @Test
    @DisplayName("se il coach non ha risposto durante l'attesa, le schede si scrivono al sì e vanno nel piano")
    void aWaitThatWroteNothingWritesThemAtTheYes() {
        plan.writesCards(GymDraft.problem("coach.down"));
        UUID legs = UUID.randomUUID();
        List<UUID> written = List.of(UUID.randomUUID());
        when(plan.gymBuilder.writeForAPlan(eq(NewPlanForTests.ATHLETE), eq(1), eq(List.of(legs)), any())).thenReturn(written);
        with("FIT", List.of(legs));
        plan.runTheJobs();
        ExtendedModelMap shown = new ExtendedModelMap();
        assertThat(plan.page(shown)).isEqualTo("training/plan-proposal");

        plan.yes();
        verify(plan.book).attachMyonoCards(NewPlanForTests.ATHLETE, NewPlanForTests.PLAN, written, List.of());
        verify(plan.proposals, never()).writeCards(any(), any(), any(), any());
    }
}
