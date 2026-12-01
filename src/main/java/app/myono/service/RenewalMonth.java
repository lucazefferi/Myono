package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.model.PlanInForce;

/**
 * Il mese di un piano, con le sue settimane: il solo posto che lo calcola (DECISIONI 2026-11-21 (7) e (8), 2026-11-22 (10),
 * punto 1; lotto 4 di DA-FARE §97).
 *
 * <p><b>Il mese segue i giorni del calendario, dal giorno di partenza</b> (Luca: <i>«l'abbonamento seguirà il numero dei
 * giorni del mese»</i>): dal 10 al 9 del mese dopo, 28-31 giorni. <b>Un giorno che il mese non ha diventa l'ultimo del
 * mese, come Stripe</b>: chi parte il 31 gennaio rinnova il 28 febbraio (29 nei bisestili) e torna al 31 a marzo. Ogni
 * rinnovo si calcola dal giorno d'origine e non dal rinnovo prima ({@link LocalDate#plusMonths} dall'origine fa
 * esattamente questo): calcolato dal rinnovo prima, il 28 febbraio diventerebbe il 28 di ogni mese dopo.
 *
 * <p><b>Le settimane</b>: le prime hanno 7 giorni, l'ultima arriva fino al rinnovo e tiene i giorni che avanzano, quindi un
 * mese ha quattro settimane e la quarta ne ha 7-10. Ognuna ha la sua parte uguale del tetto (un quarto in un mese). La
 * regola è una sola anche per <b>la prova</b>, che è un mese di 14 giorni (15 date, perché parte e finisce a metà di un
 * giorno: la seconda settimana ne ha 8) con due settimane, metà del suo tetto ciascuna (1,31 $ dal 27/11).
 *
 * <p><b>Tutto nel fuso {@link #ZONE}</b>, non in quello dell'atleta: il fuso lo manda il browser, e cambiarlo sposterebbe i
 * confini del mese, della settimana e del giorno, cioè regalerebbe un giorno a chi lo cambia.
 *
 * @param start   il primo giorno del mese
 * @param renewal il giorno del rinnovo, il primo del mese dopo (escluso)
 */
public record RenewalMonth(LocalDate start, LocalDate renewal) {

    /** Il fuso dei confini: quello di Myono, per tutti. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    /**
     * Da quando contano tutti i limiti di spesa di tutti - il mese, la settimana, il giorno e la parte automatica -, senza
     * spostare il giorno del rinnovo di nessuno: la mezzanotte di Roma fra il 01/12 e il 02/12/2026. Luca, quel giorno, con la parte automatica
     * appena passata dalla settimana al giorno: <i>«azzera a partire da oggi tutti i limiti di tutti gli utenti così
     * verifichiamo come funziona con le nuove regole sennò è falsato»</i>, poi <i>«I limiti falli ripartire a mezzanotte così parte
     * tutto pulito con le chiamate del mattino»</i> (era alle 17, e non era ancora in produzione). Un punto nel codice e non una scrittura nel
     * database: il registro delle chiamate resta com'è, e cambia solo da dove si somma. Vale solo quando è passato
     * ({@link #notBeforeTheReset}): prima della mezzanotte si conta come prima, e una prova con l'orologio a novembre non lo vede.
     * Finito il mese in corso di ognuno non decide più niente (ogni mese comincia dopo): allora si può togliere.
     */
    public static final Instant LIMITS_COUNT_FROM = java.time.ZonedDateTime.of(2026, 12, 2, 0, 0, 0, 0, ZONE).toInstant();

    /** I giorni di una settimana che non è l'ultima. */
    static final int WEEK_DAYS = 7;

    public RenewalMonth {
        if (start == null || renewal == null || !renewal.isAfter(start)) {
            throw new IllegalArgumentException("A month ends after it starts: " + start + " - " + renewal);
        }
    }

    /**
     * Il mese che contiene {@code day}, per un piano partito il giorno {@code origin}.
     *
     * <p>Un giorno prima dell'origine (un orologio che sbaglia, un piano scritto nel futuro) ha il primo mese: nessuno
     * riceve un mese che non c'è.
     */
    public static RenewalMonth containing(LocalDate origin, LocalDate day) {
        LocalDate today = day.isBefore(origin) ? origin : day;
        long months = ChronoUnit.MONTHS.between(origin, today);
        // MONTHS.between conta i mesi interi: dal 31/01 al 28/02 dice zero, e il 28/02 è già il primo rinnovo.
        while (!origin.plusMonths(months + 1).isAfter(today)) {
            months++;
        }
        while (months > 0 && origin.plusMonths(months).isAfter(today)) {
            months--;
        }
        return new RenewalMonth(origin.plusMonths(months), origin.plusMonths(months + 1));
    }

    /**
     * La prova come un mese: dal giorno in cui parte al giorno in cui finisce, compresi tutti e due, perché la prova parte
     * e finisce alla stessa ora e quel giorno è ancora prova fino a quell'ora.
     */
    public static RenewalMonth trial(LocalDate first, LocalDate last) {
        return new RenewalMonth(first, last.plusDays(1));
    }

    /**
     * Il mese del piano in vigore, nel giorno {@code today}: la prova dal suo inizio alla sua fine; ogni altro piano dal
     * giorno da cui parte ({@link AthletePlans.InForce#monthFrom}), o da oggi se non si sa (un account che non c'è).
     */
    public static RenewalMonth of(AthletePlans.InForce plan, LocalDate today) {
        if (plan.plan() == PlanInForce.TRIAL && plan.monthFrom() != null && plan.trialEndsAt() != null) {
            return trial(dayOf(plan.monthFrom()), dayOf(plan.trialEndsAt()));
        }
        return containing(plan.monthFrom() == null ? today : dayOf(plan.monthFrom()), today);
    }

    /**
     * L'istante da cui conta il mese di questo piano: il primo giorno del mese, o la partenza del piano se è più tardi -
     * nel giorno in cui un admin assegna il Pro, quello che si è speso prima da Gratuito non è del mese del Pro, e quello
     * che si spende in prova non è dei 0,34 $ del Gratuito; e mai prima dell'azzeramento del 01/12, se è già passato
     * ({@link #LIMITS_COUNT_FROM}). Lo chiedono il guardiano ({@link MonthlySpend}) e la pagina «Utenti», così la cifra
     * «su» il tetto è quella che il tetto conta.
     *
     * @param now adesso: l'azzeramento vale da quando è passato
     */
    public Instant countsFrom(AthletePlans.InForce plan, Instant now) {
        Instant first = notBeforeTheReset(startOf(start), now);
        Instant from = plan == null ? null : plan.monthFrom();
        return from != null && from.isAfter(first) ? from : first;
    }

    /**
     * Un inizio da cui si conta la spesa, mai prima di {@link #LIMITS_COUNT_FROM} una volta che è passato: l'inizio stesso se
     * è più tardi, o se l'azzeramento è ancora da venire (allora non c'è niente da azzerare). Un inizio che non si sa (null)
     * diventa l'azzeramento, se è passato. Per il mese ({@link #countsFrom}), e per la settimana e oggi, che
     * {@link MonthlySpend} e la pagina «Utenti» contano dal più tardi fra il loro inizio e questo.
     */
    public static Instant notBeforeTheReset(Instant from, Instant now) {
        if (LIMITS_COUNT_FROM.isAfter(now)) {
            return from;
        }
        return from == null || from.isBefore(LIMITS_COUNT_FROM) ? LIMITS_COUNT_FROM : from;
    }

    /** Il giorno di un istante, nel fuso dei confini. */
    public static LocalDate dayOf(Instant at) {
        return LocalDate.ofInstant(at, ZONE);
    }

    /** L'istante in cui comincia un giorno, nel fuso dei confini. */
    public static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant();
    }

    /** Quanti giorni ha il mese. */
    public int days() {
        return (int) ChronoUnit.DAYS.between(start, renewal);
    }

    /** Le settimane del mese, in ordine: le prime di sette giorni, l'ultima fino al rinnovo. */
    public List<Week> weeks() {
        int count = Math.max(1, days() / WEEK_DAYS);
        List<Week> weeks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            LocalDate from = start.plusDays((long) i * WEEK_DAYS);
            weeks.add(new Week(i + 1, from, i == count - 1 ? renewal : from.plusDays(WEEK_DAYS)));
        }
        return Collections.unmodifiableList(weeks);
    }

    /** La settimana che contiene il giorno; per un giorno fuori dal mese, la prima o l'ultima. */
    public Week weekOf(LocalDate day) {
        List<Week> weeks = weeks();
        for (Week week : weeks) {
            if (day.isBefore(week.end())) {
                return week;
            }
        }
        return weeks.getLast();
    }

    /**
     * Una settimana del mese.
     *
     * @param number il suo numero nel mese, da 1
     * @param start  il primo giorno
     * @param end    il primo giorno della settimana dopo, o il rinnovo per l'ultima (escluso)
     */
    public record Week(int number, LocalDate start, LocalDate end) {

        /** Quanti giorni ha: 7, o 7-10 l'ultima di un mese. */
        public int days() {
            return (int) ChronoUnit.DAYS.between(start, end);
        }

        /** Il numero del giorno nella settimana, da 1 a {@link #days()}; un giorno fuori, il più vicino. */
        public int dayNumber(LocalDate day) {
            long n = ChronoUnit.DAYS.between(start, day) + 1;
            return (int) Math.max(1, Math.min(days(), n));
        }
    }
}
