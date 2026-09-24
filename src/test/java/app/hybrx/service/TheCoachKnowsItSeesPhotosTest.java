package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * Il coach della chat sa che può ricevere foto, e la foto mandata senza testo gli dice cosa fare.
 *
 * <p><b>Il report, 24/09 alle 23:13</b> (Luca, con lo screenshot): una foto mandata dalla chat
 * senza scrivere niente, e due volte la risposta <i>«Non posso visualizzare o analizzare
 * immagini»</i>. La foto al modello arrivava, e lui la vedeva: la seconda risposta parla di
 * «questo pasto». Ma nelle sue istruzioni nessuna riga diceva che in chat possono arrivare foto, e
 * al posto del testo vuoto il server scriveva solo «Guarda questa foto.». Con così poco, il modello
 * ripiegava sulla frase di rito, e poi la ripeteva perché la trovava nella conversazione.
 */
class TheCoachKnowsItSeesPhotosTest {

    @Test
    @DisplayName("le istruzioni della chat dicono che le foto arrivano, e che non si dice di non vederle")
    void theChatPromptSaysPhotosArrive() {
        String system = new CoachPrompt().systemPrompt(null);

        assertThat(system).contains("PHOTOS")
                .contains("You can see them")
                .contains("Never say you cannot see or analyse images");
    }

    @Test
    @DisplayName("la foto senza testo chiede qualcosa, in tutte e due le lingue")
    void aPhotoAloneAsksForSomething() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        assertThat(messages.getMessage("chat.photo.sent", null, Locale.ITALIAN))
                .isEqualTo("Guarda questa foto e dimmi cosa ne pensi.");
        assertThat(messages.getMessage("chat.photo.sent", null, Locale.ENGLISH))
                .isEqualTo("Look at this photo and tell me what you think.");
    }
}
