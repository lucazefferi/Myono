package app.myono.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.MealCorrectionForm;
import app.myono.dto.MealEstimate;
import app.myono.dto.MealItem;
import app.myono.dto.MealLogged;
import app.myono.dto.NutritionDay;
import app.myono.dto.NutritionHistoryDay;
import app.myono.dto.UploadedImage;
import app.myono.model.AthleteGoal;
import app.myono.model.NutritionEntry;
import app.myono.model.NutritionSource;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.NutritionItemRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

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
    private final AthleteClock clock;
    private final IdGenerator ids;
    private final UserGoalRepository goals;
    private final NutritionItemRepository items;

    public NutritionService(NutritionEntryRepository entries, MealEstimateService estimates,
            NutritionTargets targets, UserService users, AthleteClock clock, IdGenerator ids,
            UserGoalRepository goals, NutritionItemRepository items) {
        this.entries = entries;
        this.items = items;
        this.estimates = estimates;
        this.targets = targets;
        this.users = users;
        this.clock = clock;
        this.goals = goals;
        this.ids = ids;
    }

    /** Whether the AI estimate is possible at all — false when no provider is configured. */
    public boolean isEstimateAvailable() {
        return estimates.isAvailable();
    }

    /**
     * L'ora in cui e' stato registrato l'ultimo pasto del giorno di alimentazione {@code day} o del giorno prima, o null
     * se non ce n'e'.
     *
     * <p>Per il parere del cibo: scritto prima di questo pasto non descrive piu' la giornata, e non si mostra (Luca,
     * 03/10: «sparisce appena registri un pasto»). <b>Anche il giorno prima</b> (14/11): il parere legge oggi e come si e'
     * chiusa ieri (il blocco del cibo in {@code DashboardCommentService}), e da quando un pasto si registra su un giorno
     * passato quello del mattino che diceva «ieri ti sei fermato a 1200 kcal» restava li' sopra al pasto di ieri appena
     * aggiunto. I giorni piu' indietro il parere non li legge, e un pasto li' non lo tocca.
     */
    public java.time.Instant lastMealAt(UUID userId, LocalDate day) {
        return entries.lastLoggedBetween(userId, day.minusDays(1), day);
    }

    /**
     * Today's log and the targets to measure it against.
     *
     * <p>Today where the athlete is, not in UTC. It used to be UTC "matching every other date in the
     * application", with a comment calling the consequence a wrinkle to fix elsewhere. The
     * consequence was that in Rome the day turned over at one or two in the morning: somebody who
     * looked at this card just after midnight saw yesterday's meals still counted against today's
     * targets, and yesterday's expenditure not yet back to zero. Reported as counters that were
     * stuck. {@code AthleteClock} is the elsewhere, and this is one of its callers.
     *
     * <p>The zone comes off the profile this method already reads, so knowing which day it is costs
     * no extra query.
     *
     * <h2>The day of eating, not the calendar day</h2>
     *
     * <p>This read {@code clock.today}, and everything that writes here has always used
     * {@code clock.dayOfEating}. The two agree for nineteen hours a day and disagree for five: from
     * local midnight to the boundary (04:00 since 25/09) a meal is filed under the evening it belongs to - yesterday's date -
     * and the card was asking for today's. So between midnight and five the counters stayed at zero
     * while the meal was safely in the database, and the coach's line about it appeared underneath,
     * because that comes back from the estimate rather than from the day.
     *
     * <p>Reported by Davide at 03:20 with a screenshot: "commenta il pasto caricato ma non lo
     * calcola". Nothing was lost and nothing needed repairing - the two halves of one card were
     * using two definitions of "today", which is the exact failure {@link AthleteClock} was written
     * to end, and this was the last reader still on the wrong one.
     */
    @Transactional(readOnly = true)
    public NutritionDay today(UUID userId) {
        var profile = users.getProfile(userId);
        return day(userId, profile, goals.findFor(userId));
    }

    /**
     * Ieri, il giorno del cibo prima di oggi, con gli obiettivi di oggi: per la condizione ({@link Condition}), che toglie
     * qualcosa a chi ieri è rimasto sotto. Gli obiettivi di oggi e non quelli di allora, come dice {@link #recentDays}:
     * sono quelli che l'atleta vede sulla carta, e un confronto con un obiettivo che non vede non lo può controllare.
     */
    @Transactional(readOnly = true)
    public NutritionDay yesterday(UUID userId) {
        var profile = users.getProfile(userId);
        var own = users.getMacroTargets(userId);
        var targetsNow = targets.forAthlete(profile, goals.findFor(userId), own);
        LocalDate day = clock.dayOfEating(profile).minusDays(1);
        List<NutritionDay.Entry> rows = entries.findByUserIdAndLoggedOnOrderByCreatedAtDesc(userId, day).stream()
                .map(NutritionService::toEntry)
                .toList();
        return new NutritionDay(day, rows, new NutritionDay.Targets(targetsNow.kcal(), targetsNow.carbsG(),
                targetsNow.proteinG(), targetsNow.fatG(), own.hasAny(), targetsNow.apart()));
    }

    /**
     * The food card's two readings: the day with its targets, and the estimate alone that the edit form shows as each
     * placeholder. One transaction, so the account and the goals are read once: the card asked {@link #today} and the
     * estimate separately, and the goals were read twice for one card (23/10, the home's query count).
     */
    public record Card(NutritionDay day, NutritionDay.Targets estimate) {
    }

    /** {@link #today} and the untouched estimate, for the card that draws both. */
    @Transactional(readOnly = true)
    public Card card(UUID userId) {
        return card(userId, goals.findFor(userId));
    }

    /**
     * The same card, with the goals a page has already read (15/11): the home reads them for its banner, and the card read
     * them again - one of the two statements that took the home's Sunday past its ceiling ({@code TheHomeCountsItsQueriesIT}).
     */
    @Transactional(readOnly = true)
    public Card card(UUID userId, List<AthleteGoal> athleteGoals) {
        var profile = users.getProfile(userId);
        var estimate = targets.forProfile(profile, athleteGoals);
        return new Card(day(userId, profile, athleteGoals), new NutritionDay.Targets(estimate.kcal(),
                estimate.carbsG(), estimate.proteinG(), estimate.fatG(), false, false));
    }

    /** The day of eating with its meals and targets, from a profile and goals the caller has already read. */
    private NutritionDay day(UUID userId, AthleteProfile profile, List<AthleteGoal> athleteGoals) {
        // The estimate first, then the athlete's own figures over the top of it, field by field.
        // Both reads land in the same transaction, so they are one statement: the second finds the
        // account already in the persistence context.
        MacroTargetForm own = users.getMacroTargets(userId);
        LocalDate day = clock.dayOfEating(profile);
        var targetsForDay = targets.forAthlete(profile, athleteGoals, own);
        List<NutritionDay.Entry> rows =
                entries.findByUserIdAndLoggedOnOrderByCreatedAtDesc(userId, day).stream()
                        .map(NutritionService::toEntry)
                        .toList();
        // Gli alimenti dei pasti del giorno, per il foglio «Correggi il pasto» (03/11): una query per tutti, non una per
        // pasto.
        Map<UUID, List<MealItem>> foods = items.of(userId, rows.stream().map(NutritionDay.Entry::id).toList());
        rows = rows.stream().map(row -> row.withItems(foods.getOrDefault(row.id(), List.of()))).toList();
        return new NutritionDay(day, rows, new NutritionDay.Targets(targetsForDay.kcal(),
                targetsForDay.carbsG(), targetsForDay.proteinG(), targetsForDay.fatG(),
                own.hasAny(), targetsForDay.apart()));
    }

    /**
     * The facts this athlete's food diary supports, for the nightly observation.
     *
     * <p>The targets are recomputed the same way the card computes them — estimate first, the
     * athlete's own figures over the top — because an observation measured against a different
     * target than the one on their screen is an observation they cannot check.
     *
     * @param days how far back to look, in the athlete's own days of eating
     */
    @Transactional(readOnly = true)
    public List<HabitFact> evidence(UUID userId, int days) {
        var profile = users.getProfile(userId);
        LocalDate today = clock.dayOfEating(profile);
        var effective = targets.forAthlete(profile, goals.findFor(userId), users.getMacroTargets(userId));
        return NutritionEvidence.of(
                entries.findByUserIdAndLoggedOnBetweenOrderByLoggedOnDesc(
                        userId, today.minusDays(days - 1L), today),
                effective.kcal(),
                effective.proteinG());
    }

    /**
     * Fino a quanti giorni indietro si registra un pasto (Luca, 14/11, sulla segnalazione di un tester - «non riesco a
     * inserire l'allenamento nella giornata precedente [...] Stessa cosa con l'alimentazione» - e sui mock: «Non può aver
     * senso registrare un pasto anche quello per fino a 3 giorni passati»). Il calendario del modulo va da qui a ieri, e
     * {@link #dayOfMeal} rifiuta il resto.
     */
    public static final int DAYS_BACK = 3;

    /** Le tre scelte del modulo del pasto ({@code when}): oggi, ieri, e il giorno scritto nel calendario. */
    static final String TODAY = "today";
    static final String YESTERDAY = "yesterday";
    static final String A_DATE = "date";

    /**
     * Il giorno di alimentazione su cui va un pasto, da quello che il modulo ha mandato; null quando non e' un giorno
     * su cui un pasto puo' andare.
     *
     * <p>Il giorno dell'atleta, non del server: oggi e' il giorno di alimentazione ({@link AthleteClock#dayOfEating}),
     * quello che la carta conta e su cui i pasti si sono sempre scritti, quindi fra mezzanotte e le 04:00 «ieri» e' il
     * giorno prima della serata ancora in corso. Il modulo e' un suggerimento: il calendario del telefono ha i suoi
     * limiti, e un giorno fuori da questi arriva lo stesso da una pagina rimasta aperta oltre le 04:00 o scritto a mano.
     *
     * @param when {@code today} o niente (il modulo con la scelta chiusa, che non la manda), {@code yesterday},
     *             {@code date}; altro e' rifiutato
     * @param day  il giorno del calendario, {@code 2026-11-13}: vince sulla scelta quando c'e', perche' senza script il
     *             calendario si vede sempre e l'atleta che l'ha scritto ha detto quel giorno
     */
    public LocalDate dayOfMeal(UUID userId, String when, String day) {
        return dayOfMeal(clock.dayOfEating(userId), when, day);
    }

    /** L'aritmetica di {@link #dayOfMeal(UUID, String, String)} su un oggi dato, cosi' che si provi a una data fissa. */
    public static LocalDate dayOfMeal(LocalDate today, String when, String day) {
        String chosen = when == null ? "" : when.strip();
        String written = day == null ? "" : day.strip();
        if (!chosen.isEmpty() && !List.of(TODAY, YESTERDAY, A_DATE).contains(chosen)) {
            return null;
        }
        LocalDate on;
        if (!written.isEmpty()) {
            try {
                on = LocalDate.parse(written);
            } catch (java.time.format.DateTimeParseException e) {
                return null;
            }
        } else if (A_DATE.equals(chosen)) {
            // «Scegli la data» senza una data: non si indovina quale.
            return null;
        } else {
            on = YESTERDAY.equals(chosen) ? today.minusDays(1) : today;
        }
        return on.isBefore(today.minusDays(DAYS_BACK)) || on.isAfter(today) ? null : on;
    }

    /**
     * Estimates a meal and logs it, on the day the athlete said ({@link #dayOfMeal}): today, or up to
     * {@link #DAYS_BACK} days back since 14/11.
     *
     * <p>The per-day ceiling is checked first, before the model is called: refusing after paying for
     * an estimate would spend the athlete's allowance to tell them they had run out of room. It counts
     * the day the meal goes on.
     *
     * @param text   what the athlete typed, such as "60g orzo, 150g pollo"; may be blank with photos
     * @param photos the plate, never stored — read on this request and gone when it ends
     * @param day    the day of eating it goes on, from {@link #dayOfMeal}: read once at the start of the request, so a
     *               meal sent at 03:59 stays on the evening it was sent from even when the estimate ends after 04:00
     * @return whether it was logged, or why not
     */
    public MealLogged log(UUID userId, String text, List<UploadedImage> photos, LocalDate day) {
        if (countOn(userId, day) >= MAX_ENTRIES_PER_DAY) {
            log.info("Nutrition log refused for user {}: at the daily entry ceiling", userId);
            return MealLogged.failed("nutrition.error.tooManyEntries");
        }

        // Before spending anything: has this athlete already told us what these words are worth?
        // The cheapest interaction is the one that does not happen, and a training diary is full of
        // repeats - the same breakfast, the same shake, the same 100 g of pasta.
        String key = reuseKey(text, photos);
        NutritionEntry known = key == null ? null : entries.lastMatching(userId, key).orElse(null);
        if (known != null) {
            store(userId, day, new MealEstimate(known.getDescription(), known.getKcal(),
                    known.getCarbsG(), known.getProteinG(), known.getFatG(),
                    null, itemsOf(userId, known)), key, known.getSource(), true);
            log.info("Nutrition entry reused for user {}, no interaction spent", userId);
            return MealLogged.ok();
        }

        // Outside any transaction: this is an HTTP call to a model and takes seconds.
        MealEstimate estimate = estimates.estimate(userId, text, photos);
        if (!estimate.isEstimated()) {
            return MealLogged.failed(estimate.messageKey() == null
                    ? "nutrition.error.notReadable" : estimate.messageKey());
        }

        NutritionSource source = photos == null || photos.isEmpty()
                ? NutritionSource.TEXT : NutritionSource.PHOTO;
        store(userId, day, estimate, key, source, false);
        return MealLogged.ok();
    }

    /**
     * The seven days of eating before this one, newest first.
     *
     * <p>One query for the whole span, grouped here. Every day in the window appears even when
     * nothing was logged on it: a gap in the list would read as a day the application lost, and a day
     * with nothing eaten is a fact about the week worth seeing.
     *
     * <p>Targets are the ones in force now rather than the ones in force then — this is a history of
     * what was eaten, and re-deriving each past day's targets from a profile that has since changed
     * would be an invention. The list carries amounts only, for that reason.
     */
    @Transactional(readOnly = true)
    public List<NutritionHistoryDay> recentDays(UUID userId) {
        LocalDate today = clock.dayOfEating(users.getProfile(userId));
        LocalDate from = today.minusDays(HISTORY_DAYS);
        Map<LocalDate, List<NutritionDay.Entry>> byDay =
                entries.findByUserIdAndLoggedOnBetweenOrderByLoggedOnDesc(
                                userId, from, today.minusDays(1))
                        .stream()
                        .collect(Collectors.groupingBy(NutritionEntry::getLoggedOn,
                                Collectors.mapping(NutritionService::toEntry, Collectors.toList())));

        List<NutritionHistoryDay> days = new ArrayList<>();
        for (int back = 1; back <= HISTORY_DAYS; back++) {
            LocalDate day = today.minusDays(back);
            days.add(NutritionHistoryDay.of(day, byDay.getOrDefault(day, List.of())));
        }
        return days;
    }

    /** How many days back the history reaches. A week: enough to see a pattern, short enough to read. */
    public static final int HISTORY_DAYS = 7;

    /**
     * Corrects what a meal was, and works out the figures again from it.
     *
     * <p>The athlete used to type the figures here, and the whole point of the pencil was that doing
     * so cost nothing. Davide: <i>"deve permettermi solo di modificare grammatura totale e testo, i
     * macro deve poi ricalcolarli lui. Nessuna modifica da solo i macro assunti se usa l'app apposta
     * per calcolarli"</i> — and the old design was inside out. Nobody knows what 150 g of grilled beef
     * is in grams of protein; knowing it is what this application is for. Asked for four numbers they
     * cannot produce, an athlete either invents them or stops using the pencil.
     *
     * <p><b>Not free any more, and not usually paid either.</b> The words go through the same reuse
     * check as a new meal, so correcting "150 g di pasta" to something this athlete has logged before
     * costs nothing at all. Only genuinely new words reach the model. That is the honest trade for
     * figures that are worked out rather than guessed by the person who wanted them corrected.
     *
     * <p>Nothing at all happens when the words did not change: the estimate on file is already the
     * estimate for those words, and re-asking would spend an interaction to be told the same thing.
     * That also makes an accidental open-and-save of the pencil free.
     *
     * <p>Found by {@code (id, userId)}, so an id from another athlete's log is simply not there and
     * this does nothing. What the athlete may change is the reading; the day it belongs to is not
     * theirs to move, or a correction could quietly carry a meal into another day's totals.
     *
     * <p>Deliberately not {@code @Transactional} as a whole, for the reason at the top of this class:
     * the estimate is an HTTP call taking seconds, and a database connection held open across it is
     * one another athlete cannot have. The write at the end takes its own.
     *
     * @return whether the correction went in, or an error key
     */
    public MealLogged correct(UUID userId, UUID entryId, MealCorrectionForm form) {
        NutritionEntry entry = entries.findByIdAndUserId(entryId, userId).orElse(null);
        if (entry == null) {
            return MealLogged.ok();
        }
        String text = form.cleanDescription(entry.getDescription());
        if (text.equals(entry.getDescription())) {
            return MealLogged.ok();
        }

        // The athlete's own answer for these words, if they have one already. Same rule and same
        // method as logging, so a correction and a fresh entry cannot disagree about what counts as
        // the same meal.
        String key = reuseKey(text, List.of());
        NutritionEntry known = key == null ? null : entries.lastMatching(userId, key).orElse(null);
        if (known != null) {
            rewrite(userId, entryId, key, new MealEstimate(known.getDescription(), known.getKcal(),
                    known.getCarbsG(), known.getProteinG(), known.getFatG(),
                    null, itemsOf(userId, known)), known.getSource(), true);
            log.info("Nutrition entry corrected for user {} from a known meal, nothing spent",
                    userId);
            return MealLogged.ok();
        }

        // Outside any transaction: this is an HTTP call to a model and takes seconds.
        MealEstimate estimate = estimates.estimate(userId, text, List.of());
        if (!estimate.isEstimated()) {
            // The row is left exactly as it was. A correction that cannot be estimated is better as
            // the old figures under the old words than as new words with nothing under them.
            return MealLogged.failed(estimate.messageKey() == null
                    ? "nutrition.error.notReadable" : estimate.messageKey());
        }
        rewrite(userId, entryId, key, estimate, NutritionSource.TEXT, false);
        log.info("Nutrition entry corrected and re-estimated for user {}", userId);
        return MealLogged.ok();
    }

    /**
     * Writes the corrected reading over the entry, and its foods over the foods it had (03/11).
     *
     * <p>Re-read rather than reusing the entity from before the model call: that one was loaded in a
     * persistence context that is long closed, and the row could have been deleted from another tab
     * while the estimate was in flight. Gone means gone — nothing is resurrected.
     *
     * <p>An explicit {@code save} and no {@code @Transactional}, for the reason written on
     * {@link #countOn}: this is called from {@link #correct} in this same class, so the annotation
     * would never reach the proxy that applies it and the mutation would be made on an entity nobody
     * is going to flush. The save carries its own transaction and is the whole write.
     */
    private void rewrite(UUID userId, UUID entryId, String key, MealEstimate figures,
            NutritionSource source, boolean reused) {

        entries.findByIdAndUserId(entryId, userId).ifPresent(entry -> {
            // The description is the estimate's and the key is the athlete's typed words, exactly as
            // in {@link #store}. The two differ on purpose: what is shown is what the model
            // understood the meal to be, since that is what the figures are for, and what is matched
            // on is what was typed, since that is what will be typed again.
            entry.reestimatedAs(figures.description(), key, figures.kcal(), figures.carbsG(),
                    figures.proteinG(), figures.fatG(), source, reused);
            entries.save(entry);
            // Gli alimenti di prima descrivevano le parole di prima: si sostituiscono, anche con nessuno.
            writeItems(userId, entryId, figures.items());
        });
    }

    /**
     * Gli alimenti di un pasto gia' stimato, per un pasto che ne riusa le cifre: le cifre e il loro dettaglio vanno
     * insieme, o il pasto riusato mostrerebbe un totale senza i pezzi che lo fanno.
     */
    private List<MealItem> itemsOf(UUID userId, NutritionEntry known) {
        return items.of(userId, List.of(known.getId())).getOrDefault(known.getId(), List.of());
    }

    /**
     * Scrive gli alimenti di un pasto appena salvato. <b>Gli alimenti non fanno mai fallire il pasto</b> (03/11): il pasto
     * e' gia' scritto con il suo totale, e un errore qui lo lascia senza elenco - il foglio non mostra niente di nuovo,
     * come per un pasto di prima - invece di diventare una pagina d'errore sopra a un pasto registrato.
     */
    private void writeItems(UUID userId, UUID entryId, List<MealItem> found) {
        try {
            items.replace(userId, entryId, found);
        } catch (org.springframework.dao.DataAccessException e) {
            log.warn("Meal items not written for user {}: {}", userId, e.getClass().getSimpleName());
        }
    }

    /**
     * The key a typed meal is remembered under, or null when there is nothing to remember it by.
     *
     * <p>Null for a photograph: two plates that photograph alike are not the same meal, and there are
     * no words to compare. Null for blank text. Otherwise lower case, one space between words, and
     * accents folded away — so "100g di pasta al ragù", "100G DI PASTA AL RAGU" and the same thing
     * with a double space are one question asked three times.
     *
     * <p>Folding accents is worth the two lines: this is an application used in Italian, where the
     * same word is routinely typed with and without them, and a cache that misses on "ragù" versus
     * "ragu" would miss on a large share of real repeats.
     *
     * <p>This is the only implementation of the rule. Nothing in SQL recomputes it — see V32, which
     * deliberately does not backfill — so it can be changed here without two definitions drifting.
     */
    static String reuseKey(String text, List<UploadedImage> photos) {
        if (photos != null && !photos.isEmpty()) {
            return null;
        }
        String typed = text == null ? "" : text.strip();
        if (typed.isEmpty()) {
            return null;
        }
        String folded = java.text.Normalizer.normalize(typed, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        String key = folded.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
        return key.length() > MAX_KEY_LENGTH ? key.substring(0, MAX_KEY_LENGTH) : key;
    }

    /** As long as the column, so a long description cannot fail the insert on the key alone. */
    private static final int MAX_KEY_LENGTH = 300;

    /**
     * Deliberately not {@code @Transactional}, and neither is {@link #store}.
     *
     * <p>Both are called from {@link #log} in this same class, so the annotation would never reach
     * the proxy that applies it — decoration, not a transaction. This codebase has shipped that bug
     * twice already. Neither needs one: a single repository call carries its own.
     */
    private long countOn(UUID userId, LocalDate day) {
        return entries.countByUserIdAndLoggedOn(userId, day);
    }

    private void store(UUID userId, LocalDate day, MealEstimate estimate, String key, NutritionSource source,
            boolean reused) {
        UUID id = ids.newId();
        entries.save(new NutritionEntry(id, userId, day,
                estimate.description(), key, estimate.kcal(), estimate.carbsG(),
                estimate.proteinG(), estimate.fatG(), source, reused));
        if (!estimate.items().isEmpty()) {
            writeItems(userId, id, estimate.items());
        }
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
                entry.getCarbsG(), entry.getProteinG(), entry.getFatG(),
                entry.getSource(), entry.isReused(), entry.getCreatedAt());
    }
}
