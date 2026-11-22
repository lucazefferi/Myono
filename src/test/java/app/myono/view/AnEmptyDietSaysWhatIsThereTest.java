package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La pagina senza una scheda dice cosa c'è su questa installazione (taglio 6, D5, 26/09).
 *
 * <p><b>Prima.</b> Senza la lettura delle foto (nessun fornitore configurato, come sull'app di prova) la
 * carta della scansione non si disegna, e la frase sotto diceva lo stesso «Fotografa quello che ti ha
 * dato il tuo nutrizionista con il bottone qui sopra»: un bottone che non c'era. La regola di casa
 * ({@code AnEmptyStateSaysWhatToDoTest}): una schermata vuota non nomina un'azione che non c'è.
 */
class AnEmptyDietSaysWhatIsThereTest {

    @Test
    @DisplayName("senza la lettura delle foto, la frase vuota non nomina un bottone che non c'è")
    void withoutTheScanTheEmptyPageSaysSo() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.scanner.isAvailable()).thenReturn(false);

        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        assertThat(page).doesNotContain("bottone qui sopra")
                .contains("La lettura delle foto non è disponibile su questa installazione");
    }

    @Test
    @DisplayName("con la lettura, la frase porta al comando che c'è")
    void withTheScanItPointsAtIt() {
        BodyPages.Diet diet = new BodyPages.Diet();

        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        assertThat(page).contains("Fotografa quello che ti ha dato il tuo nutrizionista")
                .doesNotContain("non è disponibile su questa installazione");
    }
}
