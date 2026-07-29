package app.koraei.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.MealEstimate;
import app.koraei.dto.MacroTargetForm;
import app.koraei.dto.NutritionDay;
import app.koraei.dto.SchedulePhoto;
import app.koraei.model.NutritionEntry;
import app.koraei.model.NutritionSource;
import app.koraei.repository.NutritionEntryRepository;
import app.koraei.util.IdGenerator;

/**
 * The day's eating: read it, add to it, remove a mistake from it.
 *
 * <p>Every method is scoped by the athlete's id, and entries are found by {@code (id, userId)}, so
 * an id from somebody else's log simply is not there and the operation does nothing (spec §7.6).
 *
 * <p>Estimating a meal and storing it are deliberately two steps in two different places. The
 * estimate is an HTTP call to a model that takes seconds ({@link MealEstimateService}); the store is
 * one insert. Holding a database connection open for the length of the first would let a handful of
 * athletes logging lunch at once starve every other page in the application — the same reason the
 * schedule scan reads its photograph outside any transaction.
 */
@Service
public class NutritionService {

    private static final Logger log = LoggerFactory.getLogger(NutritionService.class);

    /**
     * A ceiling on entries per athlete per day.
     *
     * <p>Nobody logs forty things in a day, so this is not a product opinion — it is what stops a
     * stuck form-resubmit turning into an unbounded table, the same role the schedule and workout
     * ceilings play. It also bounds the AI spend: past this, logging refuses before it calls.
     */
    static final int MAX_ENTRIES_PER_DAY = 40;

    private final NutritionEntryRepository entries;
    private final MealEstimateService estimates;
    private final NutritionTargets targets;
    private final UserService users;
    private final IdGenerator ids;

    public NutritionService(NutritionEntryRepository entries, MealEstimateService estimates,
            NutritionTargets targets, UserService users, IdGenerator ids) {
        this.entries = entries;
        this.estimates = estimates;
        this.targets = targets;
        this.users = users;
        this.ids = ids;
    }

    /** Whether the AI estimate is possible at all — false when no provider is configured. */
    public boolean isEstimateAvailable() {
        return estimates.isAvailable();
    }

    /**
     * Today's log and the targets to measure it against.
     *
     * <p>Today in UTC, matching every other date in the application. A meal logged at 01:00 local
     * time in Rome lands on the previous UTC day, which is a real wrinkle and the wrong one to fix
     * here: guessing a timezone per athlete would be a change to every date the app shows, not just
     * this card.
     */
    @Transactional(readOnly = true)
    public NutritionDay today(UUID userId) {
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
        // The estimate first, then the athlete's own figures over the top of it, field by field.
        // Both reads land in the same transaction, so they are one statement: the second finds the
        // account already in the persistence context.
        MacroTargetForm own = users.getMacroTargets(userId);
        var targetsForDay = targets.forProfile(users.getProfile(userId)).overriddenBy(own);
        List<NutritionDay.Entry> rows =
                entries.findByUserIdAndLoggedOnOrderByCreatedAtDesc(userId, day).stream()
                        .map(NutritionService::toEntry)
                        .toList();
        return new NutritionDay(day, rows, new NutritionDay.Targets(targetsForDay.kcal(),
                targetsForDay.carbsG(), targetsForDay.proteinG(), targetsForDay.fatG(),
                targetsForDay.waterMl(), own.hasAny()));
    }

    /**
     * The estimate alone, with no overrides applied.
     *
     * <p>For the edit form, whose placeholders show what each number would be if the athlete left
     * the field empty. Without this they would see their own value as the placeholder and have no way
     * to know what they were replacing.
     */
    @Transactional(readOnly = true)
    public NutritionDay.Targets estimatedTargets(UUID userId) {
        var estimate = targets.forProfile(users.getProfile(userId));
        return new NutritionDay.Targets(estimate.kcal(), estimate.carbsG(), estimate.proteinG(),
                estimate.fatG(), estimate.waterMl(), false);
    }

    /**
     * Estimates a meal and logs it.
     *
     * <p>The per-day ceiling is checked first, before the model is called: refusing after paying for
     * an estimate would spend the athlete's allowance to tell them they had run out of room.
     *
     * @param text   what the athlete typed, such as "60g orzo, 150g pollo"; may be blank with photos
     * @param photos the plate, never stored — read on this request and gone when it ends
     * @return null when it was logged, or a message key explaining why it was not
     */
    public String log(UUID userId, String text, List<SchedulePhoto> photos) {
        if (countToday(userId) >= MAX_ENTRIES_PER_DAY) {
            log.info("Nutrition log refused for user {}: at the daily entry ceiling", userId);
            return "nutrition.error.tooManyEntries";
        }

        // Outside any transaction: this is an HTTP call to a model and takes seconds.
        MealEstimate estimate = estimates.estimate(userId, text, photos);
        if (!estimate.isEstimated()) {
            return estimate.messageKey() == null ? "nutrition.error.notReadable" : estimate.messageKey();
        }

        NutritionSource source = photos == null || photos.isEmpty()
                ? NutritionSource.TEXT : NutritionSource.PHOTO;
        store(userId, estimate, source);
        return null;
    }

    /**
     * Deliberately not {@code @Transactional}, and neither is {@link #store}.
     *
     * <p>Both are called from {@link #log} in this same class, so the annotation would never reach
     * the proxy that applies it — decoration, not a transaction. This codebase has shipped that bug
     * twice already. Neither needs one: a single repository call carries its own.
     */
    private long countToday(UUID userId) {
        return entries.countByUserIdAndLoggedOn(userId, LocalDate.now(ZoneOffset.UTC));
    }

    private void store(UUID userId, MealEstimate estimate, NutritionSource source) {
        entries.save(new NutritionEntry(ids.newId(), userId, LocalDate.now(ZoneOffset.UTC),
                estimate.description(), estimate.kcal(), estimate.carbsG(), estimate.proteinG(),
                estimate.fatG(), estimate.waterMl(), source));
        log.info("Nutrition entry logged for user {} from {}", userId, source);
    }

    /**
     * Removes one entry.
     *
     * <p>The way to correct a meal, since an entry is immutable: delete and log it again. Found by
     * {@code (id, userId)}, so somebody else's id is not found; nothing is thrown for an unknown one
     * either, because a page left open whose Delete refers to a row already gone should do nothing.
     *
     * @return whether anything was deleted
     */
    @Transactional
    public boolean delete(UUID userId, UUID entryId) {
        return entries.findByIdAndUserId(entryId, userId).map(entry -> {
            entries.delete(entry);
            return true;
        }).orElse(false);
    }

    private static NutritionDay.Entry toEntry(NutritionEntry entry) {
        return new NutritionDay.Entry(entry.getId(), entry.getDescription(), entry.getKcal(),
                entry.getCarbsG(), entry.getProteinG(), entry.getFatG(), entry.getWaterMl(),
                entry.getSource(), entry.getCreatedAt());
    }
}
