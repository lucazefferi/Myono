package app.myono.service;

import java.util.List;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

/**
 * Every call to the model reads the athlete's words with the medicines in them unnamed (scan
 * S-104): see {@link CoachTopicPolicy#withoutMedicineNames}.
 *
 * <p>One place, on the client, and not a call in each prompt block. The athlete's words reach the
 * model through a dozen blocks - the notes twice, the injuries, the marked dates, the check-up, the
 * notes on an exercise and on a session - and a rule written into each of them is a rule the
 * thirteenth block forgets. So {@code AiConfig} puts this on both clients, and it covers whatever a
 * surface sends as the athlete's side of the conversation: the user messages and the history. The
 * system prompt is ours and is left alone - it names Oki as the example of what never to suggest.
 * What the tools find goes through the same helper in {@link BoundedToolRounds}.
 *
 * <p>One call keeps the names: the one that turns the athlete's words into a note
 * ({@link SelfReportNotes}), because the note is theirs and they read it back on their notes page.
 * It says so with {@link #KEEP_THE_NAMES}; forgetting it costs a note a word, never a rule.
 */
public class UnnamedMedicines implements CallAdvisor {

    /** The advisor parameter that leaves one call's words as they were written. */
    public static final String KEEP_THE_NAMES = "hybrx.keep-medicine-names";

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (Boolean.TRUE.equals(request.context().get(KEEP_THE_NAMES))) {
            return chain.nextCall(request);
        }
        List<Message> unnamed = request.prompt().getInstructions().stream()
                .map(UnnamedMedicines::unnamed)
                .toList();
        return chain.nextCall(request.mutate()
                .prompt(request.prompt().mutate().messages(unnamed).build())
                .build());
    }

    /** The athlete's side of the conversation; our instructions and tool traffic pass as they are. */
    private static Message unnamed(Message message) {
        if (message instanceof UserMessage user) {
            return user.mutate().text(CoachTopicPolicy.withoutMedicineNames(user.getText())).build();
        }
        if (message instanceof AssistantMessage assistant && !assistant.hasToolCalls()) {
            return new AssistantMessage(CoachTopicPolicy.withoutMedicineNames(assistant.getText()));
        }
        return message;
    }

    @Override
    public String getName() {
        return "unnamed-medicines";
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
