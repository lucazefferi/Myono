package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.dto.MemoryEntry;
import app.myono.repository.AiMemoryRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Rewrites, once per athlete, the open notes written before 15/12 in the third person so they speak to the athlete
 * (15/12, Luca: «Anche quelle già in app devono aggiornarsi»). One call per athlete on the service lane, every note in it;
 * the server keeps a rewrite only when it says one thing per note, within the length, and passes the text check. The
 * athlete is marked done after one attempt whatever the reply, so a bad reply is never paid for twice; only a «no» of the
 * budget or no provider leaves them for the next round.
 */
@Service
public class NotesSpeakToYou {

    private static final Logger log = LoggerFactory.getLogger(NotesSpeakToYou.class);

    /** Athletes per round: the rounds after the deploy catch up, and then the query finds nobody. */
    static final int ATHLETES_PER_ROUND = 20;
    /** Notes per call: more open notes than this stay as they are until a new note on their subject rewrites them. */
    static final int MOST_NOTES = 40;

    static final String PROMPT = """
            You rewrite notes that an app keeps about an athlete, and the athlete reads them. Rewrite each one so it is
            written TO the athlete, in the second person singular ("Hai dolore al ginocchio destro sotto carico", "Lavori
            su turni"), never in the third person. Keep every fact, number, date, body part and name exactly as it is;
            add nothing, drop nothing, do not merge or split notes, do not give advice. A note already in the second person
            comes back unchanged. Keep the language of each note.
            Reply with JSON only: {"notes": ["...", "..."]}, one string per note, in the same order and the same count.
            """;

    private final AiMemoryRepository memories;
    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;
    private final CoachTopicPolicy topicPolicy;
    private final ObjectMapper json;

    public NotesSpeakToYou(AiMemoryRepository memories, CoachClient coach, AiBudgetGuard budget,
            AthleteLanguage language, CoachTopicPolicy topicPolicy, ObjectMapper json) {
        this.memories = memories;
        this.coach = coach;
        this.budget = budget;
        this.language = language;
        this.topicPolicy = topicPolicy;
        this.json = json;
    }

    /** A round: a few minutes after the start, then every half hour, until nobody is left. */
    @Scheduled(fixedDelayString = "${app.notes.to-you-every:PT30M}", initialDelayString = "${app.notes.to-you-first:PT5M}",
            scheduler = app.myono.config.CoachRoundsConfig.COACH_ROUNDS)
    public void round() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return;
        }
        List<UUID> athletes = memories.findAthletesWithNotesNotToYou(ATHLETES_PER_ROUND);
        int rewritten = 0;
        for (UUID athlete : athletes) {
            try {
                rewritten += rewrite(client, athlete);
            } catch (RuntimeException e) {
                log.warn("Notes of user {} not rewritten to them: {}", athlete, e.toString());
                memories.markNotesToYou(athlete);
            }
        }
        if (!athletes.isEmpty()) {
            log.info("Notes rewritten to the athlete: {} note(s) for {} athlete(s)", rewritten, athletes.size());
        }
    }

    /** The notes of one athlete rewritten to them; the count of notes changed, or -1 left for later by the budget. */
    int rewrite(ChatClient client, UUID userId) {
        List<MemoryEntry> notes = memories.findOpen(userId, MOST_NOTES * 2).stream()
                .filter(note -> !note.isHabit())
                .limit(MOST_NOTES)
                .toList();
        if (notes.isEmpty()) {
            memories.markNotesToYou(userId);
            return 0;
        }
        if (!budget.tryAcquireBatchSlot()) {
            return 0;
        }
        try {
            AiBudgetGuard.Reservation reservation = budget.reserveService(userId, "notes-to-you");
            if (reservation.refused()) {
                log.info("Notes of user {} not rewritten to them now: {}", userId, reservation.refusal());
                return 0;
            }
            var response = client.prompt()
                    .advisors(advisor -> advisor.param(UnnamedMedicines.KEEP_THE_NAMES, true))
                    .system(language.instructionFor(userId) + PROMPT + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(numbered(notes))
                    .call()
                    .chatResponse();
            budget.recordSpend(reservation.callId(), response);
            List<String> rewrites = read(ModelReply.textOrNull(response), notes.size()).orElse(null);
            int changed = 0;
            if (rewrites != null) {
                for (int i = 0; i < notes.size(); i++) {
                    String now = rewrites.get(i);
                    if (!now.equals(notes.get(i).content()) && topicPolicy.passes(now, "notes to you")
                            && memories.rewordOpenNote(notes.get(i).id(), userId, now)) {
                        changed++;
                    }
                }
            } else {
                log.info("Notes of user {} not rewritten to them: the reply did not hold", userId);
            }
            memories.markNotesToYou(userId);
            return changed;
        } finally {
            budget.releaseBatchSlot();
        }
    }

    private static String numbered(List<MemoryEntry> notes) {
        StringBuilder text = new StringBuilder("NOTES:\n");
        for (int i = 0; i < notes.size(); i++) {
            text.append(i + 1).append(". ").append(notes.get(i).content().strip()).append('\n');
        }
        return text.toString();
    }

    /** The rewrites, only when there is one per note, none blank and none longer than a note may be. */
    Optional<List<String>> read(String reply, int count) {
        if (reply == null || reply.isBlank()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = json.readTree(AiPhotoRules.stripFences(reply));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode note : root.path("notes").values()) {
            String text = note.isString() ? note.asString().strip() : "";
            if (text.isEmpty() || text.length() > MemoryService.MAX_CONTENT_LENGTH) {
                return Optional.empty();
            }
            out.add(text);
        }
        return out.size() == count ? Optional.of(List.copyOf(out)) : Optional.empty();
    }
}
