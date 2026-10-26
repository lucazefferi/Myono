package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteInjury;

/**
 * Senza script, sulle tre pagine dello storico si scrive come con lo script (taglio 8, D3).
 *
 * <p><b>Prima.</b> Riprodotto il 26/09 ({@code t8/nojs.mjs}, {@code nojs2.mjs}): il tocco su una riga e il
 * «+» non aprivano niente, perché erano {@code <button data-sheet-open>} - si leggeva, non si scriveva un
 * risultato, un infortunio o un record. Adesso ogni riga e ogni «+» è un collegamento con il suo indirizzo, e
 * il server manda aperto il foglio chiesto, uno per volta, con la X che è un collegamento alla pagina e il
 * parametro che lo script toglie dall'indirizzo aprendolo. Un valore che non è su questa pagina, o non si
 * legge, non apre niente e non è un errore.
 */
class TheStoricoOpensWithoutAScriptTest {

    private static final Pattern OPENED = Pattern.compile("<dialog[^>]*\\sopen=\"open\"[^>]*>");

    private static int opened(String page) {
        Matcher found = OPENED.matcher(page);
        int count = 0;
        while (found.find()) {
            count++;
        }
        return count;
    }

    @Test
    @DisplayName("gare: la riga e il «+» sono collegamenti, e ?risultato= apre quel foglio e nessun altro")
    void theRaces() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);
        storico.race("Mezza di Bergamo", 70);

        String closed = storico.render(storico.get("/storico/gare"));
        assertThat(opened(closed)).as("nessun foglio aperto arrivando").isZero();
        assertThat(closed).as("la riga porta al foglio di quella gara")
                .containsPattern("<a class=\"record-open\"[^>]*href=\"/storico/gare\\?risultato="
                        + verona.getId() + "&amp;p=0#race-" + verona.getId() + "\"")
                .as("e il «+» al foglio d'aggiunta")
                .containsPattern("<a class=\"manual-entry-open\" href=\"/storico/gare\\?aggiungi=true#event-sheet\"");

        String open = storico.render(storico.get("/storico/gare", "risultato", verona.getId().toString()));
        assertThat(opened(open)).as("un foglio per volta").isEqualTo(1);
        String sheet = TemplatePages.element(open, "id=\"race-" + verona.getId() + "\"");
        assertThat(sheet).contains(" open=\"open\"").contains("data-sheet-autoopen=\"1\"")
                .contains("data-sheet-autoopen-drop=\"risultato\"")
                .as("la X e' un collegamento alla pagina").containsPattern("<a class=\"orb-x\" data-sheet-close\\s+href=\"/storico/gare\\?p=0#elenco\"");

        String adding = storico.render(storico.get("/storico/gare", "aggiungi", "true"));
        assertThat(opened(adding)).isEqualTo(1);
        assertThat(TemplatePages.element(adding, "id=\"event-sheet\"")).contains(" open=\"open\"")
                .contains("data-sheet-autoopen-drop=\"aggiungi\"")
                .containsPattern("<a class=\"orb-x\" data-sheet-close\\s+href=\"/storico/gare\"");

        BodyPages.Answer strange = storico.get("/storico/gare", "risultato", "non-un-id", "p", "x");
        assertThat(strange.status()).as("un valore che non si legge non e' una risposta 400").isEqualTo(200);
        assertThat(opened(storico.render(strange))).isZero();
        assertThat(opened(storico.render(storico.get("/storico/gare",
                "risultato", java.util.UUID.randomUUID().toString())))).as("un id non di questa pagina").isZero();
    }

    @Test
    @DisplayName("infortuni: la riga e il «+» sono collegamenti, e ?infortunio= apre quel foglio")
    void theInjuries() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteInjury knee = storico.injury("Fastidio al ginocchio destro", 13, null);
        storico.injury("Soleo", 120, 60);

        String closed = storico.render(storico.get("/storico/infortuni"));
        assertThat(opened(closed)).isZero();
        assertThat(closed).containsPattern("<a class=\"record-open\"[^>]*href=\"/storico/infortuni\\?infortunio="
                        + knee.getId() + "&amp;p=0#inj-" + knee.getId() + "\"")
                .as("il «+» apre la scelta (26/10), e la scelta porta al foglio dell'infortunio")
                .containsPattern("<a class=\"manual-entry-open\" href=\"/storico/infortuni\\?scegli=true#hurt-add\"")
                .contains("href=\"/storico/infortuni?aggiungi=true#inj-add\"");

        String open = storico.render(storico.get("/storico/infortuni", "infortunio", knee.getId().toString()));
        assertThat(opened(open)).isEqualTo(1);
        assertThat(TemplatePages.element(open, "id=\"inj-" + knee.getId() + "\""))
                .contains("data-sheet-autoopen-drop=\"infortunio\"")
                .containsPattern("<a class=\"orb-x\" data-sheet-close\\s+href=\"/storico/infortuni\\?p=0#elenco\"");

        String adding = storico.render(storico.get("/storico/infortuni", "aggiungi", "true"));
        assertThat(TemplatePages.element(adding, "id=\"inj-add\"")).contains(" open=\"open\"")
                .contains("data-sheet-autoopen-drop=\"aggiungi\"");
        assertThat(storico.get("/storico/infortuni", "infortunio", "x", "p", "-1").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("record: la riga e il «+» sono collegamenti, e ?aperta=&riga= apre quel foglio")
    void theRecords() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.lifted("Panca piana", "62.5", 10);
        storico.lifted("Squat", "90", 3);

        String closed = storico.render(storico.get("/storico/record"));
        assertThat(opened(closed)).isZero();
        assertThat(closed).containsPattern("<a class=\"record-open\"[^>]*href=\"/storico/record\\?aperta=gym&amp;p=0&amp;riga=1#rec-gym-1\"")
                .containsPattern("<a class=\"manual-entry-open\" href=\"/storico/record\\?aggiungi=true#rec-add\"");

        String open = storico.render(storico.get("/storico/record", "aperta", "gym", "riga", "1"));
        assertThat(opened(open)).isEqualTo(1);
        assertThat(TemplatePages.element(open, "id=\"rec-gym-1\"")).contains(" open=\"open\"")
                .contains("data-sheet-autoopen-drop=\"riga\"");
        assertThat(opened(storico.render(storico.get("/storico/record", "aperta", "gym", "riga", "9"))))
                .as("una riga che non c'e'").isZero();
        assertThat(storico.get("/storico/record", "aperta", "gym", "riga", "zz").status()).isEqualTo(200);

        String adding = storico.render(storico.get("/storico/record", "aggiungi", "true"));
        assertThat(TemplatePages.element(adding, "id=\"rec-add\"")).contains(" open=\"open\"")
                .contains("data-sheet-autoopen-drop=\"aggiungi\"");
    }
}
