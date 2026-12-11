package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 11/12, Davide, sulla scheda salvata: <i>«non si capisce come attivare la modifica, mettere evidente comando di modifica da
 * abilitare, se non cliccato è solo lettura»</i>. La scheda di palestra si apre in lettura, con «Modifica» sopra agli
 * esercizi; con {@code ?modifica=1} gli stessi esercizi si scrivono, e il comando dice «Fine». E nella modifica ogni
 * esercizio che lavora su un braccio o una gamba ha la sua casella «Braccio singolo» / «Gamba singola».
 */
class TheScheduleOpensToReadTest {

    @Test
    @DisplayName("aperta, la scheda si legge, con «Modifica» sopra agli esercizi")
    void itOpensToRead() {
        String page = GymPages.planPage(new GymPages.Server().reading(GymPages.forzaA()));
        String toggle = TemplatePages.element(page, "plan-edit-toggle");
        assertThat(toggle).contains("Modifica").contains("modifica=1").doesNotContain("is-on");
        assertThat(TemplatePages.element(page, "id=\"palestra\"").substring(0, 300)).contains("is-reading");
    }

    @Test
    @DisplayName("con «Modifica» gli esercizi si scrivono, il comando dice «Fine», e c'è la casella del lato singolo")
    void editingWritesAndAsksForOneSide() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        assertThat(TemplatePages.element(page, "plan-edit-toggle")).contains("Fine").contains("is-on");
        String form = TemplatePages.element(page, "id=\"palestra\"");
        assertThat(form.substring(0, 300)).contains("is-writing");
        assertThat(form).contains("data-single-limb-field").contains("name=\"exercises[0].singleLimb\"")
                .contains("name=\"_exercises[0].singleLimb\"");
    }
}
