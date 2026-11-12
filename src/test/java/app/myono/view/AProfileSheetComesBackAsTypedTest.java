package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Un foglio del profilo rifiutato torna aperto, solo lui, com'era scritto e con la frase sotto al campo
 * (taglio 9, J2, 27/09; la regola «un invio respinto torna com'era scritto» di
 * {@code src/main/resources/CLAUDE.md}).
 *
 * <p>E la riga della pagina, sotto, dice quello che è salvato: dopo «620» rifiutato il peso della riga resta
 * 62 kg, mentre il campo del foglio riporta 620. Un solo modello per le due avrebbe scritto «620 kg» nella
 * riga di un valore che non è stato salvato.
 */
class AProfileSheetComesBackAsTypedTest {

    @Test
    @DisplayName("il nome vuoto: il foglio del nome, la frase, nessuna scrittura")
    void theName() {
        String page = refused("nome", "displayName", "   ");

        assertThat(errorIn(page, "nome")).contains("Inserisci un nome visualizzato.");
    }

    @Test
    @DisplayName("il peso fuori scala: 620 nel campo, 168 com'era scritto, e la riga dice ancora 62 kg")
    void theBody() {
        String page = refused("corpo", "weightKg", "620", "heightCm", "168");

        assertThat(AccountPages.Profile.field(page, "weightKg")).contains("value=\"620\"");
        assertThat(AccountPages.Profile.field(page, "heightCm")).contains("value=\"168\"");
        assertThat(TemplatePages.element(page, "id=\"corpo-righe\"")).contains("62 kg · 168 cm")
                .doesNotContain("620");
    }

    @Test
    @DisplayName("la data di un dodicenne: la data scritta e il sesso scelto tornano")
    void theAge() {
        String twelve = app.myono.service.AthleteClockForTests.rome().serviceToday().minusYears(12).toString();
        String page = refused("eta", "birthDate", twelve, "sex", "male");

        assertThat(AccountPages.Profile.field(page, "birthDate")).contains("value=\"" + twelve + "\"");
        assertThat(sheet(page, "eta")).containsPattern("value=\"male\"[^>]*checked");
        assertThat(errorIn(page, "eta")).isNotBlank();
    }

    /**
     * Quattro caratteri, uno oltre il campo: il flash di un rifiuto tiene al più il limite del campo più uno (la
     * regola di S-201), e il campo ne prende tre. Con «187,5» la prova passava solo perché il flash tagliava ogni
     * numero a 21 (verifiche del taglio 9, M09).
     */
    @Test
    @DisplayName("la frequenza con la virgola: «18,5» torna scritto così, con la frase del numero intero")
    void theHeartRate() {
        String page = refused("fc", "maxHr", "18,5");

        assertThat(AccountPages.Profile.field(page, "maxHr")).contains("value=\"18,5\"");
        assertThat(errorIn(page, "fc")).contains("Scrivi un numero intero, come 187.");
    }

    @Test
    @DisplayName("le circonferenze: la vita illeggibile e il collo buono tornano tutti e due")
    void theMeasurements() {
        String page = refused("circonferenze", "waistCm", "ottanta", "neckCm", "34,5", "hipCm", "");

        assertThat(AccountPages.Profile.field(page, "waistCm")).contains("value=\"ottanta\"");
        assertThat(AccountPages.Profile.field(page, "neckCm")).contains("value=\"34,5\"");
        // L'esempio è una circonferenza, non un peso: «62,5» nel foglio delle circonferenze dava come esempio
        // il peso (verifiche del taglio 9, 27/09). E la frase del campo, con e senza script, è la stessa.
        assertThat(errorIn(page, "circonferenze")).contains("Scrivi un numero come 80,5.").doesNotContain("62,5");
        assertThat(AccountPages.Profile.field(page, "waistCm")).contains("title=\"Scrivi un numero come 80,5.\"");
    }

    @Test
    @DisplayName("l'altezza illeggibile: l'esempio è un'altezza")
    void theHeightExample() {
        String page = refused("corpo", "weightKg", "62", "heightCm", "centosessanta");

        assertThat(errorIn(page, "corpo")).contains("Scrivi un numero come 168,5.").doesNotContain("62,5");
        assertThat(AccountPages.Profile.field(page, "heightCm")).contains("title=\"Scrivi un numero come 168,5.\"");
        assertThat(AccountPages.Profile.field(page, "weightKg")).contains("title=\"Scrivi un numero come 62,5.\"");
    }

    /**
     * Lo manda, controlla che non sia stato scritto niente e che torni al suo foglio, e rende la pagina con
     * il flash: il foglio rifiutato aperto, e nessun altro.
     */
    private static String refused(String sheet, String... fields) {
        var profile = new AccountPages.Profile();
        MvcResult result = profile.post("/profile/" + sheet, fields);

        verify(profile.users, never()).updateProfile(any(), any(), any());
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?" + sheet + "=true#" + sheet);
        String page = profile.page(result.getFlashMap());
        Matcher open = Pattern.compile("<dialog[^>]*\\sid=\"([a-z-]+)\"[^>]*\\sopen[\\s=>]|<dialog[^>]*\\sopen[^>]*\\sid=\"([a-z-]+)\"")
                .matcher(page);
        java.util.List<String> opened = new java.util.ArrayList<>();
        while (open.find()) {
            opened.add(open.group(1) != null ? open.group(1) : open.group(2));
        }
        assertThat(opened).as("un foglio aperto, quello rifiutato").containsExactly(sheet);
        return page;
    }

    private static String sheet(String page, String id) {
        return TemplatePages.element(page, "id=\"" + id + "\"");
    }

    private static String errorIn(String page, String id) {
        return TemplatePages.element(sheet(page, id), "data-arrive-here");
    }
}
