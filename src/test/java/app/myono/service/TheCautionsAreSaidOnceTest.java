package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Le cautele si dicono una volta per tutte le superfici (30/11, DA-FARE §115 D). Roberto, trainer della prova: <i>«se le dici
 * ho questo o quello ti continua a dire stai attento qui, stai attento là»</i>. Il blocco dei dolori e degli infortuni è lo
 * stesso per la chat, i riquadri e il buongiorno: un dolore detto prima di oggi vi arriva «già spiegato».
 */
class TheCautionsAreSaidOnceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private static PainReport knee(LocalDate since) {
        return new PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, since, since.atStartOfDay(InjuryWindow.ROME).toInstant());
    }

    @Test
    @DisplayName("un dolore di oggi si spiega; uno di ieri arriva già spiegato, con la regola per tutte le superfici")
    void aPainOfAnotherDayIsAlreadyExplained() {
        StringBuilder today = new StringBuilder();
        OpenInjuries.appendPains(today, List.of(knee(TODAY)), TODAY);
        assertThat(today.toString()).doesNotContain("ALREADY EXPLAINED");

        StringBuilder yesterday = new StringBuilder();
        OpenInjuries.appendPains(yesterday, List.of(knee(TODAY.minusDays(1))), TODAY);
        assertThat(yesterday.toString()).contains("(1 day(s) ago); ALREADY EXPLAINED\n")
                .contains(OpenInjuries.ALREADY_EXPLAINED);
        assertThat(OpenInjuries.ALREADY_EXPLAINED).contains("care measures").contains("warning signs")
                .contains("do not tell them to be careful");
    }

    /** Senza il giorno di oggi il blocco si scrive senza i giorni, come quello degli infortuni (revisione del 30/11): si fermava. */
    @Test
    void withoutTodayThePainIsStillWritten() {
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendPains(text, List.of(knee(TODAY.minusDays(3))), null);

        assertThat(text.toString()).contains("knee, right: 4/10, since " + TODAY.minusDays(3) + "\n")
                .doesNotContain("ALREADY EXPLAINED");
    }

    @Test
    @DisplayName("un infortunio di un altro giorno arriva già spiegato anche lui")
    void anInjuryOfAnotherDayIsAlreadyExplained() {
        AthleteInjury hernia = new AthleteInjury(UUID.randomUUID(), "Ernia L5 S1", TODAY.minusDays(200), null);
        hernia.recordedAt(TODAY.minusDays(30).atStartOfDay(InjuryWindow.ROME).toInstant());
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(hernia), List.of(), TODAY);
        assertThat(text.toString()).contains("; ALREADY EXPLAINED").contains(OpenInjuries.ALREADY_EXPLAINED);

        // Dalla revisione del 30/11: conta il giorno in cui l'ha detto, non quello in cui è cominciato.
        AthleteInjury toldToday = new AthleteInjury(UUID.randomUUID(), "Distorsione caviglia", TODAY.minusDays(5), null);
        toldToday.recordedAt(TODAY.atTime(9, 0).atZone(InjuryWindow.ROME).toInstant());
        StringBuilder today = new StringBuilder();
        OpenInjuries.appendTo(today, List.of(toldToday), List.of(), TODAY);
        assertThat(today.toString()).doesNotContain("ALREADY EXPLAINED");
    }
}
