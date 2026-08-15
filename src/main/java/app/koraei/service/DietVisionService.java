package app.koraei.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.UploadedImage;
import app.koraei.dto.WrittenDiet;
import app.koraei.model.DietPlanSource;

/**
 * Reads the eating plan a nutritionist gave the athlete, from a photograph of it.
 *
 * <p>The other half of "scheda alimentare", and the more important half: somebody who is paying a
 * professional already has the plan that matters, on paper or in a PDF on their phone, and what they
 * lack is having it where the application can see it. A plan Koræi writes is a starting point; this
 * one is a professional's work, and transcribing it is a smaller and more honest job than inventing
 * one.
 *
 * <p><b>It transcribes, it does not judge.</b> The prompt forbids the two things a model asked to
 * read a diet will otherwise do: correct it, and comment on it. If the sheet says 60 g of pasta the
 * plan says 60 g of pasta, whatever this application would have calculated - the nutritionist knows
 * things about that athlete that we do not, and silently "fixing" a professional's plan is the worst
 * thing this feature could do.
 *
 * <p><b>Nothing is stored but the words.</b> The photographs go with the request and are gone when it
 * ends: no file, no column, nothing to delete afterwards. Same rule as the gym-schedule scan and the
 * meal photographs, and for the same reason - a picture of a medical document is not something to
 * keep on our disk.
 *
 * <p>One interaction from the daily allowance. Nothing throws: every failure comes back as a message
 * key the page can show.
 */
@Service
public class DietVisionService {

    private static final Logger log = LoggerFactory.getLogger(DietVisionService.class);

    /**
     * How many pages one plan may be.
     *
     * <p>A nutritionist's sheet is often two or three sides - a day per page, or the plan and its
     * substitutions - and photographing them one at a time would mean one interaction each and three
     * plans on file instead of one. Six is generous for a sheet and small enough that a mis-selected
     * album does not become a bill.
     */
    public static final int MAX_PAGES = 6;

    /** A plan is longer than a meal estimate: several days of dishes in compact JSON. */
    private static final int MAX_REPLY_TOKENS = 3000;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final AthleteLanguage language;
    private final DietPlanStore store;
    private final ObjectMapper json;

    public DietVisionService(CoachClient coach, AiBudgetGuard budget, AiMetrics metrics,
            AthleteLanguage language, DietPlanStore store, ObjectMapper json) {
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.language = language;
        this.store = store;
        this.json = json;
    }

    /** Whether the button is worth drawing: some deployments have no model configured. */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /**
     * Reads the photographed sheet and keeps what it says.
     *
     * @param photos the pages, held only for the length of this call
     * @return null when a plan was stored, or a message key explaining why not
     */
    public String scan(UUID userId, List<UploadedImage> photos) {
        List<UploadedImage> pages = photos == null ? List.of() : photos;
        if (pages.isEmpty()) {
            return "diet.scan.error.noPhoto";
        }
        if (pages.size() > MAX_PAGES) {
            return "diet.scan.error.tooManyPhotos";
        }

        List<Media> media = new ArrayList<>();
        for (UploadedImage page : pages) {
            String rejection = AiPhotoRules.reject(page);
            if (rejection != null) {
                log.info("Diet sheet photo refused for user {}: {}", userId, rejection);
                return rejection;
            }
            media.add(new Media(AiPhotoRules.mimeTypeOf(page.contentType()),
                    new ByteArrayResource(page.content())));
        }

        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return "diet.error.unavailable";
        }
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return switch (refusal) {
                case TOO_FAST -> "diet.error.tooFast";
                case DAILY_CAP_REACHED -> "diet.error.dailyCap";
                case SYSTEM_BUSY -> "diet.error.busy";
            };
        }
        if (!budget.tryAcquireCallSlot()) {
            return "diet.error.busy";
        }
        budget.recordCall(userId, "diet-scan");

        long start = System.currentTimeMillis();
        String reply;
        try {
            String question = media.size() > 1
                    ? "Transcribe this eating plan. It is " + media.size()
                            + " photographs of one plan; read all " + media.size() + " of them."
                    : "Transcribe this eating plan.";
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).build())
                    .system(language.instructionFor(userId) + INSTRUCTIONS)
                    .user(message -> {
                        message.text(question);
                        message.media(media.toArray(Media[]::new));
                    })
                    .call()
                    .chatResponse();

            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());
            reply = response.getResult().getOutput().getText();

        } catch (RuntimeException e) {
            log.warn("Reading a diet sheet failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return "diet.error.providerDown";
        } finally {
            budget.releaseCallSlot();
        }

        WrittenDiet read = DietPlanJson.read(json, reply);
        if (!read.exists()) {
            return "diet.scan.error.notReadable";
        }
        store.keep(userId, read, DietPlanSource.SCANNED);
        log.info("Read a nutritionist's plan for user {} from {} page(s)", userId, media.size());
        return null;
    }

    /**
     * The contract.
     *
     * <p>The same JSON shape the coach writes, on purpose: one reader, one page, one way a plan looks
     * whoever produced it. What differs is everything about the job — this one is transcription, and
     * the rules say so four times because the instinct being fought is strong. A model handed a diet
     * will want to round the numbers, correct what it thinks is wrong, add a missing snack and tell
     * the athlete what it makes of the whole thing.
     */
    private static final String INSTRUCTIONS = """
            You are TRANSCRIBING an eating plan that a qualified professional wrote for this athlete
            and that they have photographed. You are not writing a plan and not reviewing one.

            ANSWER WITH JSON AND NOTHING ELSE. No prose before or after, no code fences.

            {"meals":[{"name":"Colazione","at":"07:30","kcal":620,
              "dishes":[{"food":"Fiocchi d'avena","amount":"80 g"},
                        {"food":"Latte parzialmente scremato","amount":"200 ml"}],
              "alternative":"Pane integrale 80 g con ricotta 100 g"}],
             "kcal":2700,"proteinG":150,"carbsG":330,"fatG":75,
             "notes":"..."}

            THE RULES.

            1. COPY WHAT IS WRITTEN. Every dish, every weight, every meal, in the order and the words
               the sheet uses. Their language, their names for things - if it says "fesa di tacchino"
               do not write "turkey breast".
            2. CHANGE NOTHING. Not a gram, not a portion, not a swap you think is better. If the plan
               says 60 g of pasta, it says 60 g of pasta, whatever you would have advised. The person
               who wrote it knows things about this athlete that you do not.
            3. DO NOT ADD. No meal that is not on the sheet, no snack to "balance" the day, no
               ingredient you think is missing. A plan of three meals is a plan of three meals.
            4. DO NOT JUDGE. "notes" is for what the sheet itself says - instructions, the days it
               applies to, what to do on training days. It is not for your opinion of the plan, and
               you must not say whether it is well made, high or low in anything, or suitable.
            5. WHAT YOU CANNOT READ, LEAVE OUT. A dish you cannot make out is better missing than
               guessed: the athlete has the sheet in front of them and can add it. Never invent a
               weight for a dish whose amount is illegible - write the dish with no amount.
            6. TOTALS ONLY IF THE SHEET GIVES THEM. Put the calories and macros in "kcal",
               "proteinG", "carbsG" and "fatG" when they are written on the plan. If they are not,
               leave them out - do not compute them. A total you calculated is a number the
               nutritionist did not write.
            7. Several photographs are ONE plan: pages of the same sheet, or a day per page. Read all
               of them and produce one plan. Do not repeat a meal that appears twice.
            8. IF IT IS NOT AN EATING PLAN - a shopping list, a prescription, a photograph of
               something else entirely - reply exactly {"meals":[]}.
            """;
}
