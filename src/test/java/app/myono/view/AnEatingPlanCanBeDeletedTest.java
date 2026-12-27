package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Il piano alimentare caricato si elimina (13/11). Luca, con la cattura della carta «La tua scheda»: <i>«Non è possibile
 * eliminare un piano alimentare caricato. Aggiungi l'opzione per eliminare il piano alimentare caricato, così che io possa
 * caricarne uno nuovo»</i>. Fino ad allora se ne andava solo sostituito da un altro. Eseguito sul controller vero e sulla
 * pagina resa.
 */
class AnEatingPlanCanBeDeletedTest {

    @Test
    @DisplayName("la carta del piano ha «Elimina il piano» con la conferma; senza piano no")
    void theCardOffersIt() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        String card = page.substring(page.indexOf("id=\"scheda-alimentare\""));
        card = card.substring(0, card.indexOf("</section>"));
        assertThat(card).containsPattern("<form class=\"diet-plan-delete\" action=\"/diet/plan/delete\" method=\"post\""
                + "\\s+data-confirm=\"Sei sicuro di voler eliminare il piano alimentare\\? "
                + "Va nel Cestino: per 30 giorni puoi rimetterlo\\.\"")
                .contains(">Elimina il piano</button>");

        BodyPages.Diet none = new BodyPages.Diet();
        assertThat(BodyPages.render("diet/plan", none.plan(Map.of()).model())).doesNotContain("/diet/plan/delete");
    }

    @Test
    @DisplayName("eliminare toglie il piano dell'atleta della sessione e torna a «Fotografa o carica il piano»")
    void deletingForgetsTheAthletesPlan() {
        BodyPages.Diet diet = new BodyPages.Diet();
        java.util.UUID kept = java.util.UUID.randomUUID();
        org.mockito.Mockito.when(diet.trash.throwAwayDietPlan(BodyPages.ATHLETE)).thenReturn(java.util.Optional.of(kept));
        var answer = BodyPages.perform(diet.mvc, MockMvcRequestBuilders.post("/diet/plan/delete"));

        // Dal Cestino (20/11): il piano passa da lì, e la frase con «Ripristina» la disegna il layout.
        verify(diet.trash).throwAwayDietPlan(BodyPages.ATHLETE);
        assertThat(answer.redirect()).isEqualTo("/diet/piano#piano");
        assertThat(answer.flash()).containsEntry("trashedId", kept);
        verify(diet.store, never()).replace(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }
}
