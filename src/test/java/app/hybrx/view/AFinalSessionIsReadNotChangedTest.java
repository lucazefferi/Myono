package app.hybrx.view;

import static app.hybrx.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * <b>Più di tre giorni fa una seduta è definitiva, e la pagina non offre di cambiarla</b> (Luca, 04/11: «Sedute passate
 * nel calendario possono essere modificabili per 3 giorni, dopodiché diventano definitive»).
 *
 * <p>Il foglio di una riga fuori settimana aveva le caselle che aprono i fogli, «Salta» e «Rimettila» anche su una seduta
 * di un mese fa. Resa la pagina vera: le caselle si leggono, i fogli non ci sono, una frase dice perché, e «Elimina» resta
 * (non è una correzione, come per una gara passata). Tre giorni fa è ancora tutto come prima.
 */
class AFinalSessionIsReadNotChangedTest {

    private static final PlannedSessionView QUATTRO_GIORNI_FA_SALTATA = AgendaPages.seduta(
            OGGI.minusDays(4), SportType.RUNNING, new BigDecimal("8.0"), (short) 45, "Lento", PlannedStatus.SKIPPED);
    private static final PlannedSessionView DIECI_GIORNI_FA_APERTA = AgendaPages.seduta(
            OGGI.minusDays(10), SportType.RUNNING, new BigDecimal("6.0"), (short) 40, "Lento", PlannedStatus.PLANNED);
    private static final PlannedSessionView TRE_GIORNI_FA_SALTATA = AgendaPages.seduta(
            OGGI.minusDays(3), SportType.RUNNING, new BigDecimal("8.0"), (short) 45, "Lento", PlannedStatus.SKIPPED);

    private static String page() {
        return AgendaPages.planned(model -> model.put("planned",
                List.of(DIECI_GIORNI_FA_APERTA, QUATTRO_GIORNI_FA_SALTATA, TRE_GIORNI_FA_SALTATA)));
    }

    private static String sheetOf(String page, PlannedSessionView session) {
        return AgendaPages.element(page, "id=\"seduta-" + session.id() + "\"");
    }

    @Test
    @DisplayName("più di tre giorni fa: niente fogli, niente Salta né Rimettila, la frase; Elimina resta")
    void aFinalSessionIsReadNotChanged() {
        String page = page();
        for (PlannedSessionView old : List.of(DIECI_GIORNI_FA_APERTA, QUATTRO_GIORNI_FA_SALTATA)) {
            String sheet = sheetOf(page, old);
            assertThat(sheet).as("le caselle si leggono").doesNotContain("data-sheet-open").doesNotContain("foglio=");
            assertThat(page).as("i fogli delle caselle non ci sono")
                    .doesNotContain("id=\"quando-" + old.id() + "\"")
                    .doesNotContain("id=\"allenamento-" + old.id() + "\"")
                    .doesNotContain("id=\"nota-" + old.id() + "\"");
            assertThat(sheet).doesNotContain(">Salta<").doesNotContain(">Rimettila<")
                    .contains("Più di tre giorni fa: questa seduta è definitiva.")
                    .contains(">Elimina<");
        }
    }

    @Test
    @DisplayName("tre giorni fa si cambia ancora: i fogli e «Rimettila»")
    void threeDaysAgoStillChanges() {
        String page = page();
        String sheet = sheetOf(page, TRE_GIORNI_FA_SALTATA);
        assertThat(sheet).contains("data-sheet-open").contains(">Rimettila<").doesNotContain("definitiva");
        assertThat(page).contains("id=\"quando-" + TRE_GIORNI_FA_SALTATA.id() + "\"");
    }
}
