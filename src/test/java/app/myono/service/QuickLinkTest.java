package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.myono.model.AppSection;
import app.myono.model.ChatMessage;

/**
 * The shortcuts the coach offers under a reply.
 *
 * <p>Asked for by Davide: "se ad esempio gli dice 'ho in programma una gara a ottobre' deve scrivere
 * la nota e proporgli collegamenti rapidi alle sezioni correlate", and "'voglio perdere 4kg' deve
 * rispondere e mettere due link rapidi alla sezione obiettivi e scheda alimentare".
 *
 * <p>What is guarded here is mostly the boundary rather than the feature. The model chooses which
 * screens to offer, and its output is untrusted text that has the athlete's own words mixed into it
 * (spec §7.8, ADR-10) — so the one thing that must never be true is that something the model wrote
 * can end up as a destination on the page. It names constants; the paths are ours.
 */
class QuickLinkTest {

    private static final Path THREAD =
            Path.of("src/main/resources/templates/fragments/chat-messages.html");
    private static final Path PROMPT =
            Path.of("src/main/java/app/myono/service/CoachPrompt.java");
    private static final Path STYLES =
            Path.of("src/main/resources/static/css/app.css");
    private static final Path ENGLISH =
            Path.of("src/main/resources/messages.properties");
    private static final Path ITALIAN =
            Path.of("src/main/resources/messages_it.properties");

    private final CoachTools tools = new CoachTools(null, null, null, null, null);

    @Test
    @DisplayName("a section name is a constant, and anything else is not a section")
    void onlyTheConstantsAreSections() {
        assertThat(AppSection.named("GOALS")).contains(AppSection.GOALS);
        assertThat(AppSection.named(" diet ")).as("sloppy case and spacing are the model, not a "
                + "different request").contains(AppSection.DIET);

        // The whole point of the enum: none of these is expressible as a destination.
        assertThat(AppSection.named("https://example.invalid")).isEmpty();
        assertThat(AppSection.named("/admin")).isEmpty();
        assertThat(AppSection.named("javascript:alert(1)")).isEmpty();
        assertThat(AppSection.named("")).isEmpty();
        assertThat(AppSection.named(null)).isEmpty();

        assertThat(AppSection.GOALS.path()).isEqualTo("/goals");
        assertThat(AppSection.DIET.path()).isEqualTo("/diet");
        assertThat(AppSection.CHECK_IN.path()).isEqualTo("/check-up");
    }

    @Test
    @DisplayName("the tool keeps what it recognises, in order, and at most three")
    void theToolFiltersWhatTheModelAsksFor() {
        List<String> collected = new ArrayList<>();
        ToolContext context = new ToolContext(Map.of(CoachTools.SECTIONS_KEY, collected));

        Object result = tools.suggestSections(
                List.of("GOALS", "inventata", "DIET", "GOALS", "WEIGHT", "HISTORY"), context);

        // Un nome che non esiste sparisce, un doppione non conta due volte, e oltre il terzo si
        // taglia: una risposta che finisce con sei bottoni e' il menu che questi devono evitare.
        assertThat(collected).containsExactly("GOALS", "DIET", "WEIGHT");
        assertThat(result.toString()).contains("GOALS").doesNotContain("inventata");
    }

    @Test
    @DisplayName("the last call wins, and a surface with no thread simply ignores it")
    void theToolIsSafeToCallTwiceOrWithoutACollector() {
        List<String> collected = new ArrayList<>();
        ToolContext context = new ToolContext(Map.of(CoachTools.SECTIONS_KEY, collected));

        tools.suggestSections(List.of("HISTORY"), context);
        tools.suggestSections(List.of("GOALS", "DIET"), context);
        assertThat(collected)
                .as("a model that changes its mind mid-answer gets what it decided last")
                .containsExactly("GOALS", "DIET");

        // Le schede della home e il coach della palestra riusano gli stessi strumenti senza un filo
        // sotto cui disegnare niente: la chiamata non deve esplodere, deve solo non fare nulla.
        ToolContext senzaLista = new ToolContext(Map.of(CoachTools.USER_ID_KEY, UUID.randomUUID()));
        assertThat(tools.suggestSections(List.of("GOALS"), senzaLista)).isNotNull();
    }

    @Test
    @DisplayName("what is stored on the reply is names, and reading it back drops the unknown ones")
    void theMessageStoresNamesAndForgivesOldOnes() {
        ChatMessage reply = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.ASSISTANT, "Quattro chili sono un trimestre, non un mese.");

        assertThat(reply.offeredSections()).as("nothing offered by default").isEmpty();

        reply.offerSections(List.of(AppSection.GOALS, AppSection.DIET));
        assertThat(reply.offeredSections()).containsExactly(AppSection.GOALS, AppSection.DIET);

        reply.offerSections(List.of());
        assertThat(reply.offeredSections()).isEmpty();
    }

    @Test
    @DisplayName("the template prints the constant's own path, never anything the model wrote")
    void theTemplateNeverRendersAModelUrl() throws IOException {
        String thread = Files.readString(THREAD, StandardCharsets.UTF_8);

        assertThat(thread).contains("@{${section.path()}}\"")
                // and «Registra un pasto» names the reply it sits under (21/12): an id, never an address the model wrote
                .contains("@{/diet(pasto=true, dalla=${message.id()})} + '#pasto'");
        assertThat(thread)
                .as("and the label is the menu entry's own key, so it is translated and stays in step")
                .contains("th:text=\"#{${section.labelKey()}}\"");
        assertThat(thread)
                .as("only under the coach, and only when there are any")
                .contains("th:if=\"${message.fromCoach() and (!#lists.isEmpty(message.links())")
                // e accanto, dal 04/11, il foglio della data che il server ha appena scritto: un id, mai un indirizzo
                .contains("th:href=\"@{/events(edit=${message.eventToEdit()}, from='programma')} + '#evento'\"");

        String prompt = Files.readString(PROMPT, StandardCharsets.UTF_8);
        assertThat(prompt)
                .as("the coach is told when to offer them - on a decision, not on a question")
                .contains("2d. AND WHEN THEY ANNOUNCE SOMETHING, OPEN THE DOOR TO IT")
                // Dal 25/09 ogni cosa al suo posto, e la nota solo per quello che un posto non ce l'ha.
                .contains("Put it where it belongs")
                .contains("the server reads from their words and")
                .as("and told not to write them into the prose, which the page already draws")
                .contains("never write the links into your");
    }
    @Test
    @DisplayName("chat links use short translated labels and the selected theme colour")
    void linksAreCompactAndThemeAware() throws IOException {
        assertThat(AppSection.GOALS.labelKey()).isEqualTo("chat.link.goals");
        assertThat(AppSection.GYM_PLANS.labelKey()).isEqualTo("chat.link.gym");
        assertThat(AppSection.SCHEDULED.labelKey()).isEqualTo("chat.link.week");
        assertThat(AppSection.CHECK_IN.labelKey()).isEqualTo("chat.link.checkIn");

        String english = Files.readString(ENGLISH, StandardCharsets.UTF_8);
        String italian = Files.readString(ITALIAN, StandardCharsets.UTF_8);
        assertThat(english)
                .contains("chat.link.goals=Goals")
                .contains("chat.link.gym=Gym plans")
                .contains("chat.link.week=Week")
                .contains("chat.link.checkIn=Check-up");
        assertThat(italian)
                .contains("chat.link.goals=Obiettivi")
                .contains("chat.link.gym=Schede")
                .contains("chat.link.week=Settimana")
                .contains("chat.link.checkIn=Check-up");

        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);
        assertThat(styles)
                .contains(".bubble-link {")
                .contains("color: var(--accent-text)")
                .contains("font-weight: 600")
                .doesNotContain("min-height: 36px;\n  padding: 0 14px;");
    }

}
