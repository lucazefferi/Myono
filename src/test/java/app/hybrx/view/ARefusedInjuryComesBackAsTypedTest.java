package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.InjuryTyped;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.AthleteInjury;

/**
 * Un infortunio respinto torna nel suo foglio, con la frase e quello che si era scritto (taglio 8, D5 e D6).
 *
 * <p><b>Prima.</b> Un nome di soli spazi, che il campo {@code required} lascia partire, tornava sulla pagina
 * senza una parola (riprodotto il 26/09, R5); con dieci aperti la frase stava in cima alla pagina, il foglio
 * chiuso e i campi vuoti. «Segna risolto» con un giorno prima dell'inizio non diceva niente (R6), e su un
 * infortunio guarito lo <i>riapriva</i> in silenzio: {@code AthleteInjury.resolvedOn} scrive {@code null} a
 * un giorno prima dell'inizio, e il coach tornava a tenerne conto.
 */
class ARefusedInjuryComesBackAsTypedTest {

    @Test
    @DisplayName("un nome di soli spazi: il foglio d'aggiunta aperto, la frase, il giorno e la nota com'erano")
    void aBlankNameIsSaid() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer sent = storico.post("/storico/infortuni", "name", "   ",
                "startedOn", "2026-09-13", "note", "fa male in discesa");

        verify(storico.injuryRows, never()).save(any());
        assertThat(sent.redirect()).isEqualTo("/storico/infortuni?aggiungi=true#inj-add");
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"inj-add\"");
        assertThat(sheet).contains(" open=\"open\"").contains("Servono il nome e il giorno")
                .contains("value=\"2026-09-13\"").contains("fa male in discesa");
    }

    @Test
    @DisplayName("l'undicesimo aperto: la frase dentro al foglio, e quello che si era scritto, tagliato")
    void theEleventhIsSaidInItsSheet() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        for (int i = 0; i < 10; i++) {
            storico.injury("Aperto " + i, 20 + i, null);
        }

        BodyPages.Answer sent = storico.post("/storico/infortuni", "name", "Ginocchio destro",
                "startedOn", "2026-09-20", "note", "n".repeat(200_000));

        verify(storico.injuryRows, never()).save(any());
        InjuryTyped typed = (InjuryTyped) sent.flash().get("injuryTyped");
        assertThat(typed.note()).as("la sessione non porta i 200.000 caratteri arrivati")
                .hasSize(TextLimits.INJURY_NOTE);
        String page = storico.render(storico.follow(sent));
        assertThat(TemplatePages.element(page, "id=\"inj-add\"")).contains(" open=\"open\"")
                .contains("Hai già dieci infortuni aperti").contains("value=\"Ginocchio destro\"");
    }

    @Test
    @DisplayName("«No, è ancora aperto» con dieci aperti: il foglio di quell'infortunio, con la frase")
    void reopeningWithTenOpenIsSaidInItsSheet() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        for (int i = 0; i < 10; i++) {
            storico.injury("Aperto " + i, 20 + i, null);
        }
        AthleteInjury healed = storico.injury("Spalla", 120, 60);

        BodyPages.Answer sent = storico.post("/storico/infortuni/" + healed.getId() + "/resolved",
                "resolvedOn", healed.getResolvedOn().toString(), "p", "1");

        assertThat(healed.isResolved()).isTrue();
        assertThat(sent.redirect()).isEqualTo("/storico/infortuni?infortunio=" + healed.getId()
                + "&p=1#inj-" + healed.getId());
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"inj-" + healed.getId() + "\"");
        assertThat(sheet).contains(" open=\"open\"").contains("Hai già dieci infortuni aperti");
    }

    @Test
    @DisplayName("guarito prima di quando è cominciato: rifiutato, e un guarito non si riapre in silenzio")
    void healingBeforeTheStartIsSaid() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteInjury healed = storico.injury("Soleo destro", 60, 20);
        java.time.LocalDate before = healed.getStartedOn().minusDays(5);

        BodyPages.Answer sent = storico.post("/storico/infortuni/" + healed.getId() + "/resolved",
                "resolved", "on", "resolvedOn", before.toString(), "p", "0");

        assertThat(healed.getResolvedOn()).as("non riaperto").isEqualTo(HistoryPages.TODAY.minusDays(20));
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"inj-" + healed.getId() + "\"");
        assertThat(sheet).contains(" open=\"open\"").contains("non può venire prima di quando è cominciato")
                .contains("value=\"" + before + "\"")
                .as("e il campo lo dice prima di partire").contains("min=\"" + healed.getStartedOn() + "\"");
    }

    @Test
    @DisplayName("segnato guarito, tolto: si torna alla pagina dell'elenco da cui si è partiti (E5)")
    void aChangeComesBackToItsPage() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteInjury knee = storico.injury("Ginocchio", 13, null);

        assertThat(storico.post("/storico/infortuni/" + knee.getId() + "/resolved",
                "resolved", "on", "resolvedOn", "", "p", "2").redirect())
                .isEqualTo("/storico/infortuni?p=2#elenco");
        assertThat(knee.getResolvedOn()).as("senza un giorno, oggi dell'atleta").isEqualTo(HistoryPages.TODAY);
        assertThat(storico.post("/storico/infortuni/" + knee.getId() + "/delete", "p", "2").redirect())
                .isEqualTo("/storico/infortuni?p=2#elenco");
    }

    /**
     * <b>«No, è ancora aperto» parte anche con un giorno sbagliato nel campo</b> (verifica del codice del taglio 8,
     * 27/09, mutazione M16): riaprirlo non guarda il giorno, e il campo ha un {@code min} - l'inizio. Senza
     * {@code formnovalidate} il browser fermava il modulo e non diceva niente, perché il bottone non è un
     * {@code data-sheet-save} (critica al piano, R1). Togliendolo nessuna prova andava rossa.
     */
    @Test
    @DisplayName("«No, è ancora aperto» non si ferma sulla validazione del giorno")
    void reopeningSkipsTheDaysCheck() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteInjury healed = storico.injury("Soleo destro", 60, 20);
        String sheet = TemplatePages.element(storico.render(storico.get("/storico/infortuni")),
                "id=\"inj-" + healed.getId() + "\"");

        java.util.regex.Matcher button = java.util.regex.Pattern.compile("<button\\b[^>]*>").matcher(sheet);
        int reopen = 0;
        while (button.find()) {
            if (!button.group().contains("name=\"resolved\"")) {
                assertThat(button.group()).as("il bottone che lo riapre").containsPattern("\\sformnovalidate[\\s>=]");
                reopen++;
            }
        }
        assertThat(reopen).as("su un guarito c'e' «No, è ancora aperto»").isEqualTo(1);
        assertThat(sheet).as("e il giorno ha il suo limite, che fermerebbe l'altro").contains("min=\"");
    }
}
