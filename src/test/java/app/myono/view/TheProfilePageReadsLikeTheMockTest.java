package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il profilo si legge come la schermata 27 del mock (taglio 9, 27/09): quattro sezioni di righe con il valore
 * a destra, «Manca» dove un campo richiesto non c'è, la riga rossa in fondo, e nessuna barra del salva - ogni
 * cosa si cambia nel suo foglio.
 *
 * <p><b>Prima</b> era un modulo lungo tre schermate, con i campi richiesti in cima, i facoltativi sotto e il
 * salva fermo in basso: aperto in due schede, chi salvava per secondo riscriveva tutto (D4).
 */
class TheProfilePageReadsLikeTheMockTest {

    @Test
    @DisplayName("le quattro sezioni, in quest'ordine, e i valori di Giulia a destra")
    void fourSectionsAndTheValues() {
        String page = new AccountPages.Profile().page(Map.of());

        assertThat(headings(page)).containsExactly("Il tuo corpo", "Come ti alleni", "L'app", "Account");
        assertThat(state(page, "Peso e altezza")).isEqualTo("62 kg · 168 cm");
        assertThat(state(page, "Età e sesso")).as("33 anni al 27/09/2026").isEqualTo("33 · Donna");
        assertThat(state(page, "Circonferenze")).isEqualTo("Aggiungi");
        assertThat(state(page, "Che atleta sei")).isEqualTo("Ibrido");
        assertThat(state(page, "Quanto ti muovi")).isEqualTo("Attivo");
        assertThat(state(page, "Frequenza massima")).as("la stima nella riga piccola, il numero a destra").matches("[0-9]{3}");
        assertThat(row(page, "Frequenza massima")).contains("stimata dall&#39;età");
        assertThat(state(page, "Lingua")).isEqualTo("Italiano");
    }

    @Test
    @DisplayName("un campo richiesto che manca dice «Manca», nel colore dell'avviso")
    void missingSaysSo() {
        var profile = new AccountPages.Profile();
        var giulia = AccountPages.Profile.giulia();
        var noWeight = new app.myono.dto.AthleteProfile(giulia.displayName(), giulia.email(), giulia.birthDate(),
                null, giulia.heightCm(), giulia.declaredMaxHr(), giulia.preferredLanguage(),
                giulia.preferredTheme(), giulia.preferredAccent(), giulia.sex(), giulia.lifestyle(), giulia.athleteType(), null, null, null,
                giulia.timeZone(), false, app.myono.model.LookStyle.BENTO, false);
        when(profile.users.getProfile(AccountPages.ATHLETE)).thenReturn(noWeight);
        stubAthlete(profile, noWeight);

        String page = profile.page(Map.of());

        assertThat(state(page, "Peso e altezza")).isEqualTo("Manca");
        assertThat(row(page, "Peso e altezza")).containsPattern("class=\"record-state[^\"]*\\bis-missing\\b");
        assertThat(row(page, "Che atleta sei")).doesNotContain("is-missing");
    }

    @Test
    @DisplayName("«Ricomincia da zero» è l'ultima riga, rossa; niente barra del salva, nessun foglio aperto")
    void theDangerRowIsLastAndNothingIsOpen() {
        String page = new AccountPages.Profile().page(Map.of());
        String account = TemplatePages.element(page, "id=\"account-righe\"");

        List<String> rows = new ArrayList<>();
        Matcher tile = Pattern.compile("<li class=\"record-tile[^\"]*\"").matcher(account);
        while (tile.find()) {
            rows.add(tile.group());
        }
        assertThat(rows.get(rows.size() - 1)).contains("is-danger");
        assertThat(rows.stream().filter(r -> r.contains("is-danger"))).hasSize(1);
        assertThat(TemplatePages.element(account, "is-danger")).contains("Ricomincia da zero");
        assertThat(page).doesNotContain("save-float", "profile-form");
        assertThat(page).doesNotContainPattern("<dialog[^>]*\\sopen[\\s=>]");
    }

    @Test
    @DisplayName("una riga apre il suo foglio anche senza script: ?corpo manda aperto il corpo, e solo lui")
    void aRowOpensItsSheet() {
        String page = new AccountPages.Profile().page(Map.of(), "corpo", "true");

        assertThat(row(page, "Peso e altezza")).contains("href=\"/profile?corpo=true#corpo\"");
        assertThat(TemplatePages.element(page, "id=\"corpo\"")).containsPattern("<dialog[^>]*\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"corpo\"");
        Matcher open = Pattern.compile("<dialog[^>]*\\sopen[\\s=>]").matcher(page);
        int opened = 0;
        while (open.find()) {
            opened++;
        }
        assertThat(opened).isEqualTo(1);
    }

    /**
     * Ogni foglio del profilo parte una volta (verifiche del taglio 9, 27/09): due tocchi a 60 ms su «Salva» in
     * «Circonferenze» e in «Peso e altezza» mandavano due POST. Oggi senza danno - la seconda scrittura trova lo
     * stesso numero - ma il modulo che scrive un peso scrive anche una pesata, e la regola della casa
     * ({@code data-send-once}) vale per ogni modulo che scrive.
     */
    @Test
    @DisplayName("ogni foglio del profilo si manda una volta sola")
    void everySheetIsSentOnce() {
        String page = new AccountPages.Profile().page(Map.of());
        for (app.myono.controller.ProfileSheet sheet : app.myono.controller.ProfileSheet.values()) {
            String form = TemplatePages.element(page, "action=\"/profile/" + sheet.id() + "\"");
            assertThat(form).as(sheet.id()).startsWith("<form").containsPattern("<form[^>]*\\sdata-send-once[\\s>=]");
        }
    }

    private static void stubAthlete(AccountPages.Profile profile, app.myono.dto.AthleteProfile shown) {
        // Il profilo della pagina viene dal CurrentAthlete del controller: lo si ricostruisce con quello nuovo.
        app.myono.controller.CurrentAthlete athlete =
                (app.myono.controller.CurrentAthlete) org.springframework.test.util.ReflectionTestUtils
                        .getField(profile.controller, "athlete");
        when(athlete.profile()).thenReturn(Optional.of(shown));
    }

    private static List<String> headings(String page) {
        List<String> found = new ArrayList<>();
        Matcher h2 = Pattern.compile("<h2 class=\"page-section-h\">([^<]*)</h2>").matcher(page);
        while (h2.find()) {
            found.add(h2.group(1).replace("&#39;", "'"));
        }
        return found;
    }

    /** La riga il cui nome è questo. */
    private static String row(String page, String name) {
        int at = page.indexOf(">" + name + "<");
        assertThat(at).as("la riga «" + name + "»").isPositive();
        return TemplatePages.whole(page, page.lastIndexOf("<li class=\"record-tile", at));
    }

    /** Il valore a destra della riga. */
    private static String state(String page, String name) {
        Matcher state = Pattern.compile("class=\"record-state[^\"]*\">([^<]*)</span>").matcher(row(page, name));
        assertThat(state.find()).as("il valore di «" + name + "»").isTrue();
        return state.group(1).strip().replace("&#39;", "'");
    }
}
