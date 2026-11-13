package app.myono.dto;

import java.util.List;

/**
 * What the model was given for one reply of the chat, shown in a fold above it (04/10, Luca: <i>«sarebbe
 * bello che sopra ogni messaggio della chat ci sia il contesto che il modello ha usato per rispondere»</i>).
 * Kept fourteen days, and only for the accounts in {@code AI_CONTEXT_ACCOUNTS} ({@code ChatTurnContexts}).
 *
 * @param athleteData     the athlete's data as the model read it, between its markers, medicines unnamed
 * @param serverFacts     the figures the server computed (weight trend, recovery, energy), or null
 * @param rules           the system message the model was given whole: the rules, the tone, the language and
 *                        the server's figures. Kept, like everything here, only for the accounts listed in
 *                        {@code AI_CONTEXT_ACCOUNTS}
 * @param historyMessages how many earlier messages of the conversation went with it
 * @param tools           the tools the model called, in order, with what they returned
 */
public record ChatTurnContext(String athleteData, String serverFacts, String rules, int historyMessages,
        List<ToolUse> tools) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ChatTurnContext {
        tools = tools == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(tools));
    }

    /**
     * One tool the model called.
     *
     * @param name      the tool
     * @param arguments what the model asked it, as the model wrote it
     * @param result    what it returned, medicines unnamed, cut at {@code ChatTurnContexts.RESULT_KEPT}
     */
    public record ToolUse(String name, String arguments, String result) {
    }
}
