package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.WrittenDiet;
import app.myono.model.DietPlan;
import app.myono.model.DietPlanSource;
import app.myono.repository.DietPlanRepository;
import app.myono.util.IdGenerator;

/**
 * Keeps the athlete's eating plans, whoever wrote them.
 *
 * <p>Every source is read through the same normalized JSON parser, and a newly imported plan
 * deliberately replaces every older one: an athlete has one eating plan, and the previous one is
 * what the new one corrects.
 *
 * <p>There used to be a second policy beside it — a writer that kept a bounded history of ten
 * plans per account — and this class existed partly to make the boundary between the two explicit.
 * That writer lost its last caller and has been removed; the retention it described is gone with
 * it, and so is the ceiling it counted against.
 */
@Service
public class DietPlanStore {

    private static final Logger log = LoggerFactory.getLogger(DietPlanStore.class);

    /** A meal edit that could not be applied: the fields, or a plan that is not there. */
    static final String EDIT_ERROR = "diet.edit.error";

    /** The plan on file is not the one the page showed: replaced, or gone. */
    static final String STALE = "diet.edit.stale";

    private final DietPlanRepository plans;
    private final IdGenerator ids;
    private final ObjectMapper json;

    public DietPlanStore(DietPlanRepository plans, IdGenerator ids, ObjectMapper json) {
        this.plans = plans;
        this.ids = ids;
        this.json = json;
    }

    /** The plan on file, with the day it was written and where it came from. */
    @Transactional(readOnly = true)
    public WrittenDiet current(UUID userId) {
        return plans.findFirstByUserIdOrderByCreatedAtDesc(userId).map(stored -> {
            try {
                WrittenDiet read = json.readValue(stored.getPlanJson(), WrittenDiet.class);
                return new WrittenDiet(stored.getCreatedAt(), read.kcal(), read.proteinG(),
                        read.carbsG(), read.fatG(), read.meals(), read.note(), stored.getSource());
            } catch (RuntimeException e) {
                // A row written by an older shape of this record. Better an empty page with the
                // button on it than a stack trace over somebody's breakfast.
                log.warn("Stored diet plan for user {} could not be read: {}", userId, e.getClass().getSimpleName());
                return null;
            }
        }).orElse(null);
    }

    /**
     * Replaces every plan previously stored for this athlete with one newly imported plan.
     *
     * <p>Serialization happens before deletion. If the normalized document cannot be serialized,
     * the current plan remains untouched; the UI may therefore truthfully describe a successful
     * import as a permanent replacement.
     */
    @Transactional
    public boolean replace(UUID userId, WrittenDiet written, DietPlanSource source) {
        String document = serialize(userId, written);
        if (document == null) {
            return false;
        }
        plans.deleteAllByUserId(userId);
        plans.save(new DietPlan(ids.newId(), userId, document, written.kcal(), written.proteinG(),
                written.carbsG(), written.fatG(), source));
        log.info("Replaced the eating plan with a {} plan of {} meal(s) for user {}",
                source, written.meals().size(), userId);
        return true;
    }

    /**
     * Toglie il piano alimentare dell'atleta, e basta (13/11, Luca: «Non è possibile eliminare un piano alimentare caricato.
     * Aggiungi l'opzione per eliminare il piano alimentare caricato, così che io possa caricarne uno nuovo»). Fino ad allora
     * un piano se ne andava solo sostituito da un altro. Tutte le righe dell'atleta, come {@link #replace}: la proprietà è
     * nella query, e l'id viene dalla sessione.
     *
     * @return quante righe ha tolto: zero se non c'era niente
     */
    @Transactional
    public long forget(UUID userId) {
        long removed = plans.deleteAllByUserId(userId);
        log.info("Removed {} eating plan row(s) for user {}", removed, userId);
        return removed;
    }

    /**
     * Updates one meal in the authenticated athlete's current normalized plan.
     *
     * <p>The browser sends a canonical day and an ordinal within that day, never a database id.
     * Both are resolved only after selecting the current row by tenant id. Food names and amounts
     * are sanitized with the same one-line rule used for Vision output and bounded by the DTO
     * limits before the complete JSON document is written back.
     *
     * <p><b>La scheda si legge sotto lucchetto, e deve essere quella che la pagina mostrava</b> (26/09,
     * taglio 6, D7). Riscrivere il documento intero era atomico e perdeva lo stesso le modifiche: due
     * pasti cambiati nello stesso istante leggevano la stessa scheda, e la seconda a chiudere rimetteva
     * il pasto della prima. Ora la riga si legge con {@code PESSIMISTIC_WRITE}
     * ({@link DietPlanRepository#lockCurrent}), e la seconda aspetta la prima e legge quello che ha
     * scritto. E il modulo porta quando è stata scritta la scheda che mostrava ({@code writtenAt},
     * {@code Instant.toString()}, confrontato a piena precisione): se la scheda corrente è un'altra -
     * sostituita da una scansione in un'altra scheda del browser - la modifica non finisce sul pasto N
     * della scheda nuova, e la risposta è {@code diet.edit.stale}. Anche quando la riga è sparita
     * mentre si aspettava il lucchetto: dopo l'attesa PostgreSQL non restituisce la scheda nuova ma
     * niente, ed è la stessa cosa.
     *
     * @param writtenAt quando è stata scritta la scheda che la pagina mostrava, come l'ha scritta
     * @return null when the meal was saved, or the message key of the refusal
     */
    @Transactional
    public String updateMeal(UUID userId, String writtenAt, String dayValue, int mealIndex, String name,
            String alternative, List<String> foods, List<String> amounts) {
        if (mealIndex < 0 || foods == null || amounts == null || foods.isEmpty()
                || foods.size() != amounts.size()
                || foods.size() > WrittenDiet.MAX_DISHES_PER_MEAL) {
            return EDIT_ERROR;
        }

        DayOfWeek day = null;
        if (dayValue != null && !dayValue.isBlank()) {
            try {
                day = DayOfWeek.valueOf(dayValue.strip().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException invalidDay) {
                return EDIT_ERROR;
            }
        }

        DietPlan stored = plans.lockCurrent(userId).orElse(null);
        if (stored == null || !stored.getCreatedAt().equals(instantOf(writtenAt))) {
            return STALE;
        }

        WrittenDiet current;
        try {
            current = json.readValue(stored.getPlanJson(), WrittenDiet.class);
        } catch (RuntimeException unreadable) {
            log.warn("Stored diet plan for user {} could not be edited: {}", userId, unreadable.getClass().getSimpleName());
            return EDIT_ERROR;
        }
        if (current.meals() == null || current.meals().isEmpty()) {
            return EDIT_ERROR;
        }

        int target = -1;
        int ordinal = 0;
        for (int i = 0; i < current.meals().size(); i++) {
            if (Objects.equals(current.meals().get(i).day(), day)) {
                if (ordinal == mealIndex) {
                    target = i;
                    break;
                }
                ordinal++;
            }
        }
        if (target < 0) {
            return EDIT_ERROR;
        }

        String safeName = requiredLine(name, WrittenDiet.MAX_NAME);
        if (safeName == null) {
            return EDIT_ERROR;
        }
        List<WrittenDiet.Dish> dishes = new ArrayList<>();
        for (int i = 0; i < foods.size(); i++) {
            String food = requiredLine(foods.get(i), WrittenDiet.MAX_FOOD);
            if (food == null) {
                return EDIT_ERROR;
            }
            dishes.add(new WrittenDiet.Dish(food, optionalLine(amounts.get(i), WrittenDiet.MAX_AMOUNT)));
        }

        WrittenDiet.Meal previous = current.meals().get(target);
        List<WrittenDiet.Meal> changedMeals = new ArrayList<>(current.meals());
        changedMeals.set(target, new WrittenDiet.Meal(previous.day(), safeName, previous.at(),
                List.copyOf(dishes), previous.kcal(),
                optionalLine(alternative, WrittenDiet.MAX_ALTERNATIVE)));
        WrittenDiet changed = new WrittenDiet(current.writtenAt(), current.kcal(), current.proteinG(),
                current.carbsG(), current.fatG(), List.copyOf(changedMeals), current.note(),
                current.source());

        String document = serialize(userId, changed);
        if (document == null) {
            return EDIT_ERROR;
        }
        stored.replacePlanJson(document);
        plans.save(stored);
        log.info("Updated meal {} of day {} in the eating plan for user {}",
                mealIndex, day == null ? "EVERY_DAY" : day, userId);
        return null;
    }

    /** The version the form carried, or null when it is not one. */
    private static java.time.Instant instantOf(String writtenAt) {
        if (writtenAt == null || writtenAt.isBlank()) {
            return null;
        }
        try {
            return java.time.Instant.parse(writtenAt.strip());
        } catch (java.time.format.DateTimeParseException notAnInstant) {
            return null;
        }
    }

    private String requiredLine(String value, int max) {
        String safe = optionalLine(value, max);
        return safe == null || safe.isBlank() ? null : safe;
    }

    private String optionalLine(String value, int max) {
        String safe = AiPhotoRules.sanitize(value);
        if (safe.isBlank()) {
            return null;
        }
        return safe.length() > max ? safe.substring(0, max) : safe;
    }

    private String serialize(UUID userId, WrittenDiet written) {
        try {
            return json.writeValueAsString(written);
        } catch (RuntimeException e) {
            log.warn("Could not serialise the diet plan for user {}: {}", userId, e.toString());
            return null;
        }
    }
}
