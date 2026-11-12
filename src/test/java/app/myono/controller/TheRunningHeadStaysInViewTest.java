package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * <b>Mentre l'allenamento corre, la carta in cima e' bassa, ferma, e senza «Quando si è svolto».</b>
 *
 * <p>29/09, con la carta cerchiata: <i>«togli "quando si è svolto", non ci interessa, lo so che la sto
 * facendo; condensa verticalmente la card e rendila fissa in alto così che scorrendo gli esercizi ho
 * sempre sott'occhio il timer generale e il tasto per terminare; se clicco termina deve chiedere
 * conferma»</i>. La data e la durata di un allenamento scritto dopo (S-080) non si tolgono: scendono
 * nella carta «La seduta». A seduta finita la testata e' quella di prima. Che stia ferma e alta 160
 * l'ha misurato il controllo col browser; qui il markup che lo decide.
 */
class TheRunningHeadStaysInViewTest {

    private final TrackerPages pages = new TrackerPages();

    private static String head(String page) {
        return TemplatePages.element(page, "<div class=\"card session-top");
    }

    @Test
    @DisplayName("in corso: la carta e' is-running, senza la piega della data e senza la riga «Da quando»")
    void theRunningHeadIsShort() {
        WorkoutSessionView workout = TrackerPages.perIlDisegno();
        String page = pages.with(workout).open(workout.id()).page();
        String head = head(page);

        assertThat(head).contains("session-top is-running")
                .doesNotContain("session-when")
                .doesNotContain("Da quando hai iniziato");
        assertThat(head).as("il tasto per terminare c'e', e chiede conferma")
                .contains("data-confirm=\"Sei sicuro di voler terminare questo allenamento?");
        assertThat(page.substring(page.indexOf(">La seduta</h2>")))
                .as("la data e la durata scese nella carta «La seduta»")
                .contains("class=\"session-when\"").contains("name=\"minutes\"");
    }

    @Test
    @DisplayName("finita: la testata di sempre, con la piega della data, e ferma no")
    void theFinishedHeadIsTheSame() {
        WorkoutSessionView workout = TrackerPages.finita();
        String page = pages.with(workout).open(workout.id()).page();
        String head = head(page);

        assertThat(head).doesNotContain("is-running").contains("class=\"session-when\"");
        assertThat(page.split("class=\"session-when\"", -1).length - 1).as("una volta sola").isEqualTo(1);
    }
}
