package app.myono.service;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.event.ActivityImportedEvent;
import app.myono.model.SportType;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.TrashRepository;
import app.myono.util.SlicedPurge;

/**
 * Il Cestino (20/11, Davide: «per sbaglio ho cancellato una seduta e ho perso tonnellaggio e serie eseguite», poi «una voce a
 * parte nel menu laterale, chiamarla cestino, in cui si memorizza tutto ciò che è stato eliminato negli ultimi 30 giorni»).
 *
 * <p>Ogni eliminazione che l'atleta chiede - un allenamento, dalla home, dallo storico o dalla sua pagina; un pasto; una
 * scheda; il piano alimentare - passa da qui: le righe si copiano ({@link TrashRepository#capture}), poi si eliminano con il
 * metodo di sempre, nella stessa transazione, e la copia diventa una riga del Cestino. Se l'eliminazione non avviene (una
 * scheda usata da un piano aperto), la copia non si scrive. Le eliminazioni che non chiede l'atleta - la seduta dimenticata
 * aperta, la scheda scritta due volte da un doppio tocco, i dati di un consenso ritirato, l'account - non passano di qui:
 * vanno via come prima.
 *
 * <p>Il ripristino rimette le righe com'erano e annuncia gli allenamenti come arrivati ({@code ActivityImportedEvent}): la
 * seduta in programma che chiudevano si richiude, la home e i riquadri del coach si riscrivono. Una scheda rimessa ha gli
 * esercizi già letti, e non chiede niente al modello. Dopo {@link #KEPT_DAYS} giorni la pulizia della notte la toglie.
 *
 * <p><b>I piani di allenamento no</b>, di proposito (Davide, 20/11: «Piani di allenamento eliminiamolo»): un piano scrive
 * le sue sedute nel calendario, e rimesso dopo giorni si sovrapporrebbe a quello aperto nel frattempo.
 */
@Service
public class TrashService {

    private static final Logger log = LoggerFactory.getLogger(TrashService.class);

    /** Quanto resta una cosa eliminata, prima che la notte la tolga. Lo dicono la pagina, la frase e l'informativa. */
    public static final int KEPT_DAYS = 30;

    /** Quante righe mostra la pagina: un tetto contro un elenco senza fondo, non una pagina dell'elenco. */
    public static final int MOST_SHOWN = 200;

    /** I quattro tipi, come stanno nella colonna {@code kind} (V242). */
    public enum Kind { WORKOUT, MEAL, CARD, DIET_PLAN }

    /** Com'è andato un «Ripristina». */
    public enum Restored {
        /** Tornato com'era. */
        DONE,
        /** Non c'è più nel Cestino: già ripristinato, eliminato, o passati i trenta giorni. */
        GONE,
        /** C'è già di nuovo: lo stesso allenamento rimandato dal telefono dopo l'eliminazione. */
        ALREADY_BACK,
        /** Il piano alimentare: ce n'è un altro, e due non stanno insieme. */
        ANOTHER_PLAN,
        /**
         * C'è già un allenamento della stessa disciplina a meno di un'ora (revisione del 20/11): ripristinato, sarebbero due
         * righe che la regola dell'ora ({@code DuplicateWorkoutMerge.SAME_DISCIPLINE_WINDOW}) vuole una sola.
         */
        SAME_HOUR,
        /** Un altro vincolo l'ha fermato: niente è cambiato, e il nome del vincolo è nel registro. */
        FAILED
    }

    /** Una riga della pagina. */
    public record Entry(UUID id, Kind kind, String title, String summary, Instant happenedAt, Instant deletedAt,
            long daysLeft) {
    }

    private final TrashRepository trash;
    private final ActivityService activities;
    private final ActivitySourceRepository sources;
    private final WorkoutSessionService sessions;
    private final NutritionService nutrition;
    private final TrainingPlanService plans;
    private final DietPlanStore dietPlans;
    private final DashboardService dashboard;
    private final ApplicationEventPublisher events;
    private final MessageSource messages;
    private final TransactionTemplate transactions;

    public TrashService(TrashRepository trash, ActivityService activities, ActivitySourceRepository sources,
            WorkoutSessionService sessions, NutritionService nutrition, TrainingPlanService plans, DietPlanStore dietPlans,
            DashboardService dashboard, ApplicationEventPublisher events, MessageSource messages,
            PlatformTransactionManager transactionManager) {
        this.trash = trash;
        this.activities = activities;
        this.sources = sources;
        this.sessions = sessions;
        this.nutrition = nutrition;
        this.plans = plans;
        this.dietPlans = dietPlans;
        this.dashboard = dashboard;
        this.events = events;
        this.messages = messages;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    // ---------- buttare ----------

    /**
     * Un allenamento eliminato dalla home o dalla sua pagina: la riga dello storico e la seduta dell'app dietro, se c'è.
     *
     * @return l'id della riga del Cestino, o vuoto se l'allenamento non c'era (o non era dell'atleta)
     */
    @Transactional
    public Optional<UUID> throwAwayActivity(UUID userId, UUID activityId) {
        TrashRepository.WorkoutFacts facts;
        UUID session = sources.sessionBehind(userId, activityId).orElse(null);
        facts = trash.workoutFacts(userId, activityId, session);
        if (facts == null) {
            return Optional.empty();
        }
        String payload = merged(trash.capture(TrashRepository.ACTIVITY, List.of(activityId)),
                session == null ? null : trash.capture(TrashRepository.SESSION, List.of(session)));
        activities.delete(activityId, userId);
        return Optional.of(keep(userId, Kind.WORKOUT, facts, payload));
    }

    /**
     * Una seduta eliminata dallo storico: la seduta dell'app e la sua riga dello storico. Se la riga sopravvive - un orologio
     * fuso con lei - la copia la tiene com'era, con l'osservazione dell'app, e il ripristino la rimette così.
     */
    @Transactional
    public Optional<UUID> throwAwaySession(UUID userId, UUID sessionId) {
        UUID activity = activities.activityOfSession(userId, sessionId).orElse(null);
        TrashRepository.WorkoutFacts facts = trash.workoutFacts(userId, activity, sessionId);
        if (facts == null) {
            return Optional.empty();
        }
        String payload = merged(activity == null ? null : trash.capture(TrashRepository.ACTIVITY, List.of(activity)),
                trash.capture(TrashRepository.SESSION, List.of(sessionId)));
        if (!sessions.delete(userId, sessionId)) {
            return Optional.empty();
        }
        return Optional.of(keep(userId, Kind.WORKOUT, facts, payload));
    }

    /** Un pasto, con i suoi alimenti. */
    @Transactional
    public Optional<UUID> throwAwayMeal(UUID userId, UUID entryId) {
        Optional<TrashRepository.MealFacts> facts = trash.mealFacts(userId, entryId);
        if (facts.isEmpty()) {
            return Optional.empty();
        }
        String payload = trash.capture(TrashRepository.MEAL, List.of(entryId));
        if (!nutrition.delete(userId, entryId)) {
            return Optional.empty();
        }
        Locale locale = LocaleContextHolder.getLocale();
        TrashRepository.MealFacts meal = facts.get();
        String summary = meal.kcal() == null ? null : say("trash.kcal", locale, whole(meal.kcal(), locale));
        return Optional.of(save(userId, Kind.MEAL, cut(meal.description()), summary, meal.writtenAt(), payload));
    }

    /**
     * Una scheda, con esercizi, serie e blocchi.
     *
     * @return vuoto anche quando la scheda non si elimina perché un piano aperto la usa: il chiamante lo dice
     */
    @Transactional
    public Optional<UUID> throwAwayCard(UUID userId, UUID planId) {
        Optional<TrashRepository.CardFacts> facts = trash.cardFacts(userId, planId);
        if (facts.isEmpty()) {
            return Optional.empty();
        }
        String payload = trash.capture(TrashRepository.CARD, List.of(planId));
        if (!plans.delete(userId, planId)) {
            return Optional.empty();
        }
        Locale locale = LocaleContextHolder.getLocale();
        TrashRepository.CardFacts card = facts.get();
        List<String> bits = new ArrayList<>();
        bits.add(sportName(card.sport(), locale));
        if (card.exercises() > 0) {
            bits.add(say("trash.exercises", locale, card.exercises()));
        }
        if (card.sets() > 0) {
            bits.add(say("trash.sets", locale, card.sets()));
        }
        return Optional.of(save(userId, Kind.CARD, cut(card.name()), String.join(" · ", bits), null, payload));
    }

    /** Il piano alimentare (le sue righe: di solito una). */
    @Transactional
    public Optional<UUID> throwAwayDietPlan(UUID userId) {
        TrashRepository.DietFacts facts = trash.dietFacts(userId);
        if (facts.ids().isEmpty()) {
            return Optional.empty();
        }
        String payload = trash.capture(TrashRepository.DIET_PLAN, facts.ids());
        dietPlans.forget(userId);
        Locale locale = LocaleContextHolder.getLocale();
        String summary = facts.kcal() == null ? null : say("trash.dietKcal", locale, whole(facts.kcal(), locale));
        return Optional.of(save(userId, Kind.DIET_PLAN, say("trash.dietTitle", locale), summary, facts.writtenAt(),
                payload));
    }

    // ---------- leggere ----------

    @Transactional(readOnly = true)
    public List<Entry> list(UUID userId) {
        Instant now = Instant.now();
        return trash.list(userId, since(now), MOST_SHOWN).stream()
                .map(item -> new Entry(item.id(), Kind.valueOf(item.kind()), item.title(), item.summary(),
                        item.happenedAt(), item.deletedAt(), daysLeft(item.deletedAt(), now)))
                .toList();
    }

    /** I giorni che restano a una cosa eliminata in {@code deletedAt}: trenta il giorno stesso, mai meno di uno. */
    static long daysLeft(Instant deletedAt, Instant now) {
        long gone = Duration.between(deletedAt, now).toDays();
        return Math.max(1, KEPT_DAYS - gone);
    }

    // ---------- ripristinare e svuotare ----------

    /**
     * Rimette una cosa eliminata com'era. Tutto o niente: una violazione di un vincolo annulla il ripristino intero e la
     * riga resta nel Cestino. Una chiave doppia su un allenamento è lo stesso allenamento rimandato dal telefono dopo
     * l'eliminazione ({@link Restored#ALREADY_BACK}); ogni altra violazione è un «non ripristinato» ({@link Restored#FAILED}),
     * non una frase sul telefono che non c'entra. E un allenamento con accanto un altro della stessa disciplina a meno di
     * un'ora non torna ({@link Restored#SAME_HOUR}).
     */
    public Restored restore(UUID userId, UUID itemId) {
        java.util.concurrent.atomic.AtomicReference<Kind> what = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            Restored done = transactions.execute(status -> {
                var taken = trash.takeForRestore(userId, itemId, since(Instant.now()));
                if (taken.isEmpty()) {
                    return Restored.GONE;
                }
                Kind kind = Kind.valueOf(taken.get().getKey());
                what.set(kind);
                String payload = taken.get().getValue();
                if (kind == Kind.DIET_PLAN && trash.dietPlansOf(userId) > 0) {
                    return Restored.ANOTHER_PLAN;
                }
                trash.restore(userId, payload);
                if (kind == Kind.WORKOUT && trash.sameDisciplineWithinTheHour(userId, trash.idsIn(payload, "activities"),
                        DuplicateWorkoutMerge.SAME_DISCIPLINE_WINDOW)) {
                    status.setRollbackOnly();
                    return Restored.SAME_HOUR;
                }
                trash.delete(userId, itemId);
                if (kind == Kind.WORKOUT) {
                    // Come un allenamento arrivato: la seduta in programma si richiude, la cache e i riquadri si rifanno.
                    trash.idsIn(payload, "activities")
                            .forEach(activity -> events.publishEvent(new ActivityImportedEvent(userId, activity)));
                }
                return Restored.DONE;
            });
            if (done == Restored.DONE) {
                dashboard.invalidate(userId);
                log.info("Restored bin item {} for user {}", itemId, userId);
            }
            return done == null ? Restored.GONE : done;
        } catch (org.springframework.dao.DuplicateKeyException alreadyThere) {
            if (what.get() == Kind.WORKOUT) {
                // Due valori e non tre: con l'array dei parametri l'analisi dei log li considera tutti sporchi (spotbugs-exclude).
                log.info("Bin item {} for user {} not restored: it is already back", itemId, userId);
                return Restored.ALREADY_BACK;
            }
            log.warn("Bin item {} not restored: {}", itemId, constraintOf(alreadyThere));
            return Restored.FAILED;
        } catch (DataIntegrityViolationException refused) {
            log.warn("Bin item {} not restored: {}", itemId, constraintOf(refused));
            return Restored.FAILED;
        }
    }

    /**
     * Che vincolo ha fermato un ripristino, come SQLSTATE (23502 un NOT NULL, 23503 una chiave esterna, 23505 un doppio, 23514
     * un CHECK), e mai il messaggio: quello porta i valori della riga.
     */
    private static String constraintOf(DataIntegrityViolationException refused) {
        Throwable cause = refused.getMostSpecificCause();
        return cause instanceof java.sql.SQLException sql && sql.getSQLState() != null
                ? "SQLSTATE " + sql.getSQLState() : cause.getClass().getSimpleName();
    }

    /** «Svuota il cestino». */
    @Transactional
    public int empty(UUID userId) {
        int gone = trash.deleteAll(userId);
        log.info("Emptied the bin of user {}: {} item(s)", userId, gone);
        return gone;
    }

    /**
     * La pulizia della notte: le copie più vecchie di {@link #KEPT_DAYS} giorni, a fette ({@link SlicedPurge}), come il
     * registro delle chiamate. Qui e non in {@code NightlyJobs} perché è del Cestino, e l'ora si sposta con
     * {@code app.trash.purge-cron}. Una fetta rimasta indietro si dice nel registro, e riprende la notte dopo.
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "${app.trash.purge-cron:0 35 3 * * *}",
            zone = "Europe/Rome")
    public void purgeAtNight() {
        purge();
    }

    /** {@link #purgeAtNight}, con quello che ha tolto: per le prove. */
    public SlicedPurge.Outcome purge() {
        Instant before = since(Instant.now());
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> trash.purgeSlice(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} bin items older than {} days", outcome.removed(), KEPT_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("Bin purge stopped with items older than {} days still there; it resumes tomorrow", KEPT_DAYS);
        }
        return outcome;
    }

    // ---------- il resto ----------

    private static Instant since(Instant now) {
        return now.minus(Duration.ofDays(KEPT_DAYS));
    }

    private UUID keep(UUID userId, Kind kind, TrashRepository.WorkoutFacts facts, String payload) {
        Locale locale = LocaleContextHolder.getLocale();
        String sport = sportName(facts.sport(), locale);
        String title = facts.title() == null || facts.title().isBlank() || facts.title().equalsIgnoreCase(sport)
                ? sport : sport + " · " + facts.title();
        List<String> bits = new ArrayList<>();
        if (facts.durationSeconds() != null && facts.durationSeconds() > 0) {
            bits.add(clock(facts.durationSeconds()));
        }
        if (facts.distanceMeters() != null && facts.distanceMeters().signum() > 0) {
            NumberFormat km = NumberFormat.getNumberInstance(locale);
            km.setMinimumFractionDigits(1);
            km.setMaximumFractionDigits(1);
            bits.add(say("trash.km", locale, km.format(facts.distanceMeters().doubleValue() / 1000.0)));
        }
        if (facts.sets() > 0) {
            bits.add(say("trash.sets", locale, facts.sets()));
        }
        if (facts.tonnageKg() != null && facts.tonnageKg().signum() > 0) {
            bits.add(say("trash.tonnage", locale, whole(facts.tonnageKg().intValue(), locale)));
        }
        return save(userId, kind, cut(title), bits.isEmpty() ? null : String.join(" · ", bits), facts.startedAt(),
                payload);
    }

    private UUID save(UUID userId, Kind kind, String title, String summary, Instant happenedAt, String payload) {
        UUID id = UUID.randomUUID();
        trash.save(id, userId, kind.name(), title, summary, happenedAt, payload);
        log.info("Kept a deleted {} in the bin for user {} as {}", kind, userId, id);
        return id;
    }

    /** Due copie in una: la riga dello storico e la seduta, nello stesso documento, nell'ordine in cui si rimettono. */
    static String merged(String first, String second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        // Le due copie hanno la stessa forma: {"tables":[...],"links":[...]}. Si uniscono gli elenchi.
        String firstTables = first.substring(first.indexOf('[') + 1, first.indexOf("],\"links\":["));
        String firstLinks = first.substring(first.indexOf("],\"links\":[") + 11, first.length() - 2);
        String secondTables = second.substring(second.indexOf('[') + 1, second.indexOf("],\"links\":["));
        String secondLinks = second.substring(second.indexOf("],\"links\":[") + 11, second.length() - 2);
        return "{\"tables\":[" + join(firstTables, secondTables) + "],\"links\":[" + join(firstLinks, secondLinks) + "]}";
    }

    private static String join(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : a + "," + b;
    }

    private String sportName(String sport, Locale locale) {
        SportType type = SportType.normalize(sport);
        return messages.getMessage("sport." + type.name().toLowerCase(Locale.ROOT), null, type.name(), locale);
    }

    private String say(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }

    private static String whole(int value, Locale locale) {
        return NumberFormat.getIntegerInstance(locale).format(value);
    }

    /** La durata come la scrive un orologio: «1:15:53», o «48:10» sotto l'ora. */
    static String clock(int seconds) {
        int h = seconds / 3600;
        int m = seconds % 3600 / 60;
        int s = seconds % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) : String.format(Locale.ROOT, "%d:%02d", m, s);
    }

    /** Il nome nella colonna, al più 120 caratteri. */
    private static String cut(String text) {
        String clean = text == null ? "" : text.strip();
        return clean.length() <= 120 ? clean : clean.substring(0, 119) + "…";
    }
}
