package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Attività programmate» (26/10, Luca: «Fai mock per migliorare questo», con la carta «La tua settimana» chiusa e vuota in
 * cima e tre righe sotto; dai mock la A). La settimana non si richiude: e' la carta per cui si apre la pagina, e chiusa era
 * una carta grande con un titolo e basta. La frase su come spostare va nel «?» accanto al titolo; sotto i giorni il comando
 * pieno «+ Programma una seduta», e in una riga, piu' piccoli, «Riorganizza» e «Storico». La carta delle righe non c'e'
 * piu'.
 */
class TheWeekCarriesItsCommandsTest {

    @Test
    @DisplayName("la settimana sempre aperta, la frase nel «?», i tre comandi sotto i giorni, e nessuna carta di righe")
    void theWeekCarriesItsCommands() {
        String page = AgendaPages.planned(model -> { });
        String week = TemplatePages.element(page, "class=\"card agenda-week-card\"");

        assertThat(week).as("niente piega").doesNotContain("<details class=\"card-fold agenda-week-fold\"")
                .doesNotContain("data-remember=\"agenda-week\"").doesNotContain("class=\"muted agenda-hint\"");
        String title = TemplatePages.element(week, "class=\"card-title-row\"");
        assertThat(title).contains(">La tua settimana<").contains("<details class=\"explain\"")
                .contains("Tocca e sposta l");
        String commands = TemplatePages.element(week, "class=\"agenda-commands\"");
        assertThat(commands).contains("class=\"btn btn-primary agenda-new\"").contains("data-sheet-open=\"new-session\"")
                .contains(">Programma una seduta<").contains("href=\"/planned?ripianifica=&amp;settimana=0\"").contains(">Riorganizza<")
                .contains("href=\"/sessions\"").contains(">Storico<");
        assertThat(week.indexOf("agenda-commands")).as("sotto i giorni").isGreaterThan(week.indexOf("agenda-week"));
        assertThat(page).doesNotContain("class=\"card agenda-links\"");
    }
}
