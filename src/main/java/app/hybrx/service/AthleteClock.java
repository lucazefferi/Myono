package app.hybrx.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.AthleteProfile;
import app.hybrx.repository.UserAccountRepository;

/**
 * Which day it is for one athlete.
 *
 * <p>Everything dated in this application used to be dated in UTC, and for a Roman athlete that
 * means the day turns over at one or two in the morning. Between midnight and then the nutrition
 * monitor still showed yesterday's meals against yesterday's targets and the expenditure had not
 * gone back to zero — reported, understandably, as "the counters are stuck". Nothing was stuck. The
 * boundary was in the wrong place.
 *
 * <p>So there is now one place that answers the question, and every daily figure asks it: the entry
 * ceilings, today's energy expenditure, the day of eating. A second implementation of "today" is how
 * two numbers on the same screen come to disagree about which day it is.
 *
 * <p>Two boundaries, not one, and both live here for that reason. The calendar day turns at local
 * midnight and dates almost everything. A day of <em>eating</em> turns at 04:00, because the plate
 * somebody finishes at half past midnight belongs to the evening they are still having — see
 * {@link #dayOfEating}. Keeping the second one in this class is what stops it being reimplemented as
 * "today minus a few hours" somewhere further down.
 *
 * <p>The zone comes from the athlete's own account, reported by their browser. When it is not known
 * the configured default applies — a stated approximation rather than a guess dressed up as
 * knowledge, and still far closer than UTC for everyone this application currently serves.
 */
@Service
public class AthleteClock {

    private static final Logger log = LoggerFactory.getLogger(AthleteClock.class);

    private final UserAccountRepository users;
    private final ZoneId defaultZone;

    /**
     * The zone of each athlete, for a minute.
     *
     * <p>A hundred places ask for it, and a render of the home asked the {@code users} row for it
     * about twenty times - one read of the same string per box, per coach, per strip (scan S-042).
     * A zone changes when somebody travels, and {@link #rememberZone} forgets the old one at once;
     * a minute of the old one on another thread is the worst case. Bounded, so it cannot grow with
     * the number of athletes (CacheConfig's rule).
     */
    private final Cache<UUID, ZoneId> zones = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(java.time.Duration.ofMinutes(1))
            .build();

    public AthleteClock(UserAccountRepository users,
            @Value("${app.time-zone:Europe/Rome}") String defaultZone) {
        this.users = users;
        this.defaultZone = zoneOrNull(defaultZone) == null ? ZoneId.of("Europe/Rome")
                : ZoneId.of(defaultZone);
    }

    /**
     * The zone for a profile already in hand, with no further reads.
     *
     * <p>The form every caller on a rendered page should use: the profile has been fetched once for
     * the request, and asking the database again for one string is how a page render creeps back up
     * to four reads of the same row.
     */
    public ZoneId zoneOf(AthleteProfile profile) {
        ZoneId zone = profile == null ? null : zoneOrNull(profile.timeZone());
        return zone == null ? defaultZone : zone;
    }

    /** The athlete's zone, or the configured default when they have not reported one. */
    public ZoneId zoneOf(UUID userId) {
        return zones.get(userId, id -> {
            ZoneId zone = users.findById(id)
                    .map(account -> zoneOrNull(account.getTimeZone()))
                    .orElse(null);
            return zone == null ? defaultZone : zone;
        });
    }

    /**
     * Today where the service is ({@code app.time-zone}), for the rules that cannot depend on the zone an
     * athlete's browser reports: the sixteen years of an account (taglio 10, D14 and critica del server E7).
     * Not the machine's zone either, which is UTC on Railway.
     */
    public LocalDate serviceToday() {
        return serviceTodayAt(java.time.Instant.now());
    }

    /** The service's day at this instant. */
    public LocalDate serviceTodayAt(java.time.Instant moment) {
        return LocalDate.ofInstant(moment, defaultZone);
    }

    /** Today, where the athlete is. */
    public LocalDate today(UUID userId) {
        return LocalDate.now(zoneOf(userId));
    }

    /** The same, from a profile already read. */
    public LocalDate today(AthleteProfile profile) {
        return LocalDate.now(zoneOf(profile));
    }

    /**
     * Adesso, letto una volta sola: la data, l'ora e il fuso in un valore unico.
     *
     * <p><b>Da preferire a {@link #today(UUID)} ovunque servano tutti e due</b>, e in particolare
     * quando si costruisce un prompt. Costruirne uno chiamava {@code today(userId)} venti volte,
     * ognuna con la sua lettura dell'orologio di sistema e la sua interrogazione al database per il
     * fuso: venti risposte che di solito coincidono, e che a mezzanotte non coincidono. Peggio, in
     * nessuna delle venti era scritto quale fosse <em>il</em> riferimento, quindi due coach potevano
     * dire due giorni diversi nella stessa sera senza che nulla se ne accorgesse - ed e' successo.
     *
     * <p>Il fuso si legge qui, una volta; il resto del lavoro non lo rilegge piu'. Vedi
     * {@link AthleteNow}.
     */
    @Transactional(readOnly = true)
    public AthleteNow now(UUID userId) {
        return AthleteNow.in(zoneOf(userId));
    }

    /** Lo stesso, da un profilo gia' letto: nessuna interrogazione in piu' durante una pagina. */
    public AthleteNow now(AthleteProfile profile) {
        return AthleteNow.in(zoneOf(profile));
    }

    /**
     * When a day of eating begins: four in the morning, where the athlete is.
     *
     * <p>Not midnight, and the difference is the whole point. Somebody who finishes dinner at half
     * past midnight has not started tomorrow's eating — they are still finishing today's, and a
     * counter that resets underneath them at 00:00 throws the last plate of the evening onto a day
     * they have not lived yet. It also decided the shape of the coach's morning advice: the day it is
     * asked to talk about has to be the same day the counter is showing, or the two disagree on the
     * one screen they share.
     *
     * <p>Four, chosen by Davide on 25/09 and confirmed by Luca: «finisce alle 04:00 ora locale, per i
     * pasti e per l'allenamento» (scan S-080). It was five, then three ("il monitor deve mostrare i
     * dati del giorno precedente fino alle 5 — modifichiamo orario di aggiornamento alle 03:00 ora
     * locale"). All three hours are after the latest realistic meal and before the earliest realistic
     * breakfast; what separates them is who is inconvenienced by being on the wrong side. At five,
     * somebody up early sees a card still counting last night against yesterday's targets for the
     * first hour of their morning. At four, a plate finished at 03:30 is still yesterday's — a night
     * out that ends late — and the counter has turned over before anybody is eating breakfast. It
     * holds for training too: the monitor takes off it the training since the same hour
     * ({@link #startOfDayOfEating}).
     */
    public static final LocalTime DAY_OF_EATING_BEGINS = LocalTime.of(4, 0);

    /**
     * When the athlete's own day begins: five in the morning, where they are.
     *
     * <p>A different hour from the one above since the eating boundary moved, and it was always a
     * different decision — the comment on {@link #wakingDay} said so while the two shared a constant,
     * which is the arrangement where moving one silently moves the other. Davide named this one:
     * "aggiornamento alle 05:00 così evitiamo problema orario utc", for the week's own wrap-up.
     *
     * <p>It is the later of the two on purpose. Being told on Monday at 04:00 that last week is over
     * is a message arriving before the week it talks about has finished being lived; a nutrition
     * counter turning over at the same hour costs at most one plate on the wrong day.
     */
    public static final LocalTime WAKING_DAY_BEGINS = LocalTime.of(5, 0);

    /**
     * Which day of eating the athlete is currently in.
     *
     * <p>Deliberately separate from {@link #today}, which stays the calendar day and still answers
     * for everything else: the coach's advice allowance, the entry ceilings on other cards. Today's
     * training expenditure follows the day of eating since 25/09 ({@link #startOfDayOfEating}): the
     * monitor takes it off the meals, and the two have to be the same day. (The questions and the photographs count from a window of their own,
     * {@link #allowanceWindowStart}.) One boundary moved for one reason is a decision; every
     * boundary moved because one of them needed to be is how a birthday lands on the wrong date.
     */
    public LocalDate dayOfEating(ZoneId zone) {
        return dayOfEatingAt(ZonedDateTime.now(zone));
    }

    /**
     * The arithmetic on its own, for a moment somebody names.
     *
     * <p>Separated from {@link #dayOfEating(ZoneId)} so that the rule can be tested at the hour it
     * matters. Mixed in with {@code now()} the only way to check what happens at 04:30 is to run the
     * suite at 04:30, so the one case the boundary exists for is the one case that never gets an
     * assertion.
     */
    public static LocalDate dayOfEatingAt(ZonedDateTime moment) {
        return dayBeginningAt(moment, DAY_OF_EATING_BEGINS);
    }

    /**
     * The day the athlete considers themselves to be in, which is not the same as the date.
     *
     * <p>A different decision from the day of eating, which is why it is a different method rather
     * than a second caller of that one - and, since that boundary moved to 04:00, a different hour
     * as well. What they share is the observation that a
     * calendar date turns at an hour when people are awake and in the middle of an evening: somebody
     * looking at their phone at half past midnight on a Sunday night has not started Monday, whatever
     * the date says.
     *
     * <p>Asked for by Davide for the week's own wrap-up message — "aggiornamento alle 05:00 così
     * evitiamo problema orario utc". A banner that flips at local midnight tells somebody still
     * finishing their Sunday that their week is over, which is the same failure the eating counter had
     * and the same fix.
     *
     * <p>{@link #today} stays the calendar day and still answers for everything else: the coach's
     * advice allowance, the entry ceilings, today's training. One boundary moved for one reason is
     * a decision; every boundary moved because one of them needed to be is how a birthday lands on
     * the wrong date.
     */
    public LocalDate wakingDay(UUID userId) {
        return wakingDayAt(ZonedDateTime.now(zoneOf(userId)));
    }

    /** The arithmetic on its own, so the hour it exists for can be tested at that hour. */
    static LocalDate wakingDayAt(ZonedDateTime moment) {
        return dayBeginningAt(moment, WAKING_DAY_BEGINS);
    }

    /**
     * A day that begins at some hour other than midnight.
     *
     * <p>Written once because it is the same subtraction both times, and getting it backwards is a
     * silent off-by-a-day rather than a failure anybody would notice in review.
     */
    private static LocalDate dayBeginningAt(ZonedDateTime moment, LocalTime start) {
        return moment.toLocalTime().isBefore(start)
                ? moment.toLocalDate().minusDays(1)
                : moment.toLocalDate();
    }

    /** The same, for an athlete whose zone is not already in hand. */
    public LocalDate dayOfEating(UUID userId) {
        return dayOfEating(zoneOf(userId));
    }

    /** The same, from a profile already read — the form a rendering page should use. */
    public LocalDate dayOfEating(AthleteProfile profile) {
        return dayOfEating(zoneOf(profile));
    }

    /**
     * The instant their day of eating began, as a point on the timeline: {@link #DAY_OF_EATING_BEGINS}
     * of today, or of yesterday before that hour.
     *
     * <p>For the training the nutrition monitor takes off what was eaten. Davide, 25/09 (S-080): the
     * day of eating holds «per i pasti e per l'allenamento». The monitor counted training from
     * midnight and meals from the boundary, so in between it set one day's meals against
     * another day's training.
     */
    public Instant startOfDayOfEating(AthleteProfile profile) {
        return startOfDayOfEatingAt(ZonedDateTime.now(zoneOf(profile)));
    }

    /** The arithmetic of {@link #startOfDayOfEating}, for a moment somebody names. */
    static Instant startOfDayOfEatingAt(ZonedDateTime moment) {
        return dayOfEatingAt(moment).atTime(DAY_OF_EATING_BEGINS).atZone(moment.getZone()).toInstant();
    }

    /**
     * The instant their day began: local midnight, as a point on the timeline.
     *
     * <p>What a query comparing against {@code start_time} needs. Computed through the zone rather
     * than by subtracting a fixed offset, so it stays right across a daylight-saving change — the
     * one night a year when a hand-rolled "midnight minus two hours" is silently an hour out.
     */
    public Instant startOfToday(AthleteProfile profile) {
        ZoneId zone = zoneOf(profile);
        return LocalDate.now(zone).atStartOfDay(zone).toInstant();
    }

    /**
     * The same instant for an athlete whose profile the caller does not already hold.
     *
     * <p>For {@link AiBudgetGuard}, which needs the athlete's midnight to know when their daily
     * allowance resets and has no reason to read a whole profile for it.
     */
    public Instant startOfToday(UUID userId) {
        ZoneId zone = zoneOf(userId);
        return LocalDate.now(zone).atStartOfDay(zone).toInstant();
    }

    /**
     * Da quale istante contare l'allowance AI di questo atleta, aprendo una finestra nuova se quella
     * in corso e' scaduta.
     *
     * <p><b>Il difetto che questo metodo esiste per chiudere.</b> Il tetto giornaliero contava le
     * chiamate da {@link #startOfToday(UUID)}, cioe' dalla mezzanotte nel fuso dell'atleta - e il
     * fuso lo cambia l'atleta, con {@code POST /timezone}, quante volte vuole. Gli offset vanno da
     * UTC-12 a UTC+14, quindi in ogni istante esiste un fuso la cui mezzanotte e' appena passata:
     * bastava passare a quello perche' l'inizio della finestra diventasse "adesso" e il conteggio
     * tornasse a zero. Il tetto non fermava piu' niente, e a pagare le chiamate era l'operatore.
     *
     * <p><b>La finestra si decide quando si apre e non si ricalcola.</b> Si apre alla prima
     * chiamata dopo che la precedente e' scaduta - non a mezzanotte - e si chiude alla mezzanotte
     * locale seguente, ma mai prima di venti ore. Finche' non e' scaduta, cambiare fuso non sposta
     * nulla; il fuso nuovo decide solo la mezzanotte della finestra dopo.
     *
     * <p><b>E una finestra non puo' essere corta.</b> Senza il minimo qui sotto la falla si
     * riaprirebbe di lato: al momento in cui una finestra scade basterebbe scegliere un fuso in cui
     * mancano due minuti a mezzanotte per averne una da due minuti, e poi un'altra, e un'altra.
     * Venti ore non tolgono niente a nessuno - una finestra che si chiude alla mezzanotte locale ne
     * dura ventiquattro - e tolgono quel giro.
     */
    @Transactional
    public Instant allowanceWindowStart(UUID userId) {
        Instant now = Instant.now();
        return users.findById(userId).map(account -> {
            Instant from = account.getAiAllowanceFrom();
            Instant until = account.getAiAllowanceUntil();
            if (from != null && until != null && now.isBefore(until)) {
                return from;
            }
            ZoneId zone = zoneOrNull(account.getTimeZone()) == null
                    ? defaultZone : zoneOrNull(account.getTimeZone());
            Instant nextMidnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
            Instant ends = nextMidnight.isBefore(now.plus(MIN_ALLOWANCE_WINDOW))
                    ? now.plus(MIN_ALLOWANCE_WINDOW)
                    : nextMidnight;
            // Written by one conditional query, never by saving the entity (scan S-101); and if
            // another request of the same athlete opened one in the meantime, that one is the window.
            if (users.openAllowanceWindow(userId, now, ends, now) == 0) {
                return users.findAllowanceFrom(userId).orElse(now);
            }
            account.openAiAllowanceWindow(now, ends);
            log.debug("AI allowance window opened for user {} until {}", userId, ends);
            return now;
        }).orElseGet(() -> startOfToday(userId));
    }

    /**
     * L'inizio della finestra aperta, senza aprirne una: per chi conta e non spende.
     *
     * <p>La barra «le tue domande» e il controllo della corsia dei consigli contavano dalla
     * mezzanotte nel fuso di adesso, e il tetto da questa finestra: tre promesse diverse, e cambiando
     * fuso la corsia dei consigli si azzerava a ogni ora (scan S-051, S-075). Adesso contano tutti da
     * qui. Quando nessuna finestra e' aperta non c'e' niente da contare, quindi l'inizio e' adesso:
     * la prossima chiamata ne aprira' una ({@link #allowanceWindowStart}).
     */
    @Transactional(readOnly = true)
    public Instant activeWindowStart(UUID userId) {
        Instant now = Instant.now();
        return users.findById(userId)
                .filter(account -> account.getAiAllowanceFrom() != null
                        && account.getAiAllowanceUntil() != null
                        && now.isBefore(account.getAiAllowanceUntil()))
                .map(account -> account.getAiAllowanceFrom())
                .orElse(now);
    }

    /**
     * Il minimo che una finestra puo' durare.
     *
     * <p>Una finestra si apre alla prima chiamata, non a mezzanotte, quindi questo minimo morde
     * quasi sempre: chi fa la prima domanda dopo le quattro del mattino ha venti ore da quel
     * momento, e la finestra dopo comincia alla prima chiamata dopo quelle venti ore. Solo chi
     * comincia fra mezzanotte e le quattro si ferma alla mezzanotte seguente. Il prezzo di non
     * poter essere aggirati; ed e' per questo che la barra e i messaggi dicono "entro 24 ore dalla
     * prima domanda della giornata" e non "a mezzanotte" (S-075).
     */
    private static final java.time.Duration MIN_ALLOWANCE_WINDOW = java.time.Duration.ofHours(20);

    /**
     * Stores a zone reported by a browser.
     *
     * <p>Validated against the JVM's own list before anything is written: the value arrives from a
     * request, so it is exactly the kind of string that must never reach a column unchecked. Anything
     * unrecognised is dropped without an error — a browser reporting a zone this JVM has not heard of
     * is not something to interrupt the athlete about.
     *
     * @return whether the account was changed
     */
    @Transactional
    public boolean rememberZone(UUID userId, String reportedZone) {
        ZoneId zone = zoneOrNull(reportedZone);
        if (zone == null) {
            log.debug("Ignoring unrecognised time zone reported for user {}", userId);
            return false;
        }
        return users.findById(userId).map(account -> {
            if (zone.getId().equals(account.getTimeZone())) {
                return false;
            }
            account.setTimeZone(zone.getId());
            zones.invalidate(userId);
            log.info("Time zone for user {} recorded as {}", userId, zone.getId());
            return true;
        }).orElse(false);
    }

    /**
     * A zone id, or null.
     *
     * <p>{@code ZoneId.of} accepts offsets like "+02:00" as well as region ids, and an offset stored
     * here would be wrong for half the year — it cannot know about summer time. Requiring membership
     * of the region list rules that out along with everything else malformed.
     */
    private static ZoneId zoneOrNull(String value) {
        if (value == null || value.isBlank() || !ZoneId.getAvailableZoneIds().contains(value)) {
            return null;
        }
        return ZoneId.of(value);
    }
}
