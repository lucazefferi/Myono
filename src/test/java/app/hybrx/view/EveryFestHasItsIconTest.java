package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un'icona per ogni festa, dentro il disco</b> (Luca, 03/10). Prima le quattro feste - allenamento chiuso, record,
 * settimana completata, gara fatta - si distinguevano solo dalla frase. Il segno porta l'icona, nascosta, e lo script la
 * copia nel disco: le sagome stanno nei template, e lo script non sa disegnarle.
 */
class EveryFestHasItsIconTest {

    private static String mark(String kind) {
        return TemplatePages.view("fragments/fest :: mark(kind='" + kind + "',key='k',since=null,within=null)", Map.of());
    }

    @Test
    @DisplayName("ognuna delle quattro feste porta un'icona sua dentro il segno")
    void fourFestsFourIcons() {
        Set<String> drawings = new HashSet<>();
        for (String kind : new String[] {"seduta", "record", "settimana", "gara"}) {
            String mark = mark(kind);
            assertThat(mark).as(kind).contains("class=\"fest-mark\"").contains("hidden").contains("<svg");
            drawings.add(mark.substring(mark.indexOf("<svg"), mark.indexOf("</svg>")));
        }
        assertThat(drawings).as("quattro disegni diversi").hasSize(4);
    }

    @Test
    @DisplayName("lo script copia l'icona del segno nel disco, sopra la frase")
    void theScriptCopiesItIntoTheDisc() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        String fests = js.substring(js.indexOf("function disegna(segno)"), js.indexOf("function inizia(radice)", js.indexOf("function disegna(segno)")));
        assertThat(fests).contains("segno.querySelector('svg')").contains("cloneNode(true)").contains("'fest-icon'");
    }
}
