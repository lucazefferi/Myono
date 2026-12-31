package app.myono.service;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.DistanceProgress;
import app.myono.dto.StoryCard;
import app.myono.dto.StoryFacts;
import app.myono.exception.NotFoundException;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.StoryFactsRepository;

/**
 * Turns one workout into the words and numbers a share card prints.
 *
 * <p><b>Why the formatting happens here and not in the browser.</b> The card is painted on a
 * canvas, so the last thing to touch these figures is a script — and a script that divides, rounds
 * or converts is a second place where a pace can come out different from the one on the workout's
 * own page. The application already paid for that once: dividing an elapsed duration by a distance
 * told an athlete they had raced at 5:11 when they had run 4:49. So the server sends strings and
 * the script paints them, which is the same rule the coach's prompt follows.
 *
 * <p><b>Two or three figures, never a fixed three.</b> A walk with no measured pace, or a gym
 * session finished before the calorie estimate existed, has one fewer, and the card centres what
 * it has. A column reading "—" on a picture somebody is about to post is worse than no column.
 */
@Service
public class StoryCardService {

    /** The units are written the same way in every language the application speaks. */
    private static final String KM = " km";
    private static final String PER_KM = "/km";
    private static final String KG = " kg";
    private static final String KCAL = " kcal";

    /** Le colonne di una cartolina: al più tre, e una che arriva prende il posto di una che manca. */
    private static final int MAX_STATS = 3;

    private final StoryFactsRepository facts;
    private final ActivityQueryRepository activities;
    private final MessageSource messages;
    private final MuscleWork muscles;

    public StoryCardService(StoryFactsRepository facts, ActivityQueryRepository activities,
            MessageSource messages, MuscleWork muscles) {
        this.facts = facts;
        this.activities = activities;
        this.messages = messages;
        this.muscles = muscles;
    }

    /**
     * A gym workout with the volume its muscle map says (23/12, Luca: «Conta il volume più alto sempre»): the story said
     * 8.149 kg, the sum of the written loads, and the page of the same workout 11.539. Without a map the sum stays.
     */
    private StoryFacts withTheMapsVolume(StoryFacts found, UUID userId) {
        if (!found.gym()) {
            return found;
        }
        return muscles.ofActivity(userId, found.activityId())
                .map(map -> found.withVolume((int) Math.min(Integer.MAX_VALUE, map.totalKg()))).orElse(found);
    }

    /** The activity a story opens on: the id itself, or the activity of the gym session behind a history row. */
    @Transactional(readOnly = true)
    public java.util.Optional<UUID> activityOf(UUID id, UUID userId) {
        return facts.find(id, userId).map(StoryFacts::activityId);
    }

    /**
     * The card for one workout of either kind.
     *
     * @throws NotFoundException when the workout does not exist <em>or</em> belongs to somebody
     *     else — the two collapse into one answer on purpose, so a changed id in the address bar
     *     cannot confirm that another athlete's workout exists
     */
    @Transactional(readOnly = true)
    public StoryCard card(UUID id, UUID userId, Locale locale) {
        StoryFacts found = withTheMapsVolume(facts.find(id, userId)
                .orElseThrow(() -> new NotFoundException("No workout " + id + " to share")), userId);

        return new StoryCard(
                found.gym() ? gymStats(found, locale) : activityStats(found, locale),
                // L'allenamento, non l'id che e' arrivato: una riga dello storico passa quello della seduta, e i record
                // sono degli allenamenti - un 10 km da record corso col telefono non aveva mai la corona.
                !found.gym() && isPersonalBest(found.activityId(), userId), racing(found, locale));
    }

    /**
     * The figures of the Racing card (22/12, Luca: «Racing, al posto della carta App», «Anche le corsa e altri sport»): the one
     * that counts first and big - the distance, or what a gym workout lifted, or the time when there is neither - then the time,
     * the pace or the exercises, and the calories. A figure the workout does not have is left out.
     */
    private List<StoryCard.Stat> racing(StoryFacts found, Locale locale) {
        List<StoryCard.Stat> figures = new ArrayList<>(4);
        if (isSome(found.distanceMeters())) {
            figures.add(stat("story.label.distance", kilometres(found.distanceMeters(), locale), locale));
        } else if (isSome(found.volumeKg())) {
            figures.add(stat("story.label.volume", kilos(found.volumeKg(), locale), locale));
        }
        if (isSome(found.durationSeconds())) {
            figures.add(stat("story.label.time", DistanceProgress.clock(found.durationSeconds()), locale));
        }
        if (isSome(found.paceSecondsPerKm())) {
            figures.add(stat("story.label.pace", DistanceProgress.clock((int) Math.round(found.paceSecondsPerKm())) + PER_KM, locale));
        } else if (found.gym() && isSome(found.exercisesDone())) {
            figures.add(stat("story.label.exercises", String.valueOf(found.exercisesDone()), locale));
        }
        if (isSome(found.calories())) {
            figures.add(stat("story.label.calories", found.calories() + KCAL, locale));
        }
        return figures;
    }

    private static boolean isSome(Number figure) {
        return figure != null && figure.doubleValue() > 0;
    }

    /**
     * Time, sets, volume: what a gym session really knows of itself.
     *
     * <p><b>The volume takes the place of the calories</b>, which stay only where there is no volume: at most three columns, so
     * one gives way. The calories of a session are an estimate from time and body weight, the volume is measured set by set, and
     * it is the number a lifter posts. A bodyweight session has none, and zero is never printed.
     */
    private List<StoryCard.Stat> gymStats(StoryFacts found, Locale locale) {
        List<StoryCard.Stat> stats = new ArrayList<>(3);
        if (found.durationSeconds() != null && found.durationSeconds() > 0) {
            stats.add(stat("story.label.time", DistanceProgress.clock(found.durationSeconds()), locale));
        }
        if (found.setsDone() != null && found.setsDone() > 0) {
            stats.add(stat("story.label.sets", String.valueOf(found.setsDone()), locale));
        }
        if (found.volumeKg() != null && found.volumeKg() > 0) {
            stats.add(stat("story.label.volume", kilos(found.volumeKg(), locale), locale));
        } else if (found.calories() != null && found.calories() > 0) {
            stats.add(stat("story.label.calories", found.calories() + KCAL, locale));
        }
        return List.copyOf(stats);
    }

    /**
     * «7.082 kg» in italiano e «7,082 kg» in inglese.
     *
     * <p>Il separatore segue la lingua dell'atleta, come già fanno i chilometri qui sotto: una
     * cartolina che scrive il numero all'altro modo sembra di qualcun altro. E senza decimali — i
     * mezzi chili dei manubri contano nella somma e non si leggono su una fotografia.
     */
    private static String kilos(int kg, Locale locale) {
        return NumberFormat.getIntegerInstance(locale).format(kg) + KG;
    }

    /**
     * Distance, time, pace: what a run, a ride or a swim arrives with.
     *
     * <p><b>E le calorie nel posto che resta</b> (15/11, Luca, sulle attività scritte a mano: <i>«devono anche mostrare
     * le calorie consumate [...] Idem la card condivisibile»</i>). Un «Motocross» o una palestra scritti a mano non hanno
     * distanza né passo, e la cartolina diceva il solo tempo. Le colonne restano al più tre, come per la palestra: le
     * calorie entrano dove manca una colonna, e non spingono fuori il passo di una corsa, che è misurato. Zero non è una
     * colonna, e senza peso nel profilo le calorie non ci sono.
     */
    private List<StoryCard.Stat> activityStats(StoryFacts found, Locale locale) {
        List<StoryCard.Stat> stats = new ArrayList<>(3);
        if (found.distanceMeters() != null && found.distanceMeters() > 0) {
            stats.add(stat("story.label.distance", kilometres(found.distanceMeters(), locale), locale));
        }
        if (found.durationSeconds() != null && found.durationSeconds() > 0) {
            stats.add(stat("story.label.time", DistanceProgress.clock(found.durationSeconds()), locale));
        }
        if (found.paceSecondsPerKm() != null && found.paceSecondsPerKm() > 0) {
            stats.add(stat("story.label.pace",
                    DistanceProgress.clock((int) Math.round(found.paceSecondsPerKm())) + PER_KM, locale));
        }
        if (stats.size() < MAX_STATS && found.calories() != null && found.calories() > 0) {
            stats.add(stat("story.label.calories", found.calories() + KCAL, locale));
        }
        return List.copyOf(stats);
    }

    /**
     * "10,00 km" in Italian and "10.00 km" in English: two decimals on every card of the story since 31/12 («7,00»).
     *
     * <p>The separator follows the athlete's language, exactly as the same figure does on the
     * history page — a card that writes it the other way round looks like somebody else's.
     */
    private static String kilometres(double meters, Locale locale) {
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return format.format(meters / 1000.0) + KM;
    }

    /**
     * Whether this workout is the athlete's fastest at a classic distance.
     *
     * <p>One statement over the account, the same one the history page uses to put the crown on a
     * row: an athlete with a thousand activities has at most four records, and the window functions
     * do the counting in the database. Asking "is this one of them" by id is a lookup in a map of
     * four, not a query of its own.
     */
    private boolean isPersonalBest(UUID activityId, UUID userId) {
        return activities.personalBests(userId).containsKey(activityId);
    }

    private StoryCard.Stat stat(String key, String value, Locale locale) {
        return new StoryCard.Stat(messages.getMessage(key, null, locale), value);
    }
}
