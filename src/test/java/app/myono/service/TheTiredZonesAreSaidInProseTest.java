package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.BodyArea;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

/**
 * Le zone stanche a parole (DA-FARE §118, 02/12). Sul telefono di Luca, sotto lo squat del test di forza: «Le zone che hai
 * allenato ieri (colloe polso: palestra (curl alla panca scott, curl su panca inclinata)) sono ancora stanche» - la «e» senza lo
 * spazio davanti (`morning.zones.and= e `: il lettore dei file dei messaggi toglie gli spazi in testa al valore) e le parentesi
 * una dentro l'altra.
 */
class TheTiredZonesAreSaidInProseTest {

    private static final ReloadableResourceBundleMessageSource MESSAGES = messages();

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Test
    @DisplayName("due zone si uniscono con « e », con lo spazio davanti: «collo e polso», mai «colloe polso»")
    void twoZonesAreJoinedWithSpaces() {
        assertThat(RecentlyTrained.zonesInWords(Set.of(BodyArea.NECK, BodyArea.WRIST), MESSAGES, Locale.ITALIAN))
                .isEqualTo("collo e polso");
        assertThat(RecentlyTrained.zonesInWords(Set.of(BodyArea.NECK, BodyArea.WRIST), MESSAGES, Locale.ENGLISH))
                .isEqualTo("neck and wrist");
    }
}
