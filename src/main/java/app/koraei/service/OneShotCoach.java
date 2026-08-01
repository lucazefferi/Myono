package app.koraei.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

import app.koraei.dto.GymCoachReply;

/**
 * One question, one answer, no conversation.
 *
 * <p>Several features want exactly this: a comment on an exercise's deviations, on a finished
 * session, on a dashboard section. None of them has a thread to append to or history to replay —
 * each is generated once, stored against the thing it is about, and never sent back to the model.
 *
 * <p>Extracted because the second such feature was about to copy forty lines of it. What is shared
 * is everything that keeps a call to an external provider safe, and it is exactly the part nobody
 * should be reimplementing: the {@link AiBudgetGuard} allowance, the ledger entry, the concurrency
 * slot with its release in a finally block, the metrics, and the sanitising step before a word of
 * model output reaches a page (spec §7.8, §9.9, §9.10).
 *
 * <p>Nothing here throws. No provider, budget exhausted, the call itself failing — the caller gets
 * an explanatory key and the page keeps working without a comment.
 */
@Service
public class OneShotCoach {

    private static final Logger log = LoggerFactory.getLogger(OneShotCoach.class);

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final CoachReplyRenderer renderer;
    private final AthleteLanguage language;

    public OneShotCoach(CoachClient coach, AiBudgetGuard budget, AiMetrics metrics,
            CoachReplyRenderer renderer, AthleteLanguage language) {
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.renderer = renderer;
        this.language = language;
    }

    /**
     * Asks for one comment.
     *
     * <p>The allowance is checked before anything else, so a refusal costs nothing; the ledger entry
     * is written once a slot has been taken, because a provider failing on every attempt is still
     * spending the athlete's attempts.
     *
     * @param feature      the tag this call is recorded under, for the metric breakdown
     * @param systemPrompt the rules for this kind of comment, from the feature's own prompt class
     * @param context      the figures to comment on, already assembled by the caller
     * @param errorKeys    which message key to return for each way this can decline
     * @return the sanitised HTML, or the reason there is none
     */
    public GymCoachReply ask(UUID userId, String feature, String systemPrompt, String context,
            ErrorKeys errorKeys) {
        return ask(userId, feature, systemPrompt, context, errorKeys, true);
    }

    /**
     * The same, for a comment the page asked for rather than the athlete.
     *
     * <p>{@code athleteInitiated = false} skips the per-minute limiter and leaves the daily cap in
     * force. The distinction matters because of what happens when a dashboard is opened: five boxes
     * each fetch their advice at once, which is five of the ten calls a minute allows, in one burst
     * - and the athlete's first question, typed seconds later, then competes with work they did not
     * ask for and can be told to slow down. The per-minute limit exists to stop somebody hammering
     * an endpoint; a page filling five panels on load is not that. The daily allowance is the limit
     * that actually bounds the bill, and these calls are counted against it like everything else.
     */
    public GymCoachReply askUnprompted(UUID userId, String feature, String systemPrompt,
            String context, ErrorKeys errorKeys) {
        return ask(userId, feature, systemPrompt, context, errorKeys, false);
    }

    private GymCoachReply ask(UUID userId, String feature, String systemPrompt, String context,
            ErrorKeys errorKeys, boolean athleteInitiated) {

        AiBudgetGuard.Refusal refusal = athleteInitiated
                ? budget.checkAllowance(userId)
                : budget.dailyAllowance(userId);
        if (refusal != null) {
            return GymCoachReply.unavailable(errorKeys.forRefusal(refusal));
        }

        // withoutTools, and this is the fix for "the coach could not answer" appearing under some
        // boxes and not others on the same page load.
        //
        // This used to take coach.get(), which is the client with the whole tool catalogue
        // attached - while passing no toolContext, because a one-shot comment has no conversation
        // to carry one. So the moment the model chose to call a tool, the tool reached for the
        // athlete in the context, found nothing, and threw "Tool executed without an athlete in
        // the context". Caught here, reported as a provider failure. Intermittent because whether
        // a tool gets called is the model's decision and differs per box: the load box answered,
        // the volume box did not, on the same page.
        //
        // Tools were never wanted here anyway, and CoachClient says so where withoutTools is
        // defined: everything this call needs is already in the prompt, and a tool is a way for
        // the model to decide, unpredictably, to make several more billed round trips first.
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("A one-shot comment was requested but no AI provider is configured");
            return GymCoachReply.unavailable(errorKeys.unavailable());
        }

        if (!budget.tryAcquireCallSlot()) {
            return GymCoachReply.unavailable(errorKeys.busy());
        }
        budget.recordCall(userId, feature);
        long start = System.currentTimeMillis();
        try {
            // The language instruction is added here rather than by each caller, so no feature can
            // be written that forgets it. Nothing in a one-shot prompt is a conversation the model
            // could take the hint from - it is a list of numbers and a rule sheet written in
            // English, which is exactly why the advice came back in English to Italian athletes.
            //
            // Top and bottom, from one read. A single line in the middle of a long prompt is the
            // one a model quietly drops, and the prompt it is wrapping is several hundred words.
            String speak = language.instructionFor(language.of(userId));
            ChatResponse response = client.prompt()
                    .system(speak + systemPrompt + speak)
                    .user(context)
                    .call()
                    .chatResponse();

            String answer = response.getResult().getOutput().getText();
            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());

            return GymCoachReply.answered(renderer.toSafeHtml(answer));

        } catch (RuntimeException e) {
            log.warn("One-shot coach reply failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return GymCoachReply.unavailable(errorKeys.providerDown());
        } finally {
            budget.releaseCallSlot();
        }
    }

    /**
     * The message keys one feature uses to explain a declined comment.
     *
     * <p>Per feature rather than shared, because the wording belongs to the page the athlete is
     * looking at: "no AI provider" on the tracker and on the dashboard are the same fault and
     * different sentences.
     */
    public record ErrorKeys(String tooFast, String dailyCap, String busy, String unavailable,
            String providerDown) {

        /** Every key under one prefix, which is how both callers happen to be named. */
        public static ErrorKeys under(String prefix) {
            return new ErrorKeys(prefix + ".tooFast", prefix + ".dailyCap", prefix + ".busy",
                    prefix + ".unavailable", prefix + ".providerDown");
        }

        String forRefusal(AiBudgetGuard.Refusal refusal) {
            return switch (refusal) {
                case TOO_FAST -> tooFast;
                case DAILY_CAP_REACHED -> dailyCap;
                case SYSTEM_BUSY -> busy;
            };
        }
    }
}
