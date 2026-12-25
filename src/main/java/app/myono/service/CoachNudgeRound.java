package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.model.PushPlatform;
import app.myono.repository.PushDeviceRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.push.CoachPush;

/**
 * <b>I messaggi di Java del coach anche con l'app chiusa</b> (08/12, Luca: <i>«Con risparmio energetico attivo non arrivano
 * notifiche finché non apro l'app, tutte le altre app mandano ugualmente notifiche su iPhone, risolvere per tutte le
 * piattaforme»</i>).
 *
 * <p>Una responsabilità che nessuna classe aveva: {@link CoachNudges} scrive i suoi messaggi - la seduta di oggi, il pasto
 * delle 13, il peso, lo sforzo, il sonno, il dolore da richiedere - quando l'atleta apre la Home o la chat
 * ({@link CoachNudges#catchUp}), com'era giusto prima delle notifiche: un messaggio esisteva per essere letto all'apertura.
 * Con le notifiche voleva dire che la notifica nasceva all'apertura dell'app, cioè non arrivava mai prima: l'08/12 alle
 * 14:20 l'app si apre e meno di un secondo dopo parte la notifica di un messaggio dovuto da ore. Il risparmio energetico
 * c'entrava per caso: con lui l'iPhone riapre meno l'app in sottofondo, e il ritardo si vedeva di più. Il buongiorno, la
 * buonanotte ({@link DayBookends}) e il messaggio dopo un allenamento ({@link WorkoutCheers}) avevano già il loro giro, e
 * arrivavano.
 *
 * <p>Quindi un giro ogni pochi minuti ({@link #catchUpDue}, {@code app.coach-nudges.every}): chi può ricevere una notifica
 * adesso, con due query per tutti - i telefoni delle piattaforme con le chiavi, di account attivi
 * ({@link PushDeviceRepository#athletesWithPush}), e chi è stato attivo negli ultimi giorni, come per il buongiorno - e per
 * ognuno lo stesso {@link CoachNudges#catchUp} della Home, nella sua lingua. Le regole di cosa è dovuto restano lì, una volta;
 * il motivo in {@code coach_nudges} tiene ogni messaggio uno solo, anche con la Home aperta nello stesso momento.
 *
 * <p><b>Quando aspetta.</b> Di notte ({@link #awake}): un messaggio dovuto dalle 5 del mattino ({@link CoachNudges#MORNING})
 * letto all'apertura va bene, come notifica suonerebbe all'alba; dalle {@link #FROM} alle {@link #UNTIL}, nell'ora
 * dell'atleta. Finché il buongiorno sta per arrivare ({@link DayBookends#openingExpected}): scritti prima di lui, i messaggi
 * del giro - la carta del dolore per prima - li lascerebbe indietro, e i loro bottoni non varrebbero più. E con una proposta
 * nata da meno di {@link #BUSY_FOR} ancora davanti all'atleta ({@link CoachPendingActions#awaitsAnAnswer}): è in chat a metà di
 * una decisione, e un messaggio adesso gliela toglierebbe da sotto.
 *
 * <p><b>Cosa costa.</b> Per ogni atleta del giro le letture della Home ({@code factsOf}: qualche decina di query sui suoi
 * indici) ogni dieci minuti, di giorno; è l'eccezione scritta alla regola «una query per tutti» dei giri, perché le regole di
 * {@code due} sono per atleta e una seconda copia in SQL si allontanerebbe dalla prima. Il giro è limitato a chi ha le
 * notifiche, un account attivo e un fatto negli ultimi giorni, e ha un tetto ({@link #A_ROUND}) che, pieno, lo dice nel
 * registro. Chi non ha un telefono con le notifiche non entra: il messaggio lo legge all'apertura, come prima, e il giro non
 * lavora per lui.
 */
@Service
public class CoachNudgeRound {

    private static final Logger log = LoggerFactory.getLogger(CoachNudgeRound.class);

    /** Da quando il giro scrive: l'ora del buongiorno, che i messaggi del mattino aspettano già. */
    static final LocalTime FROM = DayBookends.OPENS_AT;

    /** Fino a quando: dopo, una notifica sveglia. */
    static final LocalTime UNTIL = LocalTime.of(22, 0);

    /** Una proposta più giovane di così vuol dire un atleta in chat: il giro aspetta il prossimo. */
    static final Duration BUSY_FOR = Duration.ofMinutes(30);

    /** Al più tanti atleti per giro: un tetto contro un numero che cresce, non la misura del giro. */
    static final int A_ROUND = 5_000;

    private final PushDeviceRepository devices;
    private final UserActivitySummaryRepository active;
    private final CoachPush push;
    private final CoachNudges nudges;
    private final DayBookends bookends;
    private final CoachPendingActions pending;
    private final AthleteClock clock;
    private final AthleteLanguage language;
    private final boolean enabled;

    public CoachNudgeRound(PushDeviceRepository devices, UserActivitySummaryRepository active, CoachPush push,
            CoachNudges nudges, DayBookends bookends, CoachPendingActions pending, AthleteClock clock,
            AthleteLanguage language, @Value("${app.coach-nudges.round-enabled:true}") boolean enabled) {
        this.devices = devices;
        this.active = active;
        this.push = push;
        this.nudges = nudges;
        this.bookends = bookends;
        this.pending = pending;
        this.clock = clock;
        this.language = language;
        this.enabled = enabled;
    }

    /**
     * Ogni pochi minuti, i messaggi dovuti di chi riceve le notifiche. Un atleta che fallisce non ferma gli altri: il giro
     * dopo riprova.
     */
    @Scheduled(fixedDelayString = "${app.coach-nudges.every:PT10M}", initialDelayString = "${app.coach-nudges.first:PT3M}",
            scheduler = app.myono.config.CoachRoundsConfig.COACH_ROUNDS)
    public void catchUpDue() {
        if (!enabled) {
            return;
        }
        Set<PushPlatform> on = push.platformsOn();
        if (on.isEmpty()) {
            return;
        }
        List<UUID> withPush = devices.athletesWithPush(on, A_ROUND);
        if (withPush.size() >= A_ROUND) {
            log.warn("The coach's round is full ({} athletes): the phones seen least recently wait", A_ROUND);
        }
        Instant now = Instant.now();
        Set<UUID> engaged = new HashSet<>(active.findEngagedSince(now.minus(DayBookends.ACTIVE_WINDOW),
                LocalDate.now(ZoneOffset.UTC).minusDays(DayBookends.ACTIVE_WINDOW.toDays() + 1)));
        int written = 0;
        for (UUID athlete : withPush) {
            if (!engaged.contains(athlete)) {
                continue;
            }
            try {
                written += catchUpFor(athlete, now);
            } catch (RuntimeException failed) {
                log.warn("The coach's messages for one athlete failed: {}", failed.toString());
            }
        }
        if (written > 0) {
            log.info("Coach messages written with the app closed: {}", written);
        }
    }

    /** I messaggi dovuti di un atleta, se per lui è giorno e niente gli chiede di aspettare. Quanti ne ha scritti. */
    int catchUpFor(UUID athlete, Instant moment) {
        AthleteNow now = clock.now(athlete);
        if (!awake(now.time()) || bookends.openingExpected(athlete, now)
                || pending.awaitsAnAnswer(athlete, moment, BUSY_FOR)) {
            return 0;
        }
        return nudges.catchUp(athlete, language.of(athlete).toLocale());
    }

    /** Se a quest'ora dell'atleta una notifica si può mandare: dalle {@link #FROM} alle {@link #UNTIL}. */
    static boolean awake(LocalTime time) {
        return !time.isBefore(FROM) && time.isBefore(UNTIL);
    }
}
