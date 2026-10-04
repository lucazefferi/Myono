package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.model.OnboardingStep;

/**
 * Ogni riga di «Altro che dovrei sapere?» viene letta, e oltre la decima torna nella casella con il perché.
 *
 * <p>Fino al 03/10 ogni riga diventava una nota così com'era scritta, con un tetto, un limite al minuto e il
 * ritorno nella casella delle righe rifiutate (taglio 10, D10). Deciso da Luca il 03/10: <i>«le abitudini
 * derivate da AI non devono poter essere aggiunte dallo user, ma può solo toglierle»</i> - nessuna nota scritta a
 * mano, da nessuna strada. Le righe passano dal lettore ({@code SelfReportNotes}), che tiene solo quello che
 * resterà vero fra un mese e lo scrive come nota dell'atleta, su un altro thread; qui si prova che ogni riga
 * arrivi al lettore una volta, che l'undicesima torni indietro con la frase, e che si vada avanti.
 */
class EveryNoteLineIsAccountedForTest {

    @Test
    @DisplayName("tre righe: tre letture, una per riga, e si va avanti")
    void everyLineIsRead() {
        OnboardingPages pages = new OnboardingPages();

        MvcResult result = pages.post("/welcome/notes", "notes", "Spalla destra\nTurni di notte\n\nCeliachia");

        verify(pages.selfReports).readEveryLine(any(), eq("Spalla destra"), eq("onboarding"));
        verify(pages.selfReports).readEveryLine(any(), eq("Turni di notte"), eq("onboarding"));
        verify(pages.selfReports).readEveryLine(any(), eq("Celiachia"), eq("onboarding"));
        verify(pages.selfReports, times(3)).readEveryLine(any(), anyString(), anyString());
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/welcome/photo");
        assertThat((Map<String, Object>) result.getFlashMap()).doesNotContainKey("notesText");
    }

    @Test
    @DisplayName("undici righe corte: dieci lette, l'undicesima torna con la frase del tetto")
    void theEleventhComesBack() {
        OnboardingPages pages = new OnboardingPages();
        StringBuilder eleven = new StringBuilder();
        for (int i = 1; i <= 11; i++) {
            eleven.append("nota ").append(i).append('\n');
        }

        MvcResult result = pages.post("/welcome/notes", "notes", eleven.toString());

        verify(pages.selfReports, times(10)).readEveryLine(any(), anyString(), eq("onboarding"));
        assertThat(result.getResponse().getRedirectedUrl()).as("PRG: un redirect, non la pagina sul POST")
                .isEqualTo("/welcome/notes");
        String page = pages.page(OnboardingStep.NOTES, result.getFlashMap());
        assertThat(page).contains("nota 11").doesNotContain("nota 10\n").contains("dieci righe");
    }
}
