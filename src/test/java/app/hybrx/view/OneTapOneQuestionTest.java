package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import app.hybrx.service.CoachPendingActions;

/**
 * Un tocco, una domanda: le strade che pagano il modello dalla pagina della chat non partono due volte
 * (taglio 7, D4 e D5, 26/09).
 *
 * <p><b>Prima.</b> Due tocchi sulla freccia a 120 ms mandavano due POST (misurato col dito, CDP): il
 * secondo vuoto solo perché la casella era già svuotata, e corretta la perdita del testo (D1) avrebbe
 * pagato la stessa domanda due volte. La freccia non si spegneva mai. E la domanda arrivata dalla home, la
 * freccia e «Sì»/«No» erano tre moduli che htmx non metteva in fila: con la domanda della home in volo la
 * freccia ne mandava una seconda sulla stessa conversazione (critica della pagina, E13).
 *
 * <p><b>Ora.</b> Un gruppo solo: {@code hx-sync="closest main:drop"} sui tre moduli e su «Mostra i
 * messaggi precedenti», puntato su un antenato che nessuno scambio rimpiazza. In htmx 2.0.4 una richiesta
 * scartata da {@code drop} si ferma prima di {@code htmx:beforeRequest}, quindi la casella non si svuota
 * per un invio che non parte. La freccia si spegne in volo ({@code hx-disabled-elt}); «Sì» e «No» stanno in
 * una {@code fieldset} che si spegne tutta, dopo che htmx ha raccolto il valore del bottone premuto.
 */
class OneTapOneQuestionTest {

    private static final String GROUP = "closest main:drop";

    @Test
    @DisplayName("i tre moduli della chat e «messaggi precedenti» sono un gruppo solo, che scarta")
    void everyPaidPathIsOneGroup() {
        String main = page();

        assertThat(attribute(TemplatePages.element(main, "class=\"chat-form"), "hx-sync")).isEqualTo(GROUP);
        assertThat(attribute(TemplatePages.element(main, "class=\"chat-pending-send"), "hx-sync"))
                .as("la domanda arrivata dalla home").isEqualTo(GROUP);
        assertThat(attribute(TemplatePages.element(main, "class=\"chat-action-choices"), "hx-sync"))
                .as("«Sì» e «No»").isEqualTo(GROUP);
        assertThat(attribute(TemplatePages.element(main, "data-earlier=\"1\""), "hx-sync"))
                .as("«Mostra i messaggi precedenti», che rimpiazza il filo").isEqualTo(GROUP);
        assertThat(main).as("l'antenato del gruppo c'è, fuori dal filo che si scambia")
                .startsWith("<main");
    }

    @Test
    @DisplayName("la freccia si spegne mentre la domanda viaggia")
    void theSendButtonGoesOutInFlight() {
        String form = TemplatePages.element(page(), "class=\"chat-form");
        String disabled = attribute(form, "hx-disabled-elt");
        assertThat(disabled).as("hx-disabled-elt sul modulo").isNotNull();
        Matcher find = Pattern.compile("find ([.#][\\w-]+)").matcher(disabled);
        assertThat(find.find()).as("un «find» su una classe o un id: %s", disabled).isTrue();
        String selector = find.group(1);
        String send = TemplatePages.element(form, "class=\"chat-send");
        assertThat(send).as("il bottone d'invio").startsWith("<button").contains("type=\"submit\"");
        assertThat(selector.startsWith(".") ? send.contains(selector.substring(1)) : send.contains("id=\"" + selector.substring(1) + "\""))
                .as("%s trova il bottone d'invio", selector).isTrue();
    }

    @Test
    @DisplayName("«Sì» e «No» mandano una decisione chiusa, e si spengono insieme")
    void yesAndNoAreOneDecision() {
        String choices = TemplatePages.element(page(), "class=\"chat-action-choices");

        assertThat(attribute(choices, "hx-disabled-elt"))
                .as("find button spegnerebbe il primo soltanto")
                .isEqualTo("find fieldset");
        String fieldset = TemplatePages.element(choices, "<fieldset");
        assertThat(fieldset).contains("name=\"decision\"").contains("value=\"yes\"").contains("value=\"no\"");
        assertThat(choices)
                .as("il bottone non manda più la parola come una domanda qualunque")
                .doesNotContain("name=\"message\"");
    }

    /** La pagina di una conversazione con una proposta viva, la domanda della home e messaggi più vecchi. */
    static String page() {
        CoachPages.Chat chat = new CoachPages.Chat();
        UUID thread = UUID.randomUUID();
        when(chat.actionTurns.current(ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenReturn(Optional.of(mock(CoachPendingActions.Pending.class)));
        when(chat.actionTurns.answerable(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenReturn(true);
        when(chat.history.hasEarlierThan(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.anyInt()))
                .thenReturn(true);
        BodyPages.Answer answer = chat.get("/chat/" + thread,
                Map.of("pendingAsk", "Come stanno i polpacci?"));
        String main = CoachPages.render(answer);
        return main.substring(main.indexOf("<main"));
    }

    /** Il valore di un attributo sul tag d'apertura di un elemento, o null. */
    static String attribute(String element, String name) {
        String open = element.substring(0, Math.max(0, element.indexOf('>') + 1));
        Matcher value = Pattern.compile("(?<![-\\w])" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(open);
        return value.find() ? value.group(1) : null;
    }
}
