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
 * <p>E un errore di un foglio della seduta torna <b>dentro</b> a quel foglio, e uno di Salta o Elimina dentro al
 * pannello della seduta, non in cima alla pagina: la pagina torna al pixel di prima, e un avviso in cima sarebbe
 * fuori vista.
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
        String page = AgendaPages.planned(model -> model.put("openSheet", "new-session"));

        String sheet = AgendaPages.element(page, "id=\"new-session\"");
        assertThat(sheet).containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"nuova\"");
        assertThat(count(page, "data-sheet-autoopen=")).isEqualTo(1);
        assertThat(AgendaPages.element(AgendaPages.planned(model -> { }), "id=\"new-session\""))
                .doesNotContain("data-sheet-autoopen");
    }

    /**
     * <b>Il «+» dello storico apre il foglio anche senza script</b> (taglio 5, 26/09): era un bottone
     * che senza script non faceva niente. Ora è un collegamento a {@code /sessions?inserisci=true}, e il
     * server manda il foglio aperto, con il parametro da togliere e la X-collegamento; con lo script il
     * collegamento apre il foglio come prima. <b>La home non cambia</b>: il suo frammento non ha
     * {@code manualBack}, e resta il bottone con la X-bottone, anche dopo un rifiuto.
     */
    @Test
    @DisplayName("?inserisci manda aperto il foglio manuale sullo storico, con la X-collegamento; la home resta com'era")
    void theManualSheetArrivesOpenOnTheHistory() {
        String page = HistoryPages.render(new HistoryPages.Server()
                .list(0, 5, HistoryPages.giulia(), java.util.Map.of(), "inserisci", "true"));

        String sheet = TemplatePages.element(page, "id=\"manual-sheet\"");
        assertThat(sheet).startsWith("<dialog").containsPattern("\\sopen[\\s=>]")
                .contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"inserisci\"");
        assertThat(count(page, "data-sheet-autoopen=")).as("uno solo").isEqualTo(1);
        assertThat(sheet).as("la X riporta allo storico, senza ?inserisci")
                .containsPattern("<a class=\"orb-x\" data-sheet-close[^>]*href=\"/sessions\"");

        String plain = HistoryPages.render(new HistoryPages.Server().list(HistoryPages.giulia()));
        String closed = TemplatePages.element(plain, "id=\"manual-sheet\"");
        assertThat(closed.substring(0, closed.indexOf('>'))).isNotEmpty()
                .doesNotContain("data-sheet-autoopen").doesNotContainPattern("\\sopen[\\s=>]");
        assertThat(closed).as("la X-collegamento c'e' anche a foglio chiuso: e' quella che lo chiude")
                .contains("<a class=\"orb-x\" data-sheet-close");

        String refused = TemplatePages.element(HistoryPages.render(new HistoryPages.Server().list(0, 5,
                HistoryPages.giulia(), java.util.Map.of("manualError", "manual.error.duration"))),
                "id=\"manual-sheet\"");
        assertThat(refused.substring(0, refused.indexOf('>')))
                .as("un rifiuto sullo storico arriva aperto anche senza script, ma non toglie niente dall'indirizzo")
                .containsPattern("\\sopen[\\s=>]").contains("data-sheet-autoopen")
                .doesNotContain("data-sheet-autoopen-drop");

        for (java.util.Map<String, Object> model : java.util.List.<java.util.Map<String, Object>>of(
                java.util.Map.of(), java.util.Map.of("manualError", "manual.error.duration"))) {
            String home = TemplatePages.view("fragments/manual-activity :: manualActivity",
                    new java.util.HashMap<>(model));
            String homeSheet = TemplatePages.element(home, "id=\"manual-sheet\"");
            assertThat(home).as("la home: il comando e' ancora il bottone")
                    .containsPattern("<button class=\"manual-entry-open\" type=\"button\" data-sheet-open=\"manual-sheet\">")
                    .doesNotContain("inserisci");
            assertThat(homeSheet).as("e la X del foglio e' ancora il bottone")
                    .contains("<button class=\"orb-x\" type=\"button\" data-sheet-close")
                    .doesNotContain("<a class=\"orb-x\"");
            assertThat(homeSheet.substring(0, homeSheet.indexOf('>'))).isNotEmpty()
                    .doesNotContainPattern("\\sopen[\\s=>]").doesNotContain("data-sheet-autoopen-drop");
        }
    }

    /**
     * <b>Qualunque {@code ?inserisci} apre il foglio</b>, anche vuoto o con un valore che non e' un
     * booleano (verifica delle prove, V24): il javadoc di {@code history} lo promette, e un parametro letto
     * come {@code Boolean} risponderebbe 400 a {@code ?inserisci=abc} - la prova usava solo {@code true}.
     */
    @Test
    @DisplayName("?inserisci vuoto o con un valore qualunque apre il foglio, non una pagina d'errore")
    void anyInsertOpensTheSheet() {
        for (String value : new String[] {"", "abc", "1", "false"}) {
            String sheet = TemplatePages.element(HistoryPages.render(new HistoryPages.Server()
                    .list(0, 5, HistoryPages.giulia(), java.util.Map.of(), "inserisci", value)), "id=\"manual-sheet\"");
            assertThat(sheet.substring(0, sheet.indexOf('>'))).as("?inserisci=%s", value)
                    .containsPattern("\\sopen[\\s=>]").contains("data-sheet-autoopen-drop=\"inserisci\"");
        }
    }

    @Test
    @DisplayName("un errore senza il suo foglio torna nel pannello aperto della sua seduta, non in cima")
    void aPanelErrorIsInsideThePanel() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("openSession", GIOVEDI.id());
            model.put("sessionError", "planned.error.gone");
        });

        String panel = AgendaPages.element(page, "id=\"seduta-" + GIOVEDI.id() + "\"");
        assertThat(panel).contains("Quella seduta non c");
        assertThat(AgendaPages.element(page, "id=\"seduta-" + SABATO.id() + "\""))
                .doesNotContain("Quella seduta non c");
        assertThat(page.indexOf("Quella seduta non c")).isEqualTo(page.lastIndexOf("Quella seduta non c"));
        assertThat(AgendaPages.element(panel, "role=\"alert\""))
                .as("la frase si porta in vista all'arrivo: la pagina che torna al pixel di prima la"
                        + " lasciava 600 punti sopra lo schermo")
                .contains("data-arrive-here");
    }

    /**
     * Dal 06/10 «Modifica» sono i tre fogli delle caselle: respinto, si riapre il foglio del campo sbagliato
     * ({@code openSheet}, deciso dal controller dalla chiave dell'errore), con la frase dentro e i valori scritti; il
     * pannello sotto non la ripete.
     */
    @Test
    @DisplayName("un foglio respinto si riapre con i valori scritti e la frase dentro, non con quelli del database")
    void aRefusedEditReopensWithWhatWasWritten() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("openSession", GIOVEDI.id());
            model.put("openSheet", "allenamento-" + GIOVEDI.id());
            model.put("sessionError", "planned.error.distance");
            model.put("sessionEdit", new app.hybrx.dto.PlannedSessionForm(
                    LUNEDI.plusDays(3).toString(), "", "WALKING", "900", "50", null, null));
        });

        String sheet = AgendaPages.element(page, "id=\"allenamento-" + GIOVEDI.id() + "\"");
        assertThat(sheet.substring(0, sheet.indexOf('>'))).as("il foglio rinasce aperto, e lo script lo apre modale")
                .containsPattern("\\sopen[\\s=>]").contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"foglio\"");
        assertThat(AgendaPages.element(sheet, "role=\"alert\"")).contains("I chilometri devono stare fra 0,1 e 500.")
                .contains("data-arrive-here");
        assertThat(page.indexOf("I chilometri devono")).as("la frase una volta sola: il pannello non la ripete")
                .isEqualTo(page.lastIndexOf("I chilometri devono"));
        assertThat(field(sheet, "km-" + GIOVEDI.id())).contains("value=\"900\"");
        assertThat(field(sheet, "min-" + GIOVEDI.id())).contains("value=\"50\"");
        assertThat(sheet).containsPattern("<option value=\"WALKING\"[^>]*selected")
                .doesNotContainPattern("<option value=\"RUNNING\"[^>]*selected");

        for (String closed : new String[] {"quando-" + GIOVEDI.id(), "nota-" + GIOVEDI.id(), "allenamento-" + SABATO.id()}) {
            String other = AgendaPages.element(page, "id=\"" + closed + "\"");
            assertThat(other.substring(0, other.indexOf('>'))).as("%s resta chiuso", closed)
                    .doesNotContainPattern("\\sopen[\\s=>]").doesNotContain("data-sheet-autoopen");
        }
        assertThat(field(AgendaPages.element(page, "id=\"allenamento-" + SABATO.id() + "\""), "km-" + SABATO.id()))
                .as("l'altra seduta ha i suoi valori").contains("value=\"8\"");

        String plain = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI));
            model.put("openSession", GIOVEDI.id());
        });
        String quiet = AgendaPages.element(plain, "id=\"allenamento-" + GIOVEDI.id() + "\"");
        assertThat(quiet.substring(0, quiet.indexOf('>')))
                .as("arrivando dalla home il pannello è aperto e i fogli no: si è chiesta la seduta, non la modifica")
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
