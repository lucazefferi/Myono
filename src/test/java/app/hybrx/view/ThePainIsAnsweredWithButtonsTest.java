package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.service.CoachPendingActions;

/**
 * Le risposte a un dolore (05/10) sono bottoni del server, come Sì e No: le undici di «quanto fa male?» e le due
 * strade di un dolore forte. Sul mock Luca le ha volute <i>«tutte uguali»</i>, e ognuna prende il dito.
 */
class ThePainIsAnsweredWithButtonsTest {

    private static final Pattern DECISION = Pattern.compile("name=\"decision\" value=\"([^\"]+)\"");

    private static List<String> decisionsUnder(String type) {
        return decisionsUnder(type, true);
    }

    /** @param askedLast se l'ultima cosa che il coach ha detto è la proposta ({@code CoachActionTurns.answerable}) */
    private static List<String> decisionsUnder(String type, boolean askedLast) {
        CoachPages.Chat chat = new CoachPages.Chat();
        UUID thread = UUID.randomUUID();
        when(chat.history.mostRecentConversationId(any())).thenReturn(Optional.of(thread));
        when(chat.actionTurns.current(any(), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending(type, "polpaccio: quanto?", Instant.now())));
        when(chat.actionTurns.answerable(any(), any(), any())).thenReturn(askedLast);
        String page = CoachPages.render(chat.get("/chat", Map.of()));
        Matcher values = DECISION.matcher(page);
        List<String> found = new java.util.ArrayList<>();
        while (values.find()) {
            found.add(values.group(1));
        }
        return found;
    }

    @Test
    @DisplayName("sotto «quanto fa male?»: da 1 a 10, e «È passato» che è lo 0; né Sì né No")
    void theQuestionHasElevenAnswers() {
        assertThat(decisionsUnder("PAIN_RATE"))
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "0");
    }

    @Test
    @DisplayName("i gradini non mostrano numeri: solo il colore e le fasce sotto; il numero resta nel valore e per chi legge")
    void theStepsShowNoNumbers() {
        // Luca, 03/11: «Il trailer dei dolori togli i numeri ovunque e lascia solo i livelli colorati e la scritta sotto».
        CoachPages.Chat chat = new CoachPages.Chat();
        UUID thread = UUID.randomUUID();
        when(chat.history.mostRecentConversationId(any())).thenReturn(Optional.of(thread));
        when(chat.actionTurns.current(any(), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending("PAIN_RATE", "polpaccio: quanto?", Instant.now())));
        when(chat.actionTurns.answerable(any(), any(), any())).thenReturn(true);
        String page = CoachPages.render(chat.get("/chat", Map.of()));
        Matcher step = Pattern.compile("<button[^>]*class=\"pain-step pain-step-(\\d+)\"[^>]*>([^<]*)</button>").matcher(page);
        int seen = 0;
        while (step.find()) {
            seen++;
            assertThat(step.group(2).strip()).as("il gradino %s non scrive il suo numero", step.group(1)).isEmpty();
            assertThat(step.group(0)).as("ma lo dice a chi legge con lo schermo").contains("aria-label=\"");
        }
        assertThat(seen).isEqualTo(10);
        assertThat(page).contains("class=\"pain-mild\"").contains("class=\"pain-severe\"");
    }

    @Test
    @DisplayName("sotto un dolore forte: «Toglile», «Riducile», «No»")
    void aStrongPainHasTwoWaysAndNo() {
        assertThat(decisionsUnder("PAIN_CHOICE")).containsExactly("drop", "reduce", "no");
    }

    /** Luca, 10/10: «se ha un dubbio deve chiedere se associarlo a un allenamento già presente o crearne uno nuovo». */
    @Test
    @DisplayName("sotto il dubbio di un allenamento da una foto: «Aggiungili a quello», «È un altro allenamento», «No»")
    void aWorkoutFromAPhotoInDoubtHasTwoWaysAndNo() {
        assertThat(decisionsUnder("WORKOUT_PHOTO_CHOICE")).containsExactly("attach", "new", "no");
        assertThat(decisionsUnder("WORKOUT_PHOTO")).containsExactly("yes", "no");
    }

    @Test
    @DisplayName("sotto ogni altra proposta, Sì e No come prima")
    void everyOtherProposalKeepsYesAndNo() {
        assertThat(decisionsUnder("WEEK_REARRANGE")).containsExactly("yes", "no");
    }

    /**
     * Luca, 13/10: sotto «Vuoi che lasciamo la seduta com'è, senza sostituirla?», una domanda del modello scritta dopo la
     * proposta, «No» annullava la proposta. I bottoni stanno sotto la domanda della proposta e basta: dopo un'altra
     * risposta del coach non ci sono, e un sì o un no scritto fa ripetere la proposta (CoachActionTurns).
     */
    @Test
    @DisplayName("dopo un'altra risposta del coach, niente bottoni: risponderebbero a lei")
    void noButtonsUnderAnotherAnswer() {
        assertThat(decisionsUnder("WEEK_REARRANGE", false)).isEmpty();
        assertThat(decisionsUnder("PAIN_RATE", false)).isEmpty();
    }

    /**
     * Dal 06/10 la barra a gradini al posto delle pillole (Luca: «non mi fanno impazzire le pillole dei numeri»): dieci
     * colonne su una riga, gradini alti 54, la tinta della loro fascia che vince sulla trama dei bottoni della casa - nel
     * mock la perdeva, e i gradini uscivano tutti blu - e «È passato» a tutta larghezza.
     */
    @Test
    @DisplayName("la barra: dieci gradini su una riga, alti almeno 44, con la tinta della fascia; «È passato» alto 44")
    void theBarTakesAFingerAndShowsTheBands() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> rating = Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page",
                "div#thread", "form.chat-action-choices.pain-choices", "fieldset.pain-rating");
        List<Cascade.El> bar = new java.util.ArrayList<>(rating);
        bar.addAll(Cascade.chain("div.pain-bar"));
        List<Cascade.El> mild = new java.util.ArrayList<>(bar);
        mild.addAll(Cascade.chain("button.pain-step.pain-step-1"));
        List<Cascade.El> severe = new java.util.ArrayList<>(bar);
        severe.addAll(Cascade.chain("button.pain-step.pain-step-10"));
        List<Cascade.El> gone = new java.util.ArrayList<>(rating);
        gone.addAll(Cascade.chain("button.btn.btn-secondary.btn-small.pain-gone"));
        for (Cascade.Context context : new Cascade.Context[] {Cascade.Context.PHONE,
                Cascade.Context.PHONE_WITHOUT_SCRIPT}) {
            assertThat(css.winner(rating, "display", context).value()).as("un blocco, non la fila dei Sì e No")
                    .isEqualTo("block");
            assertThat(css.winner(bar, "grid-template-columns", context).value())
                    .isEqualTo("repeat(10, minmax(0, 1fr))");
            assertThat(Cascade.px(css.winner(mild, "height", context))).isGreaterThanOrEqualTo(44);
            // Dall'08/11 i colori della tavolozza, dal più chiaro al più scuro, come «Quanto hai spinto?» (Luca: «voglio che
            // anche la barra dei dolori prenda i colori della palette come qua»): dal secondo colore all'accento.
            assertThat(css.winner(mild, "background-color", context).value()).contains("var(--accent-2)")
                    .doesNotContain("var(--ok)");
            assertThat(css.winner(severe, "background-color", context).value()).isEqualTo("var(--accent)");
            assertThat(css.winner(mild, "background-image", context).value()).isEqualTo("none");
            assertThat(Cascade.px(css.winner(gone, "min-height", context))).isGreaterThanOrEqualTo(44);
            assertThat(css.winner(gone, "width", context).value()).isEqualTo("100%");
        }
    }
}
