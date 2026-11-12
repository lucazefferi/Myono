package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

/**
 * Le due frasi che {@code TheSetupTakesACommaTest} ed {@code EnterOnTheGoalsIsContinueTest} credevano di guardare
 * (verifica delle prove del taglio 10, O5 e O7).
 *
 * <p>«Scrivi un numero come 62,5» sta <b>sempre</b> nella pagina, nel {@code title} del campo: cercata sull'intera
 * pagina, la prova era verde anche senza il rifiuto. La frase va cercata nel paragrafo dell'errore sotto il campo,
 * e con un'atleta senza un peso salvato - con il 62 di Giulia nel modulo seminato «richiesto» non scatta, e
 * «Inserisci il peso» che copre la frase della forma non si vedrebbe. E il bottone predefinito degli obiettivi deve
 * poter partire: un bottone predefinito disabilitato, per la regola dell'HTML, non manda niente con Invio.
 */
class TheSetupSaysItsSentenceUnderTheFieldTest {

    /** O5: la frase della forma vince su «richiesto» ({@code requireEssentials} con {@code putIfAbsent}). */
    @Test
    @DisplayName("«abc» nel peso: sotto il campo la frase della forma, non «Inserisci il peso»")
    void theShapeSentenceIsTheFieldsError() {
        String page = OnboardingPages.render(new OnboardingPages(OnboardingPages.newcomer()).post("/welcome/body",
                "displayName", "Giulia Rossi", "birthDate", "1993-04-12", "weightKg", "abc", "heightCm", "168",
                "sex", "female"));
        String after = page.substring(page.indexOf("id=\"weightKg\""));
        assertThat(after).containsPattern("^[\\s\\S]*?<p class=\"field-error\"[^>]*>\\s*Scrivi un numero come 62,5");
        assertThat(after.substring(0, after.indexOf("</p>"))).doesNotContain("Inserisci");
    }

    /** O7: Invio fa «Avanti» (D8) solo se il primo bottone d'invio del modulo può partire. */
    @Test
    @DisplayName("il bottone predefinito degli obiettivi non è disabilitato")
    void theDefaultButtonCanGo() {
        String page = new OnboardingPages().page(OnboardingStep.GOALS);
        String first = EnterOnTheGoalsIsContinueTest.submittersOf(page, "goals-form").get(0);
        assertThat(first).doesNotContainPattern("\\sdisabled(\\s|=|>)");
    }
}
