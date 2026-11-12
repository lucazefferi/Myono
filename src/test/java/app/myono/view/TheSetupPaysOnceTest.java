package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

/**
 * Un tocco è una richiesta, sull'ingresso (taglio 10, D9 con la critica della pagina E16, 27/09).
 *
 * <p><b>Prima</b> «Analizza» degli obiettivi e «Avanti» delle note non avevano né {@code data-waiting} né
 * {@code data-send-once}: un doppio tocco su «Analizza» pagava due letture del modello, e su «Avanti» delle note
 * ogni nota si salvava due volte (e due embedding per riga: {@code addNote} non toglie i doppioni). E su «Crea
 * account» un doppio tocco spendeva due dei tre posti della rete. Senza script resta la voce di tutta l'app, per
 * Luca (DA-FARE §23).
 */
class TheSetupPaysOnceTest {

    @Test
    @DisplayName("ogni modulo che scrive nella configurazione parte una volta")
    void everySetupFormGoesOnce() {
        OnboardingPages pages = new OnboardingPages();
        for (OnboardingStep step : OnboardingStep.values()) {
            assertEveryPostFormGoesOnce(step.id(), pages.page(step));
        }
    }

    @Test
    @DisplayName("«Crea account» parte una volta")
    void theSignUpGoesOnce() {
        assertEveryPostFormGoesOnce("register", new AuthPages().register(Map.of()));
    }

    private static void assertEveryPostFormGoesOnce(String where, String page) {
        Matcher form = Pattern.compile("<form\\b[^>]*method=\"post\"[^>]*>").matcher(TemplatePages.element(page, "<main"));
        while (form.find()) {
            assertThat(form.group()).as(where + ": " + form.group())
                    .containsAnyOf("data-send-once", "data-waiting");
        }
    }
}
