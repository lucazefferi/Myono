package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.ChatTurnContext;
import app.hybrx.repository.ChatTurnContextRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.SlicedPurge;

/**
 * The context the model was given for each chat reply, kept and shown above it (04/10, Luca: <i>«sarebbe
 * bello che sopra ogni messaggio della chat ci sia il contesto che il modello ha usato per rispondere»</i>).
 *
 * <p>Luca's decisions, the same day: <b>now</b>; <b>only the accounts listed in {@code AI_CONTEXT_ACCOUNTS}</b>
 * see it - «crea una nuova var, solo le email li vedranno il contesto» - and for nobody else is it even
 * kept; they see all of it, the model's rules included, which were first meant for the developer accounts
 * alone because they are its security perimeter: whoever reads them knows how to try to get round them; and
 * <b>fourteen days</b>, enough for debugging, then {@link #purgeOld} removes them at night. An empty list,
 * the default, is the whole feature off.
 *
 * <p>Best effort on the way in: the reply is already written, and a context that cannot be kept must never
 * be the reason an athlete does not get their answer.
 */
@Service
public class ChatTurnContexts {

    private static final Logger log = LoggerFactory.getLogger(ChatTurnContexts.class);

    /** How long a context stays (Luca, 04/10: fourteen days, for debugging). */
    public static final Duration KEPT_FOR = Duration.ofDays(14);

    /**
     * What one tool's result keeps, in characters: a week of workouts with every figure is ten thousand,
     * and thirty of those under every reply would be a megabyte for a fold nobody reads whole.
     */
    public static final int RESULT_KEPT = 3_000;

    /** What one tool's arguments keep: a few dates and a word, or something the model should not send. */
    public static final int ARGUMENTS_KEPT = 600;

    /** Tools kept per reply: five rounds of six at most (BoundedToolRounds), so all of them. */
    public static final int MOST_TOOLS = 30;

    private static final TypeReference<List<ChatTurnContext.ToolUse>> TOOLS = new TypeReference<>() { };

    private final ChatTurnContextRepository rows;
    private final ObjectMapper json;
    private final UserAccountRepository accounts;
    /** {@code AI_CONTEXT_ACCOUNTS}: lower-cased, blanks dropped - emails are stored lower-cased and typed by hand. */
    private final Set<String> viewers;
    /** Resolved once per account and kept for a while, with a ceiling and an expiry like every cache here. */
    private final Cache<UUID, Boolean> viewerById = Caffeine.newBuilder()
            .maximumSize(10_000).expireAfterAccess(Duration.ofHours(12)).build();

    public ChatTurnContexts(ChatTurnContextRepository rows, ObjectMapper json, UserAccountRepository accounts,
            @Value("${app.ai.context-accounts:}") String viewers) {
        this.rows = rows;
        this.json = json;
        this.accounts = accounts;
        this.viewers = viewers == null ? Set.of() : Arrays.stream(viewers.split(","))
                .map(String::strip)
                .filter(entry -> !entry.isEmpty())
                .map(entry -> entry.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** For the tests that build a chat by hand: nobody is listed, so nothing is kept or shown. */
    public static ChatTurnContexts off() {
        return new ChatTurnContexts(null,
                tools.jackson.databind.json.JsonMapper.builder().configureForJackson2().build(), null, "");
    }

    /**
     * Whether this athlete is one of the accounts that see the context ({@code AI_CONTEXT_ACCOUNTS}); for
     * everybody else the chat does not even collect one. The same list decides who sees, in the menu, what
     * the model has spent ({@link AiSpendMeter}, 04/10: «usa la stessa variabile»).
     */
    public boolean shownTo(UUID userId) {
        if (viewers.isEmpty() || userId == null) {
            // The default, and it costs nothing: nobody listed, no lookup.
            return false;
        }
        return viewerById.get(userId, id -> accounts.findById(id)
                .map(account -> viewers.contains(account.getEmail().toLowerCase(Locale.ROOT)))
                .orElse(false));
    }

    /** Keeps the context of a reply just written, for an athlete on the list. */
    public void keep(UUID replyId, UUID userId, ChatTurnContext context) {
        if (context == null || !shownTo(userId)) {
            return;
        }
        try {
            rows.save(replyId, userId, new ChatTurnContextRepository.Row(context.athleteData(),
                    context.serverFacts(), context.rules(), context.historyMessages(),
                    json.writeValueAsString(context.tools())));
        } catch (RuntimeException e) {
            log.warn("Could not keep the context of reply {}: {}", replyId, e.getClass().getSimpleName());
        }
    }

    /**
     * The contexts of these replies of this athlete, in one read; none for an athlete off the list - also
     * one taken off it since, whose last fourteen days are still in the table.
     */
    public Map<UUID, ChatTurnContext> forReplies(UUID userId, Collection<UUID> replyIds) {
        Map<UUID, ChatTurnContext> contexts = new HashMap<>();
        if (replyIds.isEmpty() || !shownTo(userId)) {
            return contexts;
        }
        rows.forMessages(userId, replyIds).forEach((id, row) -> contexts.put(id, new ChatTurnContext(
                row.athleteData(), row.serverFacts(), row.rules(), row.historyMessages(), toolsOf(row.tools()))));
        return contexts;
    }

    private List<ChatTurnContext.ToolUse> toolsOf(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        try {
            return json.readValue(stored, TOOLS);
        } catch (JacksonException e) {
            return List.of();
        }
    }

    /**
     * Removes the contexts older than {@link #KEPT_FOR}, in slices, at night - five minutes after the
     * ledger's purge, which this copies ({@code NightlyJobs.purgeOldAiCalls}). Runs whoever is listed: an
     * account taken off the list must not leave what was kept for it behind for ever.
     */
    @Scheduled(cron = "${app.ai.context-purge-cron:0 55 3 * * *}", zone = "Europe/Rome")
    public void purgeOld() {
        purgeOlderThan(Instant.now().minus(KEPT_FOR));
    }

    SlicedPurge.Outcome purgeOlderThan(Instant before) {
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> rows.deleteOlderThan(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} chat reply contexts older than {} days", outcome.removed(), KEPT_FOR.toDays());
        }
        if (outcome.backlogLeft()) {
            log.warn("Chat reply context purge stopped with rows older than {} days still there; it resumes "
                    + "tomorrow", KEPT_FOR.toDays());
        }
        return outcome;
    }

    /** A text cut at {@code most} characters, saying it was. */
    static String cut(String text, int most) {
        if (text == null || text.length() <= most) {
            return text;
        }
        return text.substring(0, most) + " … [" + (text.length() - most) + " more characters]";
    }
}
