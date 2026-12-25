package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MedicalReport;
import app.myono.model.BodyArea;

/**
 * I referti medici nel blocco dei fatti del coach (20/11, Luca: «il coach deve SEMPRE tenerne conto»): il testo clinico dei più
 * recenti con la zona, il tipo e i giorni, un tetto sul testo e sul numero, e l'istruzione di tenerli presenti senza una diagnosi.
 */
class ReportFactsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private static MedicalReport report(String name, LocalDate on, String body) {
        return new MedicalReport(UUID.randomUUID(), name, MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, on, null, null,
                body, null, null, Instant.now());
    }

    @Test
    @DisplayName("senza referti il blocco non c'è")
    void nothingWithoutReports() {
        StringBuilder text = new StringBuilder();
        ReportFacts.appendTo(text, List.of(), TODAY);
        assertThat(text).isEmpty();
    }

    @Test
    @DisplayName("il blocco dice il tipo, la zona, quanto è vecchio e il testo; e di tenerlo SEMPRE presente, senza diagnosi")
    void theBlock() {
        StringBuilder text = new StringBuilder();
        ReportFacts.appendTo(text, List.of(report("RM ginocchio destro", TODAY.minusDays(4), "Condropatia di grado II.")), TODAY);

        assertThat(text.toString()).contains("MEDICAL REPORTS").contains("RM ginocchio destro (MRI, knee right), exam 4 days ago")
                .contains("Condropatia di grado II.").contains("ALWAYS take them into account")
                .contains("not a diagnosis").contains("An old report is old");
    }

    @Test
    @DisplayName("un referto non sospende la sua zona e non aspetta un via libera che l'app non ha (21/12)")
    void aReportNeverWaitsForAClearance() {
        // Cards «senza gambe finché non hai il via libera» for a knee scan: the old line said «let their doctor decide».
        assertThat(ReportFacts.INSTRUCTIONS).contains("NEVER stops the training").contains("never waits for a clearance")
                .contains("keep every exercise the athlete asked for").doesNotContain("let their doctor");
    }

    @Test
    @DisplayName("un farmaco scritto in un referto non arriva al coach, né dal nome né dal testo, anche a cavallo del taglio")
    void noMedicineNames() {
        String cut = "x".repeat(ReportFacts.CHARS_EACH - 6) + " tachipirina 1000 al bisogno";
        StringBuilder text = new StringBuilder();
        ReportFacts.appendTo(text, List.of(report("Visita, terapia con Voltaren", TODAY, "Prosegue ibuprofene per 5 giorni. Condropatia."),
                report("Visita", TODAY, cut)), TODAY);

        assertThat(text.toString()).contains("[medicine]").contains("Condropatia.")
                .doesNotContainIgnoringCase("voltaren").doesNotContainIgnoringCase("ibuprofene").doesNotContainIgnoringCase("tachi");
    }

    @Test
    @DisplayName("un tetto: i primi quattro col testo, gli altri solo nominati; e il testo tagliato")
    void theCaps() {
        List<MedicalReport> many = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            many.add(report("Referto " + i, TODAY.minusDays(i), i == 0 ? "X".repeat(5_000) : "Testo " + i));
        }
        StringBuilder text = new StringBuilder();
        ReportFacts.appendTo(text, many, TODAY);
        String block = text.toString();

        assertThat(block).contains("Testo 3").doesNotContain("Testo 4").doesNotContain("Testo 5")
                .contains("Referto 4 (MRI, knee right), exam 4 days ago (text not shown here)");
        assertThat(block).doesNotContain("X".repeat(ReportFacts.CHARS_EACH + 10)).contains("...");
    }
}
