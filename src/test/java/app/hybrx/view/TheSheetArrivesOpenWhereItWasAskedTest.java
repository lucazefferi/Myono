package app.hybrx.view;

import static app.hybrx.view.AgendaPages.LUNEDI;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;

/**
 * <b>Quello che deve essere aperto all'arrivo lo scrive il server, e mai due cose insieme.</b>
 *
 * <p><i>«Se tocco la corsa del giovedì nella home e seleziono modifica, elimina o sposta attività
 * deve aprirmi "la tua settimana" con l'attività di corsa giovedì aperta e modificabile»</i>: il
 * pannello di quella seduta nasce aperto ({@code ?seduta=}). Il foglio delle abitudini si apre anche
 * senza script ({@code ?abitudini}: prima era un bottone che senza script non faceva niente), e il
 * foglio «Nuova seduta» arriva aperto da un {@code +} dell'agenda ({@code ?nuova=}). Ogni foglio che
 * il server manda aperto dice quale parametro va tolto dall'indirizzo, così ricaricando non si
 * riapre; e chi non ha lo script lo chiude con un collegamento, perché una X-bottone senza script non
 * fa niente.
 *
 * <p>E un errore di «Modifica» o di «Sposta» torna <b>dentro</b> al pannello della sua seduta, non in
 * cima alla pagina: la pagina torna al pixel di prima, e un avviso in cima sarebbe fuori vista.
 */
class TheSheetArrivesOpenWhereItWasAskedTest {

    private static final PlannedSessionView GIOVEDI = AgendaPages.corsa(LUNEDI.plusDays(3));
    private static final PlannedSessionView SABATO = AgendaPages.corsa(LUNEDI.plusDays(5));

    @Test
    @DisplayName("arrivando dalla home, il pannello della seduta nasce aperto, e solo quello")
    void theSessionFromTheHomeArrivesOpen() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("openSession", GIOVEDI.id());
        });

        assertThat(radio(page, "manage-" + GIOVEDI.id())).contains("checked");
        assertThat(radio(page, "manage-" + SABATO.id())).doesNotContain("checked");
        assertThat(radio(page, "agenda-open-none")).doesNotContain("checked");

        String plain = AgendaPages.planned(model -> model.put("agendaWeek", AgendaPages.settimana(GIOVEDI)));
        assertThat(radio(plain, "agenda-open-none")).contains("checked");
        assertThat(plain).doesNotContain("data-sheet-autoopen");
    }

    @Test
    @DisplayName("?abitudini manda aperto il foglio delle abitudini, con il parametro da togliere e la X-collegamento")
    void theHabitsSheetArrivesOpen() {
        String page = AgendaPages.planned(model -> {
            model.put("openSheet", "week-habits");
            model.put("agendaWeekOffset", 2);
            model.put("monthOffset", 1);
        });

        String sheet = AgendaPages.element(page, "id=\"week-habits\"");
        assertThat(sheet).startsWith("<dialog").containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen")
                .contains("data-sheet-autoopen-drop=\"abitudini\"");
        assertThat(count(page, "data-sheet-autoopen=")).as("uno solo").isEqualTo(1);
        assertThat(sheet)
                .as("la X riporta alla stessa settimana e allo stesso mese, senza ?abitudini")
                .containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/planned\\?settimana=2&amp;mese=1\"");
        assertThat(sheet).as("e le tre frasi su da dove viene la regola stanno nel foglio")
                .contains("Corsa e palestra: meglio in giorni diversi");

        assertThat(AgendaPages.element(AgendaPages.planned(model -> { }), "id=\"week-habits\""))
                .doesNotContain("data-sheet-autoopen");
    }

    @Test
    @DisplayName("?nuova manda aperto il foglio «Nuova seduta», uno solo")
    void theNewSessionSheetArrivesOpen() {
        String page = AgendaPages.weekly(model -> model.put("openSheet", "new-session"));

        String sheet = AgendaPages.element(page, "id=\"new-session\"");
        assertThat(sheet).containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"nuova\"");
        assertThat(count(page, "data-sheet-autoopen=")).isEqualTo(1);
        assertThat(AgendaPages.element(AgendaPages.weekly(model -> { }), "id=\"new-session\""))
                .doesNotContain("data-sheet-autoopen");
    }

    @Test
    @DisplayName("un errore di «Modifica» torna nel pannello aperto della sua seduta, non in cima")
    void aPanelErrorIsInsideThePanel() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("openSession", GIOVEDI.id());
            model.put("sessionError", "planned.error.distance");
        });

        String panel = AgendaPages.element(page, "id=\"seduta-" + GIOVEDI.id() + "\"");
        assertThat(panel).contains("I chilometri devono stare fra 0,1 e 500.");
        assertThat(AgendaPages.element(page, "id=\"seduta-" + SABATO.id() + "\""))
                .doesNotContain("I chilometri devono");
        assertThat(page.indexOf("I chilometri devono")).isEqualTo(page.lastIndexOf("I chilometri devono"));
    }

    /**
     * Senza script la X di un foglio mandato aperto si nasconde, perché una X-bottone lì non chiude
     * niente; una X-collegamento chiude, e deve vedersi. È un fatto del foglio di stile.
     */
    @Test
    @DisplayName("senza script si nasconde solo la X-bottone, non la X-collegamento")
    void withoutAScriptOnlyTheButtonCrossHides() throws IOException {
        String checkin = Files.readString(Path.of("src/main/resources/static/css/checkin.css"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        int media = checkin.indexOf("@media (scripting: none)");
        String block = checkin.substring(media, checkin.indexOf("@media (scripting: enabled)", media));

        assertThat(block).contains(".checkin-dialog[open] button[data-sheet-close]")
                .doesNotContainPattern("\\.checkin-dialog\\[open\\] \\[data-sheet-close\\]");
    }

    private static String radio(String page, String id) {
        Matcher m = Pattern.compile("<input[^>]*id=\"" + Pattern.quote(id) + "\"[^>]*>").matcher(page);
        return m.find() ? m.group() : "";
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            n++;
        }
        return n;
    }
}
