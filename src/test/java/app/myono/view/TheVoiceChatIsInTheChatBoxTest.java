package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatMessageView;
import app.myono.dto.ChatReply;
import app.myono.model.PlanInForce;
import app.myono.security.AdminAccounts;
import app.myono.service.TestPlans;
import app.myono.service.VoiceChat;

/**
 * <b>La chat vocale sta nella casella della chat, e la pagina dice allo script tutto quello che lo script legge</b>
 * (25/11, in prova).
 *
 * <p>Luca: <i>«per ora disponibile solo in chat [...] quando parli devi vedere domanda e risposta in chat»</i>. Quindi un
 * bottone accanto alla macchina fotografica e una barra al posto della casella, con la conversazione sopra; il turno a
 * voce torna nel filo di sempre, con due attributi in più che dicono al telefono cosa leggere e cosa fare dopo.
 *
 * <p>La pagina è quella vera, resa dal controller vero. E il legame con lo script si guarda sui due lati
 * ({@code src/test/CLAUDE.md}): ogni stato che lo script mostra ha la sua frase sulla barra, ogni gancio che cerca c'è.
 */
class TheVoiceChatIsInTheChatBoxTest {

    private static VoiceChat openTo(PlanInForce plan) {
        return new VoiceChat(TestPlans.on(plan), AdminAccounts.none(), "plans");
    }

    private static String chatPage(CoachPages.Chat chat) {
        return CoachPages.render(chat.get("/chat", Map.of()));
    }

    /** Il tag d'apertura dell'elemento che porta {@code marker}, attributi compresi. */
    private static String openingTag(String page, String marker) {
        int at = page.indexOf(marker);
        assertThat(at).as("la pagina ha %s", marker).isPositive();
        return page.substring(page.lastIndexOf('<', at), page.indexOf('>', at) + 1);
    }

    /** Il modulo del microfono della chat in app.js, senza commenti: la chat vocale sta lì dentro. */
    private static String script() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("const recognition = new SpeechRecognition();");
        assertThat(from).as("il modulo del microfono della chat").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    @Test
    @DisplayName("chi non la vede non ha niente nella pagina: né il bottone, né la barra, né il segno voice")
    void closedThereIsNothing() {
        String page = chatPage(new CoachPages.Chat());

        assertThat(page).contains("id=\"chat-input\"")
                .doesNotContain("data-voice-").doesNotContain("name=\"voice\"");
    }

    @Test
    @DisplayName("chi la può fare ha il bottone, nascosto finché lo script non sa che il telefono parla, e il segno voice spento")
    void whoCanHasTheButtonAndTheBar() {
        String page = chatPage(new CoachPages.Chat().voice(openTo(PlanInForce.PRO)));

        String start = TemplatePages.element(page, "data-voice-start");
        assertThat(start).contains("type=\"button\"").contains(" hidden").contains("aria-label=\"Chat vocale\"");
        assertThat(openingTag(page, "data-voice-flag"))
                .as("spento: un messaggio scritto non lo porta mai").contains("name=\"voice\"").contains("value=\"1\"")
                .contains("disabled");
        String bar = TemplatePages.element(page, "data-voice-bar");
        assertThat(bar).contains(" hidden").contains(">Termina<").contains("data-voice-status").contains("data-voice-heard");
        assertThat(TemplatePages.element(bar, "data-voice-talk")).contains(" hidden").contains("type=\"button\"");
        assertThat(page.indexOf("data-voice-start"))
                .as("dentro al modulo della chat, fra la macchina fotografica e il microfono (21/12: «Microfono a dx poi chat "
                        + "live e poi foto»)")
                .isGreaterThan(page.indexOf("class=\"chat-clip")).isLessThan(page.indexOf("class=\"chat-mic\""));
    }

    @Test
    @DisplayName("chi la vede ma ha il Gratuito legge la frase del piano con «Vedi i piani», e non ha il bottone")
    void theFreePlanReadsTheSentence() {
        String page = chatPage(new CoachPages.Chat().voice(openTo(PlanInForce.FREE)));

        assertThat(page).doesNotContain("data-voice-start").doesNotContain("name=\"voice\"")
                .contains("La chat vocale con il coach è nel piano Pro.").contains("href=\"/abbonamento\"");
    }

    @Test
    @DisplayName("ogni stato e ogni chiusura che lo script mostra ha la sua frase sulla barra, e ogni gancio che cerca c'è")
    void theBarSaysWhatTheScriptReads() throws IOException {
        String page = chatPage(new CoachPages.Chat().voice(openTo(PlanInForce.PRO)));
        String bar = TemplatePages.element(page, "data-voice-bar");
        String script = script();

        Set<String> states = new TreeSet<>();
        Matcher state = Pattern.compile("setVoiceState\\('([a-z]+)'\\)").matcher(script);
        while (state.find()) {
            states.add(state.group(1));
        }
        assertThat(states).as("gli stati che lo script mostra")
                .containsExactly("listening", "speaking", "tap", "thinking", "waiting");
        for (String name : states) {
            assertThat(bar).as("la frase di «%s»", name).containsPattern("data-" + name + "=\"[^\"]{3,}\"");
        }
        Matcher ended = Pattern.compile("closeVoiceChat\\('ended([A-Z][a-z]+)'\\)").matcher(script);
        Set<String> endings = new TreeSet<>();
        while (ended.find()) {
            endings.add(ended.group(1).toLowerCase());
        }
        assertThat(endings).as("le chiusure che lo script dice").containsExactly("failed", "long", "silence");
        for (String name : endings) {
            assertThat(bar).as("la frase di «%s»", name).containsPattern("data-ended-" + name + "=\"[^\"]{3,}\"");
        }
        for (String hook : List.of("data-voice-bar", "data-voice-start", "data-voice-end", "data-voice-talk",
                "data-voice-flag", "data-voice-status", "data-voice-heard")) {
            assertThat(script).as("lo script cerca %s", hook).contains("[" + hook + "]");
            assertThat(page).as("la pagina ha %s", hook).contains(hook);
        }
    }

    @Test
    @DisplayName("il filo che risponde a un turno a voce dice cosa leggere e cosa fare dopo; quello di un messaggio scritto no")
    void theThreadSaysWhatToReadAloud() throws IOException {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat().voice(openTo(PlanInForce.PRO)).answering(ChatReply.answered(thread));
        when(chat.chat.ask(any(), any(), any(), any(), any(), anyBoolean(), any(), eq(true)))
                .thenReturn(ChatReply.answered(thread));
        when(chat.history.messagesOf(any(), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "Come sto andando?", Instant.parse("2026-11-25T09:00:00Z"), List.of(), null, null),
                new ChatMessageView(true, "<p>Bene: tre sedute <strong>su tre</strong>.</p>",
                        Instant.parse("2026-11-25T09:00:10Z"), List.of(), null, null)));

        String spoken = CoachPages.render(chat.send(true, null, "message", "Come sto andando?", "voice", "1"));
        assertThat(openingTag(spoken, "id=\"thread\""))
                .contains("data-spoken=\"Bene: tre sedute su tre.\"").contains("data-voice-next=\"listen\"");

        String typed = CoachPages.render(chat.send(true, null, "message", "Come sto andando?"));
        assertThat(typed).doesNotContain("data-spoken").doesNotContain("data-voice-next");

        // E le tre parole che il server scrive sono quelle che lo script conosce: le altre due hanno un ramo, «listen» è il resto.
        String after = ScriptSource.function(script(), "afterTheReply");
        assertThat(after).contains("next === 'end'").contains("next === 'wait'");
        assertThat(script()).contains("threadEl.dataset.voiceNext").contains("threadEl.dataset.spoken");
    }
}
