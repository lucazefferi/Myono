package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.model.OnboardingStep;

/**
 * Ogni riga delle note è salvata o torna nella casella con il perché (taglio 10, D10 con la critica del server
 * E10, 27/09).
 *
 * <p><b>Prima</b>, se almeno una riga era tenuta, il rifiuto di un'altra - troppo lunga, il tetto delle note, il
 * modello giù - non si diceva e la riga era persa, mentre il javadoc diceva il contrario; e oltre la decima le righe
 * si scartavano in silenzio. Ora le righe non salvate tornano nella casella con la prima frase, <b>con un
 * redirect</b> (Post/Redirect/Get, come la foto): una pagina resa sul {@code POST} si ricarica rimandando tutte le
 * righe, e le dieci già salvate si sarebbero salvate e pagate una seconda volta.
 */
class EveryNoteLineIsAccountedForTest {

    @Test
    @DisplayName("tre righe buone e una troppo lunga: tre salvate, la quarta torna con la frase")
    void aRefusedLineComesBack() {
        OnboardingPages pages = new OnboardingPages();
        String tooLong = "x".repeat(600);
        when(pages.memory.addNote(any(), anyString())).thenAnswer(ask ->
                ((String) ask.getArgument(1)).length() > 500 ? "memory.error.tooLong" : null);

        MvcResult result = pages.post("/welcome/notes", "notes",
                "Spalla destra\nTurni di notte\nCeliachia\n" + tooLong);

        verify(pages.memory, times(4)).addNote(any(), anyString());
        assertThat(result.getResponse().getRedirectedUrl()).as("PRG: un redirect, non la pagina sul POST")
                .isEqualTo("/welcome/notes");
        String page = pages.page(OnboardingStep.NOTES, result.getFlashMap());
        assertThat(page).contains(tooLong).doesNotContain("Spalla destra")
                .contains("troppo lunga per una nota");
    }

    @Test
    @DisplayName("undici righe corte: dieci salvate, l'undicesima torna con la frase del tetto")
    void theEleventhComesBack() {
        OnboardingPages pages = new OnboardingPages();
        StringBuilder eleven = new StringBuilder();
        for (int i = 1; i <= 11; i++) {
            eleven.append("nota ").append(i).append('\n');
        }
        MvcResult result = pages.post("/welcome/notes", "notes", eleven.toString());

        verify(pages.memory, times(10)).addNote(any(), anyString());
        String page = pages.page(OnboardingStep.NOTES, result.getFlashMap());
        assertThat(page).contains("nota 11").doesNotContain("nota 10\n").contains("dieci righe");
    }

    /** Il tetto delle dieci note e quello dei dieci al minuto si incontrano: la decima torna, non sparisce. */
    @Test
    @DisplayName("il limite al minuto: nove passano, la decima torna con la sua frase")
    void theMinuteLimitIsSaid() {
        OnboardingPages pages = new OnboardingPages();
        AtomicInteger calls = new AtomicInteger();
        when(pages.memory.addNote(any(), anyString())).thenAnswer(ask ->
                calls.incrementAndGet() >= 10 ? "memory.error.tooFast" : null);
        StringBuilder ten = new StringBuilder();
        for (int i = 1; i <= 10; i++) {
            ten.append("riga ").append(i).append('\n');
        }
        MvcResult result = pages.post("/welcome/notes", "notes", ten.toString());

        String page = pages.page(OnboardingStep.NOTES, result.getFlashMap());
        assertThat(page).contains("riga 10").contains("Una alla volta");
    }

    @Test
    @DisplayName("tutte salvate: si va avanti")
    void allKeptGoesOn() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/notes", "notes", "Spalla destra\nTurni di notte");
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/welcome/photo");
        assertThat((Map<String, Object>) result.getFlashMap()).doesNotContainKey("notesText");
    }
}
