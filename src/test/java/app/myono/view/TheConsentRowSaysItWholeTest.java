package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La riga piccola di un consenso va a capo, non si taglia (25/10, Luca: <i>«Non mi permette di attaccare gli switch
 * perché?»</i>): «NON CONCESSO: SI DÀ DA SINCRONIZ…» era la risposta, tagliata a meta'. Chiesto alla cascata, con la
 * catena vera della pagina «I tuoi consensi»; l'interruttore che apre il pop-up del consenso e' in
 * {@code TheConsentsPageTest.aNeverGivenSwitchAsksForTheConsent}.
 */
class TheConsentRowSaysItWholeTest {

    @Test
    @DisplayName("la riga piccola di un consenso va a capo")
    void theSubLineWraps() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> sub = Cascade.chain("html", "body", "main.app-shell.consents-page", "section#consensi-telefono",
                "div.card.profile-rows", "ul.record-list", "li.record-tile.body-row.consent-row", "div.record-open",
                "span.record-head", "span.record-sub");
        assertThat(css.winner(sub, "white-space", Cascade.Context.PHONE).value()).isEqualTo("normal");
        assertThat(css.winner(sub, "text-overflow", Cascade.Context.PHONE).value()).isEqualTo("clip");
    }
}
