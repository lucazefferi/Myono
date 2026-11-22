package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una riga di elenco che è un collegamento non si sottolinea, nemmeno sotto il dito (22/11, la cattura di produzione di
 * «Utenti» di Luca: la quinta riga, nome, cifre e piano, sottolineata come un collegamento di testo). La causa era
 * {@code a:hover { text-decoration: underline }}, che vale per ogni collegamento, e su iPhone il {@code :hover} resta sulla
 * riga toccata anche dopo aver chiuso il suo foglio. Si chiede alla cascata, con il dito appoggiato, per la riga di
 * «Utenti» e per quella del profilo.
 */
class ARowIsNotUnderlinedTest {

    @Test
    @DisplayName("la riga che apre un foglio non si sottolinea al passaggio del dito")
    void aRowIsNotALinkOfText() throws IOException {
        Cascade sheet = Cascade.app();
        Cascade.Context finger = new Cascade.Context(360, true, true);
        for (String page : List.of("main.app-shell.admin-users", "main.app-shell")) {
            List<Cascade.El> row = Cascade.chain("body", page, "div.card.profile-rows", "ul.record-list",
                    "li.record-tile.body-row", "a.record-open");
            Cascade.Winner decoration = sheet.winner(row, "text-decoration", finger);
            assertThat(decoration).as("su %s", page).isNotNull();
            assertThat(decoration.value()).as("su %s: vinceva %s", page, decoration.selector()).isEqualTo("none");
        }
    }
}
