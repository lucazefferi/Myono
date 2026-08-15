package app.koraei.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.AthleteDiscipline;
import app.koraei.dto.AthleteProfile;
import app.koraei.dto.NutritionDay;
import app.koraei.dto.WeightTrend;
import app.koraei.dto.WrittenDiet;
import app.koraei.model.AthleteGoal;
import app.koraei.model.DietPlan;
import app.koraei.repository.DietPlanRepository;
import app.koraei.util.IdGenerator;

/**
 * Writes the athlete an eating plan: meals, dishes and the weight of each.
 *
 * <p>The nutrition monitor counts what has been eaten and has never said what to eat. "Scheda
 * alimentare" has been on Davide's list from the beginning, and what he asked for is specific — a
 * serious one, with real dishes and real grammages, coherent with the athlete's weight, sex, height,
 * lifestyle and goals. All five of those are already on file, which is what makes this worth doing
 * here rather than sending somebody to a generic plan on the internet.
 *
 * <p><b>What it is not.</b> It is not a prescription and it is not clinical. The plan says so itself,
 * the page says so beside it, and the prompt forbids the two things that would make it one: a
 * therapeutic diet for a condition, and a deficit past what is safe. An athlete with a medical reason
 * to eat in a particular way needs a dietitian, and this says so rather than guessing.
 *
 * <p>One interaction from the daily allowance, like every other call. Nothing throws: every failure
 * comes back as a message key the page can show.
 */
@Service
public class DietPlanWriter {

    private static final Logger log = LoggerFactory.getLogger(DietPlanWriter.class);

    /**
     * Enough for a day of meals with their dishes and one alternative each.
     *
     * <p>Generous by the standards of this application, and it has to be: a plan cut off after the
     * third meal is not a plan, and unlike a comment there is no partial version of it worth keeping.
     */
    private static final int MAX_REPLY_TOKENS = 2200;

    /**
     * How many plans an account keeps.
     *
     * <p>Asking for a new one costs an interaction, so the old one is kept rather than overwritten -
     * somebody who prefers last week's should not have lost it by asking. Past this many the oldest
     * goes, which is the same rolling register the workouts use.
     */
    static final int MOST_PLANS_PER_USER = 10;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final AthleteLanguage language;
    private final UserService users;
    private final NutritionService nutrition;
    private final WeightLogService weights;
    private final DietPlanRepository plans;
    private final IdGenerator ids;
    private final ObjectMapper json;

    public DietPlanWriter(CoachClient coach, AiBudgetGuard budget, AiMetrics metrics,
            AthleteLanguage language, UserService users, NutritionService nutrition,
            WeightLogService weights, DietPlanRepository plans, IdGenerator ids, ObjectMapper json) {
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.language = language;
        this.users = users;
        this.nutrition = nutrition;
        this.weights = weights;
        this.plans = plans;
        this.ids = ids;
        this.json = json;
    }

    /** Whether the button is worth drawing: some deployments have no model configured. */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /** The plan on file, if there is one. */
    @Transactional(readOnly = true)
    public WrittenDiet current(UUID userId) {
        return plans.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(this::toDiet)
                .orElse(null);
    }

    /**
     * Asks the coach for a plan and stores it.
     *
     * @return null when one was written, or a message key explaining why not
     */
    public String write(UUID userId) {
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
        budget.recordCall(userId, "diet-plan");

        long start = System.currentTimeMillis();
        String reply;
        try {
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).build())
                    .system(language.instructionFor(userId) + INSTRUCTIONS)
                    .user(contextFor(userId))
                    .call()
                    .chatResponse();

            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());
            reply = response.getResult().getOutput().getText();

        } catch (RuntimeException e) {
            log.warn("Writing a diet plan failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return "diet.error.providerDown";
        } finally {
            budget.releaseCallSlot();
        }

        WrittenDiet written = parse(reply);
        if (!written.exists()) {
            return "diet.error.notUsable";
        }
        store(userId, written);
        return null;
    }

    /**
     * Keeps the plan, and retires the oldest when the account is at its ceiling.
     *
     * <p>Deliberately not {@code @Transactional}. It is called from {@link #write} in this same
     * class, so the annotation would never reach the proxy that applies it — decoration, not a
     * transaction, and this codebase has shipped that bug twice already. It does not need one: the
     * retire and the save are independent, and the worst an interruption between them can do is
     * leave the account one plan under its ceiling.
     */
    private void store(UUID userId, WrittenDiet written) {
        long held = plans.countByUserId(userId);
        if (held >= MOST_PLANS_PER_USER) {
            plans.deleteAll(plans.findByUserIdOrderByCreatedAtAsc(
                    userId, PageRequest.of(0, (int) (held - MOST_PLANS_PER_USER + 1))));
        }
        // The normalised document, not the raw reply: what is stored is what was read and shown, so
        // the page can never render something the parser rejected.
        String document;
        try {
            document = json.writeValueAsString(written);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Could not serialise the diet plan for user {}: {}", userId, e.toString());
            return;
        }
        plans.save(new DietPlan(ids.newId(), userId, document, written.kcal(),
                written.proteinG(), written.carbsG(), written.fatG()));
        log.info("Koræi wrote an eating plan of {} meal(s) for user {}", written.meals().size(), userId);
    }

    private WrittenDiet toDiet(DietPlan stored) {
        try {
            WrittenDiet read = json.readValue(stored.getPlanJson(), WrittenDiet.class);
            return new WrittenDiet(stored.getCreatedAt(), read.kcal(), read.proteinG(),
                    read.carbsG(), read.fatG(), read.meals(), read.note());
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            // A row written by an older shape of this record. Better an empty page with the button
            // on it than a stack trace over somebody's breakfast.
            log.warn("Stored diet plan for user {} could not be read: {}",
                    stored.getUserId(), e.toString());
            return null;
        }
    }

    /** The contract. JSON, because the answer is drawn as a table of meals rather than as prose. */
    private static final String INSTRUCTIONS = """
            You are the athlete's coach, writing them an EATING PLAN for one ordinary training day.
            It is shown to them as their plan, so it has to be usable exactly as written.

            ANSWER WITH JSON AND NOTHING ELSE. No prose before or after, no code fences.

            {"meals":[{"name":"Colazione","at":"07:30","kcal":620,
              "dishes":[{"food":"Fiocchi d'avena","amount":"80 g"},
                        {"food":"Latte parzialmente scremato","amount":"200 ml"},
                        {"food":"Banana","amount":"1 media"}],
              "alternative":"Pane integrale 80 g con ricotta 100 g e miele 10 g"}],
             "kcal":2700,"proteinG":150,"carbsG":330,"fatG":75,
             "notes":"..."}

            THE RULES.

            1. EVERY DISH CARRIES AN AMOUNT somebody can act on: "80 g", "200 ml", "2 uova",
               "1 cucchiaio". A dish without one is not a plan, it is a suggestion. Weights are as
               served unless you say otherwise - pasta and rice roughly triple when cooked, so say
               which you mean.
            2. FOUR TO SIX MEALS, in the order they are eaten, each with a name in the athlete's
               language and the hour you suggest for it. Real dishes an ordinary person cooks, from
               food sold in an ordinary shop.
            3. HIT THE TARGETS GIVEN BELOW. The day's calories and the three macros are computed from
               this athlete's weight, height, sex, age and activity: come within about 5% of the
               calories and of the protein, and say the totals you actually arrived at in "kcal",
               "proteinG", "carbsG" and "fatG". Do not restate the targets as if they were your
               totals - add up what you wrote.
            4. ONE ALTERNATIVE PER MEAL, a whole swap of about the same calories, so a day without
               those ingredients in the house is not a day off the plan.
            5. WRITE FOR THIS ATHLETE. Their goals, their training and how much of it, and their
               weight and where it is going are all below. A plan for somebody losing weight while
               running 40 km a week is not the plan for somebody gaining in the gym: say the
               difference in the food, not in a sentence about it.
            6. NEVER GO BELOW the calorie floor given below, whatever the goal. Eating less than that
               is not faster progress, it is lost training and lost muscle.
            7. NO THERAPEUTIC DIET. You are not treating anything. If a note below reports a
               condition, an allergy or an intolerance, respect it in the food - leave the ingredient
               out - and say in "notes" that a plan for that belongs with a dietitian or a doctor.
            8. "notes" is two or three sentences at most: how to use the plan, and the reminder that
               it is a starting point written by an app and that a qualified professional is the
               person to build a real one on. Their language.
            """;

    /** Everything about this athlete that changes what the plan should say. */
    private String contextFor(UUID userId) {
        StringBuilder text = new StringBuilder();
        AthleteProfile profile = users.getProfile(userId);

        text.append("THE ATHLETE\n");
        if (profile.birthDate() != null) {
            text.append("- Age: ")
                    .append(Period.between(profile.birthDate(), LocalDate.now()).getYears())
                    .append('\n');
        }
        if (profile.sex() != null) {
            text.append("- Sex: ").append(profile.sex().name().toLowerCase(Locale.ROOT)).append('\n');
        }
        if (profile.weightKg() != null) {
            text.append("- Weight: ").append(profile.weightKg()).append(" kg\n");
        }
        if (profile.heightCm() != null) {
            text.append("- Height: ").append(profile.heightCm()).append(" cm\n");
        }
        if (profile.lifestyle() != null) {
            text.append("- Daily activity outside training: ")
                    .append(profile.lifestyle().name().toLowerCase(Locale.ROOT)).append('\n');
        }

        // Which way the weight is going, in the same words every other surface gets it in.
        WeightTrendPrompt.appendTo(text, weights.trendFor(userId));

        // The targets this application already computes from that profile. Handing them over rather
        // than asking for them again is what keeps the plan and the counter on the dashboard talking
        // about the same day: an athlete whose monitor says 2700 kcal and whose plan adds up to 2200
        // has two applications, not one.
        NutritionDay.Targets targets = nutrition.estimatedTargets(userId);
        if (targets != null && targets.exist()) {
            text.append("\nTHE DAY'S TARGETS, already computed from the figures above - build the")
                    .append(" plan to these:\n")
                    .append("- ").append(targets.kcal()).append(" kcal\n")
                    .append("- ").append(targets.proteinG()).append(" g protein\n")
                    .append("- ").append(targets.carbsG()).append(" g carbohydrate\n")
                    .append("- ").append(targets.fatG()).append(" g fat\n")
                    .append("- ").append(targets.waterMl()).append(" ml of water across the day\n");
            text.append("- FLOOR: never write a plan under ")
                    .append(Math.max(1200, (int) Math.round(targets.kcal() * 0.75)))
                    .append(" kcal.\n");
        } else {
            text.append("\nNO TARGETS ON FILE: the profile is missing what they are computed from.")
                    .append(" Write a balanced day for the figures you do have and say in \"notes\"")
                    .append(" which ones are missing.\n");
        }

        List<AthleteGoal> goals = users.getGoals(userId);
        text.append("\nWHAT THEY ARE TRAINING FOR: ");
        text.append(goals.isEmpty() ? "not stated"
                : goals.stream().map(goal -> goal.name().toLowerCase(Locale.ROOT))
                        .collect(java.util.stream.Collectors.joining(", ")));
        text.append('\n');

        List<AthleteDiscipline> declared = users.getDisciplines(userId);
        if (!declared.isEmpty()) {
            text.append("\nWHAT THEY TRAIN IN A WEEK - the plan has to fuel this:\n");
            for (AthleteDiscipline discipline : declared) {
                text.append("- ").append(discipline.sport().name().toLowerCase(Locale.ROOT));
                if (discipline.weeklyKm() != null) {
                    text.append(": ").append(discipline.weeklyKm().stripTrailingZeros().toPlainString())
                            .append(" km a week");
                } else if (discipline.weeklySessions() != null) {
                    text.append(": ").append(discipline.weeklySessions()).append(" sessions a week");
                }
                text.append('\n');
            }
        }
        return text.toString();
    }

    /**
     * Turns the reply into a plan, keeping only what is well-formed and within the caps.
     *
     * <p>Package-private so the tests can put a reply through it directly: everything interesting
     * here is what it does with a bad one, and reaching it through a mocked model would test the mock.
     *
     * <p>A meal with no dish is dropped rather than shown empty, and a dish with no food name is not
     * a dish. The amount is allowed to be missing on a single dish without losing the meal — the rule
     * says every dish carries one, and a plan that is ninety per cent right is still worth reading.
     */
    WrittenDiet parse(String reply) {
        if (reply == null || reply.isBlank()) {
            return empty();
        }
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            List<WrittenDiet.Meal> meals = new ArrayList<>();
            for (JsonNode node : root.path("meals")) {
                if (meals.size() >= WrittenDiet.MAX_MEALS) {
                    break;
                }
                List<WrittenDiet.Dish> dishes = dishesIn(node.path("dishes"));
                if (dishes.isEmpty()) {
                    continue;
                }
                meals.add(new WrittenDiet.Meal(
                        text(node.path("name"), WrittenDiet.MAX_NAME),
                        text(node.path("at"), 8),
                        dishes,
                        wholeNumber(node.path("kcal"), 5_000),
                        text(node.path("alternative"), 200)));
            }
            if (meals.isEmpty()) {
                return empty();
            }
            return new WrittenDiet(null,
                    wholeNumber(root.path("kcal"), 10_000),
                    shortNumber(root.path("proteinG")),
                    shortNumber(root.path("carbsG")),
                    shortNumber(root.path("fatG")),
                    meals,
                    text(root.path("notes"), WrittenDiet.MAX_NOTE));
        } catch (Exception e) {
            log.info("Diet plan reply was not usable JSON: {}", e.toString());
            return empty();
        }
    }

    private static List<WrittenDiet.Dish> dishesIn(JsonNode node) {
        List<WrittenDiet.Dish> dishes = new ArrayList<>();
        for (JsonNode dish : node) {
            if (dishes.size() >= WrittenDiet.MAX_DISHES_PER_MEAL) {
                break;
            }
            String food = text(dish.path("food"), WrittenDiet.MAX_FOOD);
            if (food == null) {
                continue;
            }
            dishes.add(new WrittenDiet.Dish(food, text(dish.path("amount"), WrittenDiet.MAX_AMOUNT)));
        }
        return dishes;
    }

    private static WrittenDiet empty() {
        return new WrittenDiet(null, null, null, null, null, List.of(), null);
    }

    /** Sanitised and cut to the column, or null when there is nothing there. */
    private static String text(JsonNode node, int max) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asText(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static Integer wholeNumber(JsonNode node, int max) {
        if (!node.isNumber()) {
            return null;
        }
        long value = node.asLong();
        return value > 0 && value <= max ? (int) value : null;
    }

    private static Short shortNumber(JsonNode node) {
        Integer value = wholeNumber(node, 2_000);
        return value == null ? null : value.shortValue();
    }
}
