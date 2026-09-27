package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La riga di una gara sullo storico è la riga delle date di «Gare, eventi e obiettivi» e della home
 * ({@code week-strip :: eventRow}), scritta una seconda volta di proposito, e tenuta in riga da qui (taglio 8,
 * 27/09).
 *
 * <p><b>Perché non il frammento stesso.</b> Sullo storico la riga apre un foglio e non una piega, il tipo si
 * dice sempre (lì si mescolano gare e test) e in coda sta «Com'è andata?» e non «Modifica»: tre rami
 * «storico» dentro alla riga della home, cioè toccare due pagine verificate per una terza. <b>E perché una
 * prova.</b> Due scritture della stessa riga divergono al primo ritocco (la regola di
 * {@code src/main/resources/CLAUDE.md}: due posti, una prova che li tiene insieme) - <i>«il box deve essere
 * identico»</i>. Qui si confrontano le classi della riga resa, fino al foglio o alla piega: ogni classe della
 * riga di /programma c'è anche sullo storico, e lo storico ne ha in più solo le sue due.
 */
class TheRaceRowIsTheCalendarRowTest {

    private static final Pattern CLASS = Pattern.compile("class=\"([^\"]+)\"");

    /** Le classi della riga, dal suo {@code <li>} al primo foglio o piega. */
    private static Set<String> classesOf(String row) {
        int end = row.length();
        for (String stop : new String[] {"<dialog", "<details"}) {
            int at = row.indexOf(stop);
            if (at > 0 && at < end) {
                end = at;
            }
        }
        Set<String> classes = new TreeSet<>();
        Matcher found = CLASS.matcher(row.substring(0, end));
        while (found.find()) {
            for (String one : found.group(1).split("\\s+")) {
                classes.add(one);
            }
        }
        return classes;
    }

    @Test
    @DisplayName("ogni classe della riga di /programma c'e' anche sullo storico, e lo storico ne aggiunge solo due")
    void theSkeletonIsTheSame() {
        String programme = TheProgrammePageRendersTest.renderWith(Map.of());
        int start = programme.indexOf("<li class=\"record-tile event-row");
        assertThat(start).as("la riga di /programma").isPositive();
        Set<String> calendar = classesOf(TemplatePages.whole(programme, start));
        calendar.removeAll(Set.of("event-row-gone", "event-row-today"));

        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.race("Mezza di Bergamo", 35);
        String history = storico.render(storico.get("/storico/gare"));
        Set<String> race = classesOf(TheStoricoRowsTest.rowOf(history, "Mezza di Bergamo"));

        assertThat(race).as("la riga dello storico ha tutto quello che ha la riga del calendario")
                .containsAll(calendar);
        Set<String> more = new TreeSet<>(race);
        more.removeAll(calendar);
        assertThat(more).as("e in piu' solo la sua classe, e il tipo che dice sempre")
                .isSubsetOf(Set.of("race-row", "event-row-kind"));
    }
}
