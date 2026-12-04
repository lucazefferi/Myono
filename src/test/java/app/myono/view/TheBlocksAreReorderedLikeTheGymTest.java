package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PlanBlockView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * «Riordina» sui blocchi di una scheda degli altri sport, come sugli esercizi della palestra (Luca, 09/10: <i>«Gli
 * esercizi degli altri sport devono essere riordinati come gli esercizi palestra, tasto riordina»</i>).
 *
 * <p>Il collegamento accanto a «Blocchi», una vista di righe corte con la presa e la barra «Salva modifiche», le frecce
 * per chi non ha lo script; le carte dei blocchi non hanno piu' le frecce, come le carte degli esercizi.
 */
class TheBlocksAreReorderedLikeTheGymTest {

    private static final UUID RUN = UUID.randomUUID();

    private static TrainingPlanView intervals() {
        return new TrainingPlanView(RUN, "Ripetute 6×1000", null, List.of(), 0, SportType.RUNNING, List.of(
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WARMUP, 1, 2000, null, "6:00/km", null, null),
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 6, 1000, null, "4:38/km", 90, null),
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 600, null, null, null)));
    }

    @Test
    @DisplayName("la scheda: «Riordina» accanto a «Blocchi», e le carte senza frecce, con la X")
    void theScheduleHasReorder() {
        TrainingPlanView plan = intervals();
        String page = TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(plan, Map.of()));

        assertThat(page).contains("href=\"/plans/" + RUN + "?riordina=1#plan-read\"").contains(">Riordina<");
        String form = TemplatePages.element(page, "id=\"blocchi\"");
        assertThat(form).as("le frecce stanno in «Riordina», come per la palestra")
                .doesNotContain("value=\"up:").doesNotContain("value=\"down:")
                .as("e la X di un blocco la fa lo script, nella bozza (04/12)").contains("data-plan-create-remove-block");
    }

    @Test
    @DisplayName("«Riordina»: una riga per blocco con la presa e il nome, l'ordine in un modulo suo, le frecce senza script")
    void theReorderView() {
        TrainingPlanView plan = intervals();
        String page = TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(plan, Map.of(), "1"));

        assertThat(page).as("le carte non ci sono: si riordina e basta").doesNotContain("name=\"blocks[0].kind\"")
                .contains(">Fatto<");
        String order = TemplatePages.element(page, "class=\"card plan-order-card\"");
        assertThat(order).as("il nome sopra, la misura nella riga piccola, come «3 serie» della palestra")
                .contains("plan-grip").contains(">Riscaldamento<").contains(">2 km<").contains(">Ripetute<")
                .contains(">6 × 1000 m<").contains(">Defaticamento<").contains(">10:00<");
        for (PlanBlockView block : plan.blocks()) {
            assertThat(order).contains("name=\"ids\" form=\"plan-blocks-order\" value=\"" + block.id() + "\"");
        }
        assertThat(order).contains("action=\"/plans/" + RUN + "/blocks/" + plan.blocks().get(1).id() + "/move\"");
        assertThat(page).contains("id=\"plan-blocks-order\"").contains("action=\"/plans/" + RUN + "/blocks/order\"");
        assertThat(TemplatePages.element(page, "id=\"blocchi\"")).as("un <form> dentro a un <form> il browser lo butta")
                .doesNotContain("plan-order-card");
        assertThat(page).as("la barra di «Riordina»").contains("form=\"plan-blocks-order\"");
    }

    @Test
    @DisplayName("il salva di «Riordina» e le frecce chiamano il servizio, e tornano a «Riordina»")
    void theOrderIsSaved() {
        GymPages.Server server = new GymPages.Server();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String saved = server.controller.orderBlocks(RUN, List.of(second.toString(), "non-un-id", first.toString()),
                new RedirectAttributesModelMap());
        verify(server.plans).orderBlocks(GymPages.ATHLETE, RUN, List.of(second, first));
        assertThat(saved).isEqualTo("redirect:/plans/" + RUN + "?riordina=1#plan-read");

        String moved = server.controller.moveBlock(RUN, second, "up");
        verify(server.plans).moveBlock(GymPages.ATHLETE, RUN, second, true);
        assertThat(moved).isEqualTo("redirect:/plans/" + RUN + "?riordina=1#order-" + second);
    }

    @Test
    @DisplayName("l'ordine nuovo rinumera i blocchi; un id che non e' della scheda non conta, chi manca resta dopo")
    void theScheduleTakesTheOrder() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Ripetute", SportType.RUNNING);
        UUID warm = plan.addBlock(UUID.randomUUID(), Kind.WARMUP).getId();
        UUID work = plan.addBlock(UUID.randomUUID(), Kind.WORK).getId();
        UUID cool = plan.addBlock(UUID.randomUUID(), Kind.COOLDOWN).getId();

        plan.reorderBlocks(List.of(cool, UUID.randomUUID(), warm));

        assertThat(plan.getBlocks()).extracting(block -> block.getId()).containsExactly(cool, warm, work);
        assertThat(plan.getBlocks()).extracting(block -> (int) block.getPosition()).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("il nome e la misura di un blocco, una regola sola per la scheda e per il tracker")
    void oneNameForABlock() {
        assertThat(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 50, null, null, null, HyroxStation.SLED_PUSH)
                .titleKey(SportType.HYROX)).isEqualTo("programme.station." + HyroxStation.SLED_PUSH.messageSuffix());
        assertThat(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 1000, null, null, null, null)
                .titleKey(SportType.HYROX)).isEqualTo("sport.running");
        assertThat(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 6, 1000, null, null, null, null)
                .measure()).isEqualTo("6 × 1000 m");
        assertThat(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 2500, null, null, null, null)
                .measure()).isEqualTo("2,5 km");
    }
}
