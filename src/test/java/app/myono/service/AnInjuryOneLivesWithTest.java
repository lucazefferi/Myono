package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Un infortunio con cui l'atleta convive (30/11, DA-FARE §115 F). Roberto, trainer della prova: <i>«con ernia L5 S1 e dolore
 * alle spalle e collo, addio»</i> - si allena così da anni. Detto «ci convivo», l'infortunio non alleggerisce e non porta
 * cautele; resta solo il divieto del lavoro pesante sulla sua zona, e un dolore nuovo lì riapre la regola di sempre.
 */
class AnInjuryOneLivesWithTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private static AthleteInjury hernia() {
        AthleteInjury hernia = new AthleteInjury(UUID.randomUUID(), "Ernia L5 S1, zona lombare", TODAY.minusDays(20), null);
        hernia.locate(BodyArea.LOWER_BACK, BodyArea.Side.NONE);
        hernia.recordedAt(TODAY.minusDays(20).atStartOfDay(InjuryWindow.ROME).toInstant());
        return hernia;
    }

    @Test
    @DisplayName("convive: non limita più, anche nei giorni della sua natura; un dolore nuovo nella zona sì")
    void itNoLongerLimits() {
        AthleteInjury hernia = hernia();
        assertThat(InjuryWindow.stillLimits(hernia, List.of(), TODAY)).as("non letta, la più prudente: 90 giorni").isTrue();

        hernia.liveWith();
        assertThat(InjuryWindow.stillLimits(hernia, List.of(), TODAY)).isFalse();
        PainReport back = new PainReport(BodyArea.LOWER_BACK, BodyArea.Side.NONE, 5, TODAY.minusDays(1),
                TODAY.minusDays(1).atStartOfDay(InjuryWindow.ROME).toInstant());
        assertThat(InjuryWindow.stillLimits(hernia, List.of(back), TODAY)).as("un dolore nuovo riapre la regola").isTrue();
    }

    @Test
    @DisplayName("in palestra resta solo il divieto del pesante sulla zona: via lo squat con il bilanciere, la pressa resta")
    void onlyTheHeavyWorkStaysOut() {
        UUID athlete = UUID.randomUUID();
        AthleteInjury hernia = hernia();
        hernia.liveWith();
        app.myono.repository.PainReportRepository pains = org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class);
        HistoryAndRecordsService history = org.mockito.Mockito.mock(HistoryAndRecordsService.class);
        org.mockito.Mockito.when(history.openInjuries(athlete)).thenReturn(List.of(hernia));
        AthleteClock clock = org.mockito.Mockito.mock(AthleteClock.class);
        org.mockito.Mockito.when(clock.today(athlete)).thenReturn(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome")));
        var allowed = new GymCatalogue(new ExerciseCatalog(app.myono.TestJson.mapper()), pains, history, clock)
                .allowedFor(athlete, GymPlace.FULL_GYM);

        assertThat(allowed.exercises()).extracting(app.myono.dto.CatalogExercise::id).doesNotContain("Barbell_Squat")
                .contains("Leg_Press");
    }

    @Test
    @DisplayName("il coach lo legge: ci convive e si allena normalmente, niente cautele")
    void theCoachIsTold() {
        AthleteInjury hernia = hernia();
        hernia.liveWith();
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(hernia), List.of(), TODAY);

        String line = text.toString().lines().filter(one -> one.startsWith("- \"Ernia")).findFirst().orElseThrow();
        assertThat(line).contains("THEY LIVE WITH IT AND TRAIN NORMALLY")
                .contains("never tell them to be careful about it").doesNotContain("PAST THE USUAL RECOVERY");
        assertThat(text.toString()).contains("markLivesWithInjury");
    }
}
