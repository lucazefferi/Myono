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
        assertThat(radio(page, "manage-" + SABATO.id()))
                .as("il radio c'è: un'assenza su una stringa vuota passerebbe sempre")
                .isNotEmpty().doesNotContain("checked");
        assertThat(radio(page, "agenda-open-none")).isNotEmpty().doesNotContain("checked");
        assertThat(page)
                .as("mai due cose aperte insieme: con una seduta aperta nessun foglio arriva aperto")
                .doesNotContain("data-sheet-autoopen");
        assertThat(AgendaPages.element(page, "id=\"week-habits\"").substring(0,
                        AgendaPages.element(page, "id=\"week-habits\"").indexOf('>')))
                .doesNotContainPattern("\\sopen[\\s=>]");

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
        assertThat(AgendaPages.element(panel, "role=\"alert\""))
                .as("la frase si porta in vista all'arrivo: la pagina che torna al pixel di prima la"
                        + " lasciava 600 punti sopra lo schermo")
                .contains("data-arrive-here");
    }

    @Test
    @DisplayName("un «Modifica» respinto riapre la piega con i valori scritti, non con quelli del database")
    void aRefusedEditReopensWithWhatWasWritten() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("openSession", GIOVEDI.id());
            model.put("sessionError", "planned.error.distance");
            model.put("sessionEdit", new app.hybrx.dto.PlannedSessionForm(
                    LUNEDI.plusDays(4).toString(), "07:15", "WALKING", "900", "50", null, "lungo lento"));
        });

        String edit = AgendaPages.element(AgendaPages.element(page, "id=\"seduta-" + GIOVEDI.id() + "\""),
                "class=\"planned-edit\"");
        assertThat(edit.substring(0, edit.indexOf('>'))).as("la piega rinasce aperta")
                .containsPattern("\\sopen[\\s=>]");
        assertThat(field(edit, "km-" + GIOVEDI.id())).contains("value=\"900\"");
        assertThat(field(edit, "note-" + GIOVEDI.id())).contains("value=\"lungo lento\"");
        assertThat(field(edit, "time-" + GIOVEDI.id())).contains("value=\"07:15\"");
        assertThat(field(edit, "day-" + GIOVEDI.id())).contains("value=\"" + LUNEDI.plusDays(4) + "\"");
        assertThat(field(edit, "min-" + GIOVEDI.id())).contains("value=\"50\"");
        assertThat(edit).containsPattern("<option value=\"WALKING\"[^>]*selected")
                .doesNotContainPattern("<option value=\"RUNNING\"[^>]*selected");

        String other = AgendaPages.element(AgendaPages.element(page, "id=\"seduta-" + SABATO.id() + "\""),
                "class=\"planned-edit\"");
        assertThat(other.substring(0, other.indexOf('>')))
                .as("l'altra seduta resta chiusa, con i suoi valori")
                .doesNotContainPattern("\\sopen[\\s=>]");
        assertThat(field(other, "km-" + SABATO.id())).contains("value=\"8\"");

        String plain = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI));
            model.put("openSession", GIOVEDI.id());
        });
        String closed = AgendaPages.element(plain, "class=\"planned-edit\"");
        assertThat(closed.substring(0, closed.indexOf('>')))
                .as("arrivando dalla home la piega resta chiusa: si e' chiesto il pannello, non la modifica")
                .doesNotContainPattern("\\sopen[\\s=>]");
    }

    @Test
    @DisplayName("un pannello che arriva aperto nella settimana apre anche la piega, per questa visita")
    void theWeekFoldArrivesOpenWithItsPanel() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI));
            model.put("openSession", GIOVEDI.id());
            model.put("openSessionInWeek", true);
        });
        String fold = AgendaPages.element(page, "data-remember=\"agenda-week\"");
        assertThat(fold.substring(0, fold.indexOf('>'))).contains("data-remember-open-now");

        String plain = AgendaPages.planned(model -> model.put("openSessionInWeek", false));
        String quiet = AgendaPages.element(plain, "data-remember=\"agenda-week\"");
        assertThat(quiet.substring(0, quiet.indexOf('>'))).doesNotContain("data-remember-open-now");
    }

    @Test
    @DisplayName("un avviso in cima si porta in vista anche lui")
    void anErrorOnTopIsBroughtIntoView() {
        String page = AgendaPages.planned(model -> model.put("plannedError", "planned.error.gone"));
        String alert = AgendaPages.element(page, "class=\"alert alert-error\"");
        assertThat(alert).contains("Quella seduta non c").contains("data-arrive-here");
    }

    /**
     * Lo script rispetta quello che il server ha marcato. Il comportamento vero si guarda nel
     * browser (skill controllo-ui); qui si legge che lo script legge gli attributi che il server
     * scrive - se smette di leggerli la pagina torna al pixel di prima sopra all'errore, o richiude
     * la piega sopra al pannello chiesto.
     */
    @Test
    @DisplayName("lo script non rimette la pagina al pixel di prima sopra a un errore, e non richiude la piega chiesta")
    void theScriptHonoursWhatTheServerMarked() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        String restore = js.substring(js.indexOf("var CHIAVE = 'hybrx.dove';"),
                js.indexOf("window.addEventListener('pagehide', scrivi);"));
        assertThat(restore).contains("document.querySelector('[data-arrive-here]')")
                .containsPattern("scrollIntoView\\(\\{[^}]*block: 'center'")
                .as("e il pixel di prima non si rimette sopra all'errore")
                .containsPattern("if \\(!daVedere && era && era\\.p === qui");
        String remember = js.substring(js.indexOf("function remember(fold)"), js.indexOf("function bind()"));
        assertThat(remember).contains("fold.hasAttribute('data-remember-open-now')");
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

        Matcher hidden = Pattern.compile("([^{}]+)\\{[^{}]*display:\\s*none[^{}]*\\}").matcher(block);
        java.util.List<String> selectors = new java.util.ArrayList<>();
        while (hidden.find()) {
            for (String one : hidden.group(1).split(",")) {
                selectors.add(one.strip());
            }
        }
        assertThat(selectors)
                .as("una lista di ammessi e non di vietati: a[data-sheet-close] o .orb-x nasconderebbero"
                        + " anche la X-collegamento, e una guardia sul testo esatto non li vedeva")
                .containsExactlyInAnyOrder(".checkin-dialog[open] button[data-sheet-close]",
                        ".checkin-dialog[open] [data-checkin-close]");
    }

    private static String field(String html, String id) {
        Matcher m = Pattern.compile("<input[^>]*id=\"" + Pattern.quote(id) + "\"[^>]*>").matcher(html);
        return m.find() ? m.group() : "";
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
