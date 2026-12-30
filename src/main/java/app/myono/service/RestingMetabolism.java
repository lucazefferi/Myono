package app.myono.service;

import java.time.LocalDate;
import java.time.Period;

import app.myono.dto.AthleteProfile;
import app.myono.model.Sex;

/**
 * What a body costs to keep running, before anything is done with it: Mifflin-St Jeor.
 *
 * <p>Its own class because two very different figures are built on it and neither may hold its own
 * copy. The nutrition page uses it as the floor a day's target is raised from. The workout estimate
 * uses it as the unit a MET is a multiple <em>of</em> — which is what lets a manually entered
 * session's calories depend on age, height and sex rather than on weight alone.
 *
 * <p>That second use is worth stating, because the usual MET equation hides it. {@code kcal/min =
 * MET × 3.5 × kg / 200} treats 3.5 ml O₂ per kg per minute as everybody's resting rate — a
 * population average standing in for a person. A MET is by definition a multiple of resting
 * metabolism, so multiplying the athlete's own resting rate is the same equation with the average
 * taken out of it: a 60-year-old woman of 55 kg and a 25-year-old man of 90 kg stop being charged
 * the same rate per kilo for the same hour.
 *
 * <p>Defaults where a figure is missing, and only where the alternative is no answer at all. Height
 * and age fall back; weight does not, because it is the term the whole formula turns on and a
 * default weight is somebody else's body.
 */
public final class RestingMetabolism {

    /** Minutes in a day, for turning a daily figure into a per-minute one. */
    private static final double MINUTES_PER_DAY = 1440;

    /** Stand-ins used only when the profile has not been filled in; see the class note. */
    private static final int DEFAULT_HEIGHT_CM = 175;
    private static final int DEFAULT_AGE = 35;

    private RestingMetabolism() {
    }

    /**
     * Resting energy expenditure in kcal a day, or null without a weight.
     *
     * @param profile the athlete; a null weight means no honest answer, and null is that answer
     */
    public static Double kcalPerDay(AthleteProfile profile) {
        if (profile == null || profile.weightKg() == null) {
            return null;
        }
        double weight = profile.weightKg().doubleValue();
        double height = profile.heightCm() == null
                ? DEFAULT_HEIGHT_CM : profile.heightCm().doubleValue();
        return 10 * weight + 6.25 * height - 5 * ageOf(profile.birthDate()) + sexConstant(profile);
    }

    /** The same figure by the minute, which is the unit a MET multiplies. */
    public static Double kcalPerMinute(AthleteProfile profile) {
        Double daily = kcalPerDay(profile);
        return daily == null ? null : daily / MINUTES_PER_DAY;
    }

    /*
     * ---------- la base del giorno, e le calorie di un allenamento in due unita' ----------
     *
     * "Non conviene sommare anche noi il basale, per avere lo standard di cio' che fanno gli altri?
     * Nel monitor nutrizionale si tiene presente?" - con il riepilogo di Garmin del 22 settembre:
     * 302 attive + 2187 a riposo = 2489 totali, e la seduta di pesi a 364 "calorie totali".
     *
     * Garmin tiene due numeri e li somma: il RIPOSO, una base fissa che e' il metabolismo a riposo
     * per la vita di tutti i giorni (le sue 2187 sono Mifflin per 1,2 circa), e le calorie ATTIVE,
     * quelle in piu' che costa muoversi. Il totale di un allenamento e' le sue attive piu' il riposo
     * dei suoi minuti. Qui si fa lo stesso, in un posto solo:
     *
     *  - il RIPOSO di un minuto e' Mifflin per 1,2 diviso i minuti del giorno: la base di Garmin, e
     *    il ponte fra le due unita' qui sotto. L'obiettivo del monitor NON e' questo: resta Mifflin
     *    per il fattore delle sedute settimanali dichiarate, deciso cosi' - "fattore di attivita' in
     *    base a quanti allenamenti settimanali ha dichiarato l'utente" (vedi NutritionTargets);
     *  - le calorie di un allenamento si SALVANO TOTALI, come le da' un orologio, e si mostrano
     *    totali sulla carta: cosi' si confrontano con Garmin senza fare conti;
     *  - il monitor ne usa le ATTIVE: il totale meno il riposo dei minuti dell'allenamento. Il riposo
     *    e' gia' nell'obiettivo, e sommarlo di nuovo vorrebbe dire contarlo due volte - quello che
     *    succedeva con le 364 di Garmin, che entravano nel monitor intere.
     */

    /** Il riposo della vita di tutti i giorni, come multiplo del metabolismo a riposo: quello di Garmin. */
    public static final double DAILY_LIFE_FACTOR = 1.2;

    /**
     * The movement a day's target already holds: the activity factor of the profile beyond the resting of an ordinary day.
     * Active calories up to here are inside the target, and only what goes past it raises it ({@code CalorieBalance}, 30/12).
     */
    public static int movementInTheTarget(AthleteProfile profile) {
        Double resting = kcalPerDay(profile);
        return resting == null ? 0
                : (int) Math.round(resting * Math.max(0, profile.activityFactor() - DAILY_LIFE_FACTOR));
    }

    /** Il riposo al minuto: quello che costa un minuto di un allenamento anche da fermi. */
    public static Double baseKcalPerMinute(AthleteProfile profile) {
        Double resting = kcalPerDay(profile);
        return resting == null ? null : resting * DAILY_LIFE_FACTOR / MINUTES_PER_DAY;
    }

    /**
     * Da calorie attive a totali: le attive piu' la base per la durata. Le attive da sole quando la
     * base non si puo' calcolare o la durata non c'e'.
     */
    public static Integer totalKcal(Integer activeKcal, Integer durationSeconds,
            AthleteProfile profile) {
        Double perMinute = baseKcalPerMinute(profile);
        if (activeKcal == null || perMinute == null || durationSeconds == null || durationSeconds <= 0) {
            return activeKcal;
        }
        return (int) Math.round(activeKcal + perMinute * durationSeconds / 60.0);
    }

    /**
     * Da calorie totali ad attive: il totale meno la base per la durata, mai sotto zero. Il totale
     * da solo quando la base non si puo' calcolare o la durata non c'e' - meglio un numero un po'
     * alto che un allenamento che non costa niente.
     */
    public static Integer activeKcal(Integer totalKcal, Integer durationSeconds,
            AthleteProfile profile) {
        Double perMinute = baseKcalPerMinute(profile);
        if (totalKcal == null || perMinute == null || durationSeconds == null || durationSeconds <= 0) {
            return totalKcal;
        }
        return (int) Math.max(0, Math.round(totalKcal - perMinute * durationSeconds / 60.0));
    }

    /**
     * The Mifflin-St Jeor constant: +5 for a man, −161 for a woman.
     *
     * <p>The midpoint when sex is unstated, which is what this application used for everybody before
     * the question existed. The gap is 166 kcal a day — more than the meal somebody would skip to
     * hit a target — which is why it is asked rather than averaged away.
     */
    private static double sexConstant(AthleteProfile profile) {
        if (profile.sex() == null) {
            return -78;
        }
        return profile.sex() == Sex.MALE ? 5 : -161;
    }

    static int ageOf(LocalDate birthDate) {
        if (birthDate == null) {
            return DEFAULT_AGE;
        }
        int years = Period.between(birthDate, LocalDate.now()).getYears();
        return years > 0 && years < 120 ? years : DEFAULT_AGE;
    }
}
