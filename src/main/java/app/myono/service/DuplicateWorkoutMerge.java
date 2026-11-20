package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;

/**
 * One workout, one row, however many places recorded it.
 *
 * <p>An athlete finishes a gym session in the application: a row is written. An hour later the phone
 * syncs the same session: a second row. It was reported as seeing the workout twice in the history,
 * and that is the least of it. {@code WeekProgressRepository} counts {@code count(*)} and sums
 * {@code distance_m} across these rows, so a duplicated session is <em>two sessions and twice the
 * distance</em> in the week's totals — and those totals feed the acute:chronic ratio, the readiness
 * ring, the gaps on the "what now" card, and the seven-day block that goes into every coach prompt.
 * The coach was reading a week the athlete had not trained, and advising rest for work never done.
 *
 * <p><b>Merging on the way in, not filtering on the way out.</b> The alternative was a flag on the
 * duplicate and a {@code WHERE} clause on every read. There are fourteen queries over this table, and
 * a rule applied to thirteen of them is the version an athlete finds — this codebase has already
 * shipped that shape of bug twice. Merging leaves one row, so every existing query is correct without
 * being touched.
 *
 * <p><b>Which row survives.</b> The one already on file, always, enriched with whatever the newcomer
 * measured and it lacks. That is not a preference for the older record: it is what keeps the workout's
 * identity stable. An in-app session's activity carries the session id in {@code external_id}, and
 * that link is how the card finds the sets the athlete ticked off — a merge that replaced the row
 * would silently drop them. So the row stays and the numbers improve, which is exactly the request:
 * show the more complete summary, not both.
 *
 * <p><b>Measured beats estimated.</b> A field the surviving row is missing is filled. A field it has
 * is left alone with one exception: calories, where an in-app row holds our own MET estimate and a
 * provider row holds something a device measured. {@code DailyEnergyService} already distinguishes
 * the two, and a measurement is the better answer. <b>E una riga scritta a mano o letta da una foto</b> (10/10): il
 * dispositivo che arriva dopo sostituisce tutti i suoi numeri, e una foto quelli scritti a mano ({@link #outranks}).
 * <b>E una seduta a blocchi del tracker</b> (09/10): i suoi
 * metri, la durata, il passo e il carico sono stime anche loro, e l'orologio che si unisce li sostituisce tutti; la sua
 * durata e i suoi metri non vetano la fusione, perche' contano le sole ripetute spuntate fino a «Termina». Decide il tratto
 * in comune, metà della registrazione più corta (10/10): una seduta chiusa con «Termina» un'ora dopo l'orologio è la
 * stessa corsa, e il riscaldamento registrato a parte non si sovrappone alla corsa.
 *
 * <p><b>What this deliberately does not do: collapse two workouts of one sport on one day.</b> It
 * was tried, for a real reason — a hand-written entry is stamped when it was typed (a past day, since
 * 14/11, at noon), so a run done at 18:30 and written down at 21:29 is three hours from its own
 * recording and the window below cannot see them as one. Matching those on the day instead of the minute fixed that case and broke a
 * better one: <i>"più allenamenti dello stesso tipo in un giorno contano come uno ma non devono
 * fondersi"</i>. Two runs in a day are two runs, they belong in the history separately, and no
 * heuristic here is entitled to decide otherwise.
 *
 * <p>So the double-counting that started all this is fixed where it belongs — in the counting. A
 * week's target of three runs is measured in {@code WeekProgressRepository.since}
 * over the <em>days</em> the athlete ran, not the rows in this table, so two runs on Tuesday are one
 * session against the plan and two entries in the history. Which is what they are.
 *
 * <p><b>Ma la stessa disciplina a meno di un'ora si unisce sempre</b> (20/11, Luca, con due «Palestra» nello storico: <i>«Se
 * entrano stesse discipline con meno di 1 ora di differenza di orario tra loro deve unirle SEMPRE»</i>). Due inizi a meno di
 * {@link #SAME_DISCIPLINE_WINDOW} e la stessa disciplina ({@link #sameDiscipline}) bastano: durata, distanza e tratto in comune
 * non vetano più, e anche due registrazioni della stessa fonte esterna diventano una (senza un'osservazione sua, come una
 * seconda app del telefono). Il giorno intero resta fuori: due corse al mattino e alla sera sono due. Restano due solo le
 * righe che l'atleta fa da sé - due sedute dell'app, due scritte a mano, due foto - perché lì una seconda riga l'ha voluta
 * lui, e la seduta dell'app è il collegamento alle sue serie. Quale numeri tiene la riga, quando le due registrazioni sono
 * lunghe molto diverse - un riscaldamento e la corsa -, lo dice {@link #theLongerCounts}: quelli della più lunga.
 *
 * <p><b>Un telefono è molte app.</b> Health Connect e HealthKit sono un archivio condiviso: Garmin
 * Connect e un'altra app vi scrivono la stessa corsa, e il telefono le consegna tutte e due, sotto
 * la stessa fonte. Luca, 25/09: <i>«Va a prenderli tutti? Quindi poi duplica gli allenamenti?»</i> -
 * sì, perché qui una fonte non era mai il doppione di sé stessa. Per queste due fonti, e solo per
 * loro, due sessioni sono lo stesso allenamento se oltre a sport, inizio, durata e distanza si
 * <em>sovrappongono</em> per almeno l'80% della più corta ({@link #SAME_RECORDING_OVERLAP}): due
 * corse vere nello stesso giorno non si sovrappongono mai. Quale app le ha scritte non si legge
 * (S-164), e non serve.
 *
 * <p><b>Una scheda eseguita e il suo orologio</b> (10/10). Una scheda di palestra, Hyrox, OCR o CrossFit fatta con
 * «Esegui» e l'orologio che l'ha registrata sono lo stesso allenamento anche se il dispositivo lo chiama con un altro
 * nome: nessun telefono conosce un Hyrox, e lo stesso HIIT arriva come palestra, allenamento o «altro» secondo la strada
 * ({@link SportType#recordedAs}). Luca: <i>«abbiamo già crossfit quindi deve collegarsi con quello»</i>, <i>«vince la
 * scheda»</i>, <i>«ovviamente implementa anche su palestra»</i>. Partono entro trenta minuti
 * ({@link #SCHEDA_AND_DEVICE_WINDOW}) e hanno in comune metà della registrazione più lunga ({@link #SAME_SESSION_SHARE}):
 * è questo, e non la durata, a dire che sono una seduta, perché l'orologio acceso al riscaldamento contraddiceva sempre
 * la durata della palestra. La scheda decide lo sport e il nome, in qualunque ordine arrivino e quando la riga si
 * ricostruisce ({@link #schedaDecides}). Due dispositivi fra loro, e una riga scritta a mano, restano a sport identico.
 *
 * <p>La seconda sessione non ha un'osservazione sua: il database ne ammette una per fonte per
 * allenamento ({@code uq_activity_sources_activity_provider}, V89), e cancellazione e ricostruzione
 * si reggono su quello. Porta all'allenamento quello che non aveva, e basta; a ogni sincronizzazione
 * si ritrova e si riunisce, senza scrivere se non porta niente di nuovo ({@link Merged#changed}).
 * «Cancella i dati del telefono» toglie le osservazioni del telefono e ricostruisce l'allenamento da
 * quelle che restano, quindi di lei non resta niente.
 */
@Service
public class DuplicateWorkoutMerge {

    private static final Logger log = LoggerFactory.getLogger(DuplicateWorkoutMerge.class);

    /**
     * How far apart two starts can be and still be one workout.
     *
     * <p>Twenty minutes. A phone's clock, a watch's clock and a provider's idea of when a session
     * began routinely differ by a few minutes, and a device timestamps a gym session from when the
     * recording started rather than when the athlete pressed start here. Twenty absorbs that.
     *
     * <p>It is also short enough to be safe in the other direction. Two genuinely different sessions
     * beginning inside the same twenty minutes is not a training pattern; a run at 07:00 and weights
     * at 07:15 would be, which is why the sport has to match as well.
     */
    static final Duration SAME_WORKOUT_WINDOW = Duration.ofMinutes(20);

    /**
     * Quanto devono avere in comune due sessioni della stessa fonte telefono: l'80% della più corta.
     *
     * <p>Due app che registrano la stessa corsa partono e si fermano a qualche minuto l'una
     * dall'altra, e la più corta sta quasi tutta dentro alla più lunga: 99% nella prova di Garmin e
     * il telefono a due minuti. Due corse vere non si sovrappongono affatto. L'80% lascia fuori il caso
     * ambiguo: venti minuti spostati di cinque ai due capi fanno il 75%, e restano due.
     */
    static final double SAME_RECORDING_OVERLAP = 0.8;

    /**
     * Quanto lontano possono partire una scheda eseguita e il dispositivo che l'ha registrata: trenta minuti (10/10).
     *
     * <p>Più dei venti fra due dispositivi, perché l'orologio si accende al riscaldamento e «Esegui» si preme dopo: di
     * solito 5-15 minuti, fino a 20-25 per chi lo accende negli spogliatoi. La finestra trova i candidati; a dire se sono
     * la stessa seduta è {@link #SAME_SESSION_SHARE}.
     */
    static final Duration SCHEDA_AND_DEVICE_WINDOW = Duration.ofMinutes(30);

    /**
     * La stessa disciplina che parte a meno di un'ora da un'altra è lo stesso allenamento, sempre (20/11, Luca: <i>«con meno
     * di 1 ora di differenza di orario tra loro deve unirle SEMPRE»</i>). Strettamente meno: a un'ora esatta restano due.
     */
    static final Duration SAME_DISCIPLINE_WINDOW = Duration.ofHours(1);

    /**
     * Quanto devono avere in comune una scheda eseguita e un dispositivo: metà della registrazione più lunga (10/10). E una
     * seduta dell'app che non è palestra e il suo orologio: metà della più corta ({@link #shareHalfOfTheShorter}).
     *
     * <p>Per una scheda della più lunga, non della più corta come per due app del telefono: la prima frazione di cinque minuti di un
     * multisport sta tutta dentro a un Hyrox di ottanta, e la seduta avrebbe preso la sua durata. Così restano due la corsa
     * di riscaldamento registrata a parte, la frazione e l'orologio dimenticato acceso tre ore; si uniscono l'orologio
     * acceso un quarto d'ora prima di «Esegui» e quello fermato dopo il defaticamento.
     */
    static final double SAME_SESSION_SHARE = 0.5;

    /** Le fonti che raccolgono molte app: una sessione può essere il doppione di un'altra loro. */
    private static final Set<String> SHARED_BY_MANY_APPS = Set.of("HEALTH_CONNECT", "HEALTHKIT");

    /**
     * L'allenamento che ha accolto la sessione arrivata.
     *
     * @param observed se la sessione ha avuto la sua osservazione in {@code activity_sources}: sì
     *        quando arriva da un'altra fonte, no quando è una seconda app dello stesso telefono
     * @param changed se l'allenamento ha imparato qualcosa: falso per una seconda app rimandata
     *        uguale, che non scrive niente e non va annunciata
     * @param sportChanged se lo sport è cambiato: una scheda eseguita unita all'orologio arrivato prima, e la seduta in
     *        programma che l'allenamento chiude va rifatta
     */
    public record Merged(UUID activityId, boolean observed, boolean changed, boolean sportChanged) {

        /** Lo sport non cambia: una seconda app del telefono porta solo i buchi. */
        public Merged(UUID activityId, boolean observed, boolean changed) {
            this(activityId, observed, changed, false);
        }
    }

    /**
     * Come la sessione arrivata sta con un allenamento già salvato. {@code SAME_SOURCE_AGAIN}: una seconda app dello stesso
     * telefono, o dal 20/11 una seconda registrazione della stessa fonte esterna a meno di un'ora - senza un'osservazione sua.
     */
    private enum Match { NONE, ANOTHER_SOURCE, SAME_SOURCE_AGAIN }

    /**
     * Quello che {@link #isSameWorkoutAs} ha trovato.
     *
     * @param onlyTheHour se le unisce solo la regola dell'ora ({@link #SAME_DISCIPLINE_WINDOW}): le altre, il tratto in comune
     *        o la durata, le avrebbero tenute due - e allora i numeri sono quelli della registrazione più lunga
     */
    private record Found(Match how, boolean onlyTheHour) {
        static final Found NOTHING = new Found(Match.NONE, false);
    }

    private final ActivityRepository activities;
    private final ActivitySourceRepository sources;

    public DuplicateWorkoutMerge(ActivityRepository activities, ActivitySourceRepository sources) {
        this.activities = activities;
        this.sources = sources;
    }

    /**
     * Folds an incoming import into an activity already on file, when they are the same workout.
     *
     * @return the id of the surviving activity, or null when this is a workout we have not seen and
     *         the caller should store it normally
     */
    public UUID mergeInto(UUID userId, NewActivity incoming) {
        Merged merged = merge(userId, incoming, null);
        return merged == null ? null : merged.activityId();
    }

    /**
     * {@link #mergeInto}, saying also whether the session got an observation of its own and whether
     * the workout changed: a second app on the same phone gets none, and sent again unchanged it
     * writes nothing ({@link Merged}).
     *
     * @param title il nome che la sessione porta: quello della scheda, che diventa il nome dell'allenamento quando la
     *        scheda si unisce all'orologio arrivato prima
     * @return the surviving activity, or null when this is a workout we have not seen
     */
    public Merged merge(UUID userId, NewActivity incoming, String title) {
        Instant start = incoming.startTime();
        if (start == null) {
            return null;
        }

        // Nearest first, chosen here rather than in an ORDER BY. The query that sorted by distance
        // from this instant was SQL wearing JPQL's clothes, Hibernate rejected it while building the
        // context, and the application stopped starting - in production, where it was found. This is
        // arithmetic over a handful of rows and it belongs where it can be tested without a database.
        Activity existing = null;
        Found how = Found.NOTHING;
        long nearest = Long.MAX_VALUE;
        // The widest of the windows: the same discipline within the hour (20/11), a scheda and its watch thirty minutes,
        // two devices twenty, and the predicate below holds each pair to its own.
        for (Activity candidate : activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId,
                start.minus(SAME_DISCIPLINE_WINDOW), start.plus(SAME_DISCIPLINE_WINDOW))) {
            Found match = isSameWorkoutAs(userId, candidate, incoming);
            long apart = Math.abs(Duration.between(candidate.getStartTime(), start).toSeconds());
            if (match.how() != Match.NONE && apart < nearest) {
                existing = candidate;
                how = match;
                nearest = apart;
            }
        }
        if (existing == null) {
            return null;
        }
        if (how.how() == Match.SAME_SOURCE_AGAIN) {
            return absorb(userId, existing, incoming, how.onlyTheHour());
        }
        return fold(userId, existing, incoming, title, how.onlyTheHour());
    }

    /**
     * Unisce un file a un allenamento scelto dall'atleta, senza cercarlo per orario (13/10, il «+» della sua riga: «carica
     * file fit [...] associandoli a quell'allenamento»). Un trail scritto a mano alle 18:33 e il suo orologio partito alle
     * 17:43 non si sarebbero mai trovati con {@link #merge}. Le regole dell'unione sono quelle di sempre ({@link #fold}):
     * il dispositivo vince sui numeri scritti a mano, e il giudizio si rifa' se lo sport cambia.
     *
     * @return l'allenamento unito, o null quando non c'e' piu' (cancellato prima dell'import): allora il file fa come un
     *         caricamento qualunque
     */
    public Merged mergeOnto(UUID userId, UUID activityId, NewActivity incoming, String title) {
        Activity chosen = activityId == null ? null : activities.findByIdAndUserId(activityId, userId).orElse(null);
        return chosen == null ? null : fold(userId, chosen, incoming, title, false);
    }

    /**
     * L'unione di un allenamento nuovo in uno che c'e': la parte di {@link #merge} dopo la scelta.
     *
     * @param onlyTheHour unite dalla sola regola dell'ora: i numeri li decide prima {@link #theLongerCounts}
     */
    private Merged fold(UUID userId, Activity existing, NewActivity incoming, String title, boolean onlyTheHour) {
        // Only the selected row needs a legacy primary snapshot. Doing this for every nearby
        // candidate multiplied writes and introduced count-then-insert races on irrelevant rows.
        sources.ensurePrimary(existing);

        // La scheda, letta prima che l'orologio riempia la riga: quello che decide lei, lo decide su di sé.
        NewActivity scheda = fromTheApp(incoming.source()) ? incoming
                : fromTheApp(existing.getSource()) ? NewActivity.of(existing) : null;
        String deviceSport = scheda == incoming ? existing.getSportType() : incoming.sportType();
        String sportBefore = existing.getSportType();
        enrich(existing, onlyTheHour ? theLongerCounts(existing, incoming) : incoming);
        if (scheda != null) {
            schedaDecides(existing, scheda, SportType.normalize(scheda.sportType())
                    .takesTheDistanceOf(SportType.normalize(deviceSport)));
        }
        String name = scheda == incoming ? ActivityService.cleanTitle(title) : null;
        if (name != null) {
            existing.setTitle(name);
        }
        boolean sportChanged = !Objects.equals(sportBefore, existing.getSportType());
        if (sportChanged) {
            // Il giudizio paragonava la seduta con lo storico del suo sport, e lo sport non è più quello.
            existing.setEffectiveness(null);
        }
        // An observation row keeps the complete normalized input and has no provider-count limit
        // (V88: before it, a column remembered one extra recording and made a third impossible).
        sources.record(userId, existing.getId(), incoming);
        activities.save(existing);

        log.info("Merged an incoming {} workout into activity {} for user {}: same session, one row",
                incoming.source(), existing.getId(), userId);
        return new Merged(existing.getId(), true, true, sportChanged);
    }

    /**
     * Una seconda app dello stesso telefono: porta quello che l'allenamento non ha, e nient'altro.
     *
     * <p>Solo i buchi, calorie comprese: quelle dell'allenamento sono già misurate dal telefono, o da
     * chi ci si è unito, e due misure che si danno il cambio riscriverebbero la riga a ogni
     * sincronizzazione. Nessuna osservazione (vedi la classe). Uguale a prima, nessuna scrittura.
     */
    private Merged absorb(UUID userId, Activity existing, NewActivity incoming, boolean onlyTheHour) {
        NewActivity before = NewActivity.of(existing);
        if (onlyTheHour && muchLonger(incoming, before) && measured(existing.getSource())) {
            // La corsa dopo il riscaldamento dello stesso orologio: la riga e' del riscaldamento, i numeri della corsa. Con la
            // guardia di theLongerCounts (revisione del 20/11): una seduta dell'app resta la misura di se stessa, e un
            // orologio dimenticato acceso tre ore non le scrive sopra durata e calorie.
            rereadFrom(existing, incoming);
        }
        enrich(existing, NewActivity.of(existing).gapsFilledBy(incoming));
        if (NewActivity.of(existing).equals(before)) {
            return new Merged(existing.getId(), false, false);
        }
        activities.save(existing);
        log.info("Folded a second {} recording into activity {} for user {}: one phone, two apps",
                incoming.source(), existing.getId(), userId);
        return new Merged(existing.getId(), false, true);
    }

    /**
     * Whether these are two recordings of one session, and how they go together.
     *
     * <p>Same sport and close enough in time. The sport check is what stops an early run and the
     * weights straight afterwards being collapsed into one, and it is why the window can be as
     * generous as twenty minutes. Duration and distance veto a contradiction. These come first
     * because they cost nothing; the provider check below is a query.
     *
     * <p><b>Una scheda eseguita e il suo dispositivo</b> hanno la regola loro (10/10, {@link #aSchedaAndItsDevice}): lo
     * sport è uno dei nomi con cui il dispositivo la registra, partono entro trenta minuti e hanno in comune metà della
     * più lunga; la durata non veta, perché la sovrapposizione dice già quanto si somigliano. <b>Una seduta dell'app che
     * non è palestra</b> (a blocchi, o dal vivo) e un dispositivo dello stesso sport: entro venti minuti, e con metà della
     * più corta in comune al posto del veto di durata e distanza ({@link #shareHalfOfTheShorter}).
     *
     * <p><b>La regola dell'ora</b> (20/11, {@link #SAME_DISCIPLINE_WINDOW}) viene prima di tutte: la stessa disciplina
     * ({@link #sameDiscipline}) a meno di un'ora è lo stesso allenamento, e durata, distanza e tratto in comune non vetano.
     * Le altre regole dicono ancora se le due si somigliano ({@link Found#onlyTheHour}), cioè quali numeri tenere.
     *
     * <p>Una registrazione di una fonte che ha già visto questo allenamento si unisce senza un'osservazione sua: un telefono,
     * che raccoglie molte app, se si sovrappongono per l'80% della più corta ({@link #SAME_RECORDING_OVERLAP}); ogni fonte
     * esterna entro l'ora. Due righe che l'atleta fa da sé - due sedute dell'app, due scritte a mano, due foto - restano due.
     */
    private Found isSameWorkoutAs(UUID userId, Activity candidate, NewActivity incoming) {
        if (candidate.getSportType() == null || incoming.sportType() == null) {
            return Found.NOTHING;
        }
        // In the predicate rather than left to the query's bounds alone. The tests mock the
        // repository, so a candidate comes back whatever window is asked for, and the rule that
        // actually decides "same workout" was invisible to every one of them.
        long apart = Math.abs(Duration.between(candidate.getStartTime(), incoming.startTime()).toSeconds());
        boolean withinTheHour = apart < SAME_DISCIPLINE_WINDOW.toSeconds() && sameDiscipline(candidate, incoming);
        boolean byTheOtherRules = byTheOtherRules(userId, candidate, incoming, apart);
        if (!withinTheHour && !byTheOtherRules) {
            return Found.NOTHING;
        }
        boolean onlyTheHour = !byTheOtherRules;
        boolean sameSource = candidate.getSource() != null
                && candidate.getSource().equalsIgnoreCase(incoming.source());
        if (!sameSource && !sources.existsProvider(userId, candidate.getId(), incoming.source())) {
            return new Found(Match.ANOTHER_SOURCE, onlyTheHour);
        }
        // La stessa fonte un'altra volta: un telefono che raccoglie molte app, con il tratto in comune; o dal 20/11 una
        // fonte esterna qualunque entro l'ora. Mai due righe che l'atleta fa da sé (due sedute dell'app, due scritte a
        // mano, due foto): la seconda l'ha voluta lui.
        if (sharedByManyApps(incoming.source()) && overlapEnough(candidate, incoming)) {
            return new Found(Match.SAME_SOURCE_AGAIN, false);
        }
        return withinTheHour && measured(incoming.source()) && !fromAPhoto(incoming.source())
                ? new Found(Match.SAME_SOURCE_AGAIN, onlyTheHour) : Found.NOTHING;
    }

    /**
     * Le regole di prima della regola dell'ora (20/11): una scheda e il suo dispositivo, o lo stesso sport a venti minuti con
     * la durata e la distanza che non si contraddicono (o, per una seduta dell'app che non è palestra, il tratto in comune).
     * Dicono se due registrazioni si somigliano abbastanza da prendere i numeri l'una dall'altra con le regole di sempre.
     */
    private boolean byTheOtherRules(UUID userId, Activity candidate, NewActivity incoming, long apart) {
        if (aSchedaAndItsDevice(userId, candidate, incoming)) {
            return apart <= SCHEDA_AND_DEVICE_WINDOW.toSeconds() && shareHalfOfTheLonger(candidate, incoming);
        } else {
            if (!sameSport(candidate, incoming) || apart > SAME_WORKOUT_WINDOW.toSeconds()) {
                return false;
            }
            // Time and sport find candidates; duration and distance veto contradictions. Missing data
            // never vetoes, because gym sessions commonly have neither distance nor moving time.
            // Tranne per una seduta dell'app che non e' palestra - a blocchi (09/10) o dal vivo (10/10): i metri di una
            // seduta a blocchi sono le ripetute spuntate e la sua durata va fino a «Termina», quindi l'orologio della
            // stessa corsa - con il riscaldamento e i recuperi corsi - li contraddice sempre. Li' decide il tratto in
            // comune: solo lo sport e i venti minuti univano anche un riscaldamento registrato a parte sull'orologio, e i
            // suoi 2 km prendevano il posto dei 10 del telefono (revisione dell'architetto del lotto 1). Metà della più
            // corta e non della più lunga, come per una scheda: il tempo del telefono si allunga fino a «Termina» o allo
            // STOP, e le ripetute chiuse un'ora dopo l'orologio restavano due (scan del lotto 1).
            boolean fromTheAppNotTheGym = blockSession(candidate.getSource(), candidate.getSportType())
                    || blockSession(incoming.source(), incoming.sportType());
            return fromTheAppNotTheGym ? shareHalfOfTheShorter(candidate, incoming)
                    : compatible(candidate.getDurationSeconds(), incoming.durationSeconds(), 300, 0.25)
                    && compatible(number(candidate.getDistanceMeters()), incoming.distanceMeters(), 500, 0.15);
        }
    }

    /**
     * La stessa disciplina, per la regola dell'ora (20/11): lo stesso sport; o una seduta dell'app e il dispositivo che la
     * chiama con un altro nome ({@link #sameSport}) - tranne una corsa o un trail per una scheda di palestra o a stazioni,
     * perché il riscaldamento corso prima di un Hyrox è una corsa e non l'Hyrox. Due dispositivi restano a sport identico:
     * il CrossFit dell'orologio non è la palestra del telefono.
     */
    static boolean sameDiscipline(Activity candidate, NewActivity incoming) {
        if (!sameSport(candidate, incoming)) {
            return false;
        }
        SportType mine = SportType.normalize(candidate.getSportType());
        SportType theirs = SportType.normalize(incoming.sportType());
        boolean aStationScheda = mine.recordedUnderOtherNames() || theirs.recordedUnderOtherNames();
        boolean aRun = mine == SportType.RUNNING || mine == SportType.TRAIL
                || theirs == SportType.RUNNING || theirs == SportType.TRAIL;
        return mine == theirs || !(aStationScheda && aRun);
    }

    /**
     * Quale registrazione porta i numeri quando le unisce solo l'ora (20/11) e una dura più del doppio dell'altra. Il
     * riscaldamento di dodici minuti non prende il posto della corsa di cinquanta, in nessuno dei due ordini: arrivato dopo
     * porta solo quello che manca, arrivato prima cede i suoi numeri alla corsa misurata. Ma una seduta dell'app resta la
     * misura di sé stessa: l'orologio dimenticato acceso tre ore dopo la palestra porta solo quello che manca. Lunghe
     * simili, le regole di sempre ({@link #enrich}).
     *
     * @return quello che {@link #enrich} deve usare
     */
    private static NewActivity theLongerCounts(Activity existing, NewActivity incoming) {
        NewActivity before = NewActivity.of(existing);
        if (muchLonger(incoming, before) && measured(incoming.source()) && measured(existing.getSource())) {
            rereadFrom(existing, incoming);
            return incoming;
        }
        return muchLonger(incoming, before) || muchLonger(before, incoming) ? before.gapsFilledBy(incoming) : incoming;
    }

    /**
     * {@link #theLongerCounts} per la ricostruzione dopo aver tolto una fonte ({@code ActivityService}), una regola per le due
     * strade (revisione del 20/11): fra le registrazioni che restano, quella che dura più del doppio di ognuna delle altre,
     * se sono tutte misurate. Senza, la riga tornava ai numeri del riscaldamento perché la sua fonte è più in alto.
     */
    static java.util.Optional<NewActivity> theLongestCounts(java.util.List<NewActivity> remaining) {
        if (remaining.size() < 2 || !remaining.stream().allMatch(one -> measured(one.source()))) {
            return java.util.Optional.empty();
        }
        return remaining.stream().filter(one -> remaining.stream().allMatch(other -> other == one || muchLonger(one, other)))
                .findFirst();
    }

    /** Se {@code longer} dura più del doppio di {@code other}; senza le due durate, no. */
    private static boolean muchLonger(NewActivity longer, NewActivity other) {
        Integer a = longer.durationSeconds();
        Integer b = other.durationSeconds();
        return a != null && b != null && a > 0 && b > 0 && a > 2L * b;
    }

    /**
     * Una scheda di palestra o a stazioni fatta con «Esegui», e un dispositivo che può averla registrata con uno dei suoi
     * nomi ({@link SportType#recordedAs}). La scheda è la sessione arrivata, o la riga già qui: sua, o di un dispositivo
     * che una scheda ha già fatto suo (l'orologio arrivato prima di «Termina»), che una seconda app del telefono deve
     * ancora ritrovare. Due dispositivi fra loro e le righe scritte a mano restano a sport identico.
     */
    private boolean aSchedaAndItsDevice(UUID userId, Activity candidate, NewActivity incoming) {
        SportType mine = SportType.normalize(candidate.getSportType());
        SportType theirs = SportType.normalize(incoming.sportType());
        if (fromTheApp(incoming.source())) {
            return theirs.recordedUnderOtherNames() && theirs.recordedAs(mine) && measured(candidate.getSource());
        }
        if (!measured(incoming.source()) || !mine.recordedUnderOtherNames() || !mine.recordedAs(theirs)) {
            return false;
        }
        // Per ultima, perché è una query, e solo per i pochi candidati che la tabella non ha già escluso.
        return fromTheApp(candidate.getSource()) || (measured(candidate.getSource())
                && sources.existsProvider(userId, candidate.getId(), Activity.SOURCE_IN_APP));
    }

    /**
     * Lo stesso sport, o una seduta dell'app e un dispositivo che quello sport lo chiama con un altro nome (26/10): il trail
     * dal vivo e la «Corsa» del telefono, che un trail non lo conosce ({@link SportType#recordedAs}). Luca: <i>«Non li
     * unisce, forse perché salute lo importa come corsa anziché come trail running?»</i>. Due dispositivi fra loro restano
     * a sport identico, come le righe scritte a mano.
     */
    private static boolean sameSport(Activity candidate, NewActivity incoming) {
        if (candidate.getSportType().equals(incoming.sportType())) {
            return true;
        }
        SportType mine = SportType.normalize(candidate.getSportType());
        SportType theirs = SportType.normalize(incoming.sportType());
        return fromTheApp(candidate.getSource()) && measured(incoming.source()) && mine.recordedAs(theirs)
                || fromTheApp(incoming.source()) && measured(candidate.getSource()) && theirs.recordedAs(mine);
    }

    private static boolean sharedByManyApps(String source) {
        return source != null && SHARED_BY_MANY_APPS.contains(source.toUpperCase(Locale.ROOT));
    }

    /**
     * Inizio e fine, non solo l'inizio: il tratto in comune è almeno l'80% della più corta. Senza una
     * durata non si sa dove finisce, e non si unisce.
     */
    private static boolean overlapEnough(Activity candidate, NewActivity incoming) {
        long shared = sharedSeconds(candidate, incoming);
        return shared > 0 && shared >= SAME_RECORDING_OVERLAP
                * Math.min(candidate.getDurationSeconds(), incoming.durationSeconds());
    }

    /** Una scheda e il suo dispositivo: il tratto in comune è almeno metà della più lunga ({@link #SAME_SESSION_SHARE}). */
    private static boolean shareHalfOfTheLonger(Activity candidate, NewActivity incoming) {
        long shared = sharedSeconds(candidate, incoming);
        return shared > 0 && shared >= SAME_SESSION_SHARE
                * Math.max(candidate.getDurationSeconds(), incoming.durationSeconds());
    }

    /**
     * Una seduta dell'app che non è palestra e un dispositivo della stessa corsa: il tratto in comune è almeno metà della
     * più corta ({@link #SAME_SESSION_SHARE}). Della più corta perché la durata del telefono arriva fino a «Termina» o allo
     * STOP, che si premono anche un'ora dopo; un riscaldamento registrato a parte non si sovrappone, e resta suo.
     */
    private static boolean shareHalfOfTheShorter(Activity candidate, NewActivity incoming) {
        long shared = sharedSeconds(candidate, incoming);
        return shared > 0 && shared >= SAME_SESSION_SHARE
                * Math.min(candidate.getDurationSeconds(), incoming.durationSeconds());
    }

    /** I secondi che le due registrazioni hanno in comune; zero senza una durata, perché non si sa dove finisce. */
    private static long sharedSeconds(Activity candidate, NewActivity incoming) {
        Integer mine = candidate.getDurationSeconds();
        Integer theirs = incoming.durationSeconds();
        if (mine == null || theirs == null || mine <= 0 || theirs <= 0) {
            return 0;
        }
        long myStart = candidate.getStartTime().getEpochSecond();
        long theirStart = incoming.startTime().getEpochSecond();
        return Math.min(myStart + mine, theirStart + theirs) - Math.max(myStart, theirStart);
    }

    private static boolean compatible(Number left, Number right, double absolute, double relative) {
        if (left == null || right == null || left.doubleValue() <= 0 || right.doubleValue() <= 0) {
            return true;
        }
        double larger = Math.max(left.doubleValue(), right.doubleValue());
        return Math.abs(left.doubleValue() - right.doubleValue()) <= Math.max(absolute, larger * relative);
    }

    private static Double number(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    /**
     * Una seduta dell'app che non e' palestra: a blocchi, chiusa nel tracker (V154), o registrata dal vivo (V158). I suoi
     * numeri sono del telefono - i metri delle ripetute spuntate o del GPS, il tempo fino a «Termina» o allo STOP, il passo
     * e il carico calcolati da quelli - e l'orologio della stessa corsa li sostituisce invece di contraddirli.
     */
    private static boolean blockSession(String source, String sport) {
        return Activity.SOURCE_IN_APP.equalsIgnoreCase(String.valueOf(source)) && sport != null
                && !SportType.STRENGTH.id().equals(sport);
    }

    /** A row somebody typed from memory, whose figures are our estimate rather than a measurement. */
    private static boolean handWritten(String source) {
        return Activity.SOURCE_MANUAL.equals(source);
    }

    /** Una riga letta dallo screen di un orologio, mandato in chat ({@link Activity#SOURCE_PHOTO}). */
    static boolean fromAPhoto(String source) {
        return Activity.SOURCE_PHOTO.equals(source);
    }

    /**
     * Se i numeri della sessione arrivata valgono piu' di quelli della riga: scritto a mano, poi letto da una foto, poi
     * misurato da un dispositivo (10/10). Fra pari non sostituisce niente, come sempre.
     */
    static boolean outranks(String incoming, String existing) {
        if (handWritten(existing)) {
            return measured(incoming);
        }
        return fromAPhoto(existing) && measured(incoming) && !fromAPhoto(incoming);
    }

    /**
     * Fills in what the surviving row does not know, and upgrades an estimate to a measurement.
     *
     * <p>Nothing already known is overwritten except the calories - and, since 10/10, every figure of a row written by
     * hand or read from a photo, when what arrives ranks above it ({@link #outranks}) - and the calories are the point of
     * the whole merge for a gym session: the in-app row carries our MET estimate from
     * duration and body mass, the provider row carries what a strap measured, and the second is worth
     * more than the first.
     *
     * <p>Package-private for the one other caller: a workout a provider sends <em>again</em>, whose
     * new values fill the gaps the same way ({@code ActivityService.fillGaps}).
     */
    static void enrich(Activity existing, NewActivity incoming) {
        // Una seduta a blocchi e poi l'orologio: i numeri della seduta sono la nostra stima (i metri delle ripetute
        // spuntate: 6 km dove l'orologio ne ha misurati 9,5), e quelli misurati li sostituiscono. La riga resta della
        // seduta, che e' il collegamento alle ripetute.
        if (blockSession(existing.getSource(), existing.getSportType()) && measured(incoming.source())) {
            replaceWhenMeasured(existing, incoming);
        }
        // Una riga scritta a mano, o letta da una foto, e poi qualcosa che conta di piu': la foto sopra a quello scritto,
        // il dispositivo sopra a tutti e due, con ogni cifra che porta (10/10, Luca: «se arriva allenamento da fonte
        // esterna vince lui»). Fino ad allora una corsa scritta a mano teneva i suoi numeri davanti a quelli dell'orologio.
        if (outranks(incoming.source(), existing.getSource())) {
            replaceWhenMeasured(existing, incoming);
            replaceTheReadings(existing, incoming);
        }
        if (existing.getDurationSeconds() == null) {
            existing.setDurationSeconds(incoming.durationSeconds());
        }
        if (existing.getMovingTimeSeconds() == null) {
            existing.setMovingTimeSeconds(incoming.movingTimeSeconds());
        }
        if (existing.getDistanceMeters() == null && incoming.distanceMeters() != null) {
            existing.setDistanceMeters(ActivityService.scale(incoming.distanceMeters(), 1));
        }
        if (existing.getAvgHr() == null && incoming.avgHeartRate() != null) {
            existing.setAvgHr(ActivityService.toShort(incoming.avgHeartRate()));
        }
        if (existing.getMaxHr() == null && incoming.maxHeartRate() != null) {
            existing.setMaxHr(ActivityService.toShort(incoming.maxHeartRate()));
        }
        if (existing.getAvgPaceSecondsPerKm() == null && incoming.avgPaceSecondsPerKm() != null) {
            existing.setAvgPaceSecondsPerKm(ActivityService.scale(incoming.avgPaceSecondsPerKm(), 1));
        }
        if (existing.getAvgPowerWatts() == null && incoming.avgPowerWatts() != null) {
            existing.setAvgPowerWatts(ActivityService.toShort(incoming.avgPowerWatts()));
        }
        if (existing.getMaxPowerWatts() == null && incoming.maxPowerWatts() != null) {
            existing.setMaxPowerWatts(ActivityService.toShort(incoming.maxPowerWatts()));
        }
        if (existing.getAvgCadence() == null && incoming.avgCadence() != null) {
            existing.setAvgCadence(ActivityService.toShort(incoming.avgCadence()));
        }
        if (existing.getElevationGainMeters() == null && incoming.elevationGainMeters() != null) {
            existing.setElevationGainMeters(ActivityService.scale(incoming.elevationGainMeters(), 1));
        }
        if (existing.getTrainingLoad() == null && incoming.trainingLoad() != null) {
            existing.setTrainingLoad(ActivityService.scale(incoming.trainingLoad(), 1));
        }
        // The exception, and the reason it is one: measured beats our own estimate. Which is also
        // why a hand-written row is not allowed to do it - its calories are the same MET estimate
        // the surviving row may already hold, and letting it overwrite a strap's measurement would
        // run the rule backwards.
        // A session finished in the application is an estimate too (S-072: it now merges like every
        // other source), so it never overwrites a watch's measured figure either.
        if (incoming.calories() != null && measured(incoming.source())) {
            existing.setCalories(incoming.calories());
        }
    }

    /** Un orologio, un file, il telefono: non una riga scritta a mano, non una seduta fatta qui. */
    private static boolean measured(String source) {
        return !handWritten(source) && !fromTheApp(source);
    }

    /** Una seduta fatta qui: di palestra o a blocchi, con «Esegui», o dal vivo, con START. */
    static boolean fromTheApp(String source) {
        return Activity.SOURCE_IN_APP.equalsIgnoreCase(String.valueOf(source));
    }

    /**
     * Quello che una seduta fatta con «Esegui» decide dell'allenamento a cui si unisce un dispositivo, in qualunque ordine
     * arrivino e quando la riga si ricostruisce da quello che resta ({@code ActivityService}): una regola, due strade
     * (10/10).
     *
     * <p><b>Lo sport</b>, sempre: l'atleta l'ha scelto premendo «Esegui», e il telefono dice «palestra» perché un Hyrox
     * non lo conosce. Senza, l'orologio arrivato prima di «Termina» teneva il suo, e la seduta Hyrox in programma
     * restava da fare. <b>La durata della palestra</b>, che è il suo tempo da «Esegui» a «Termina» e che la palestra
     * arrivata per prima già teneva; una seduta a blocchi la lascia al dispositivo (09/10). <b>Metri e passo</b> quando il
     * dispositivo ha registrato un altro sport: quello che ha misurato non è la seduta - al chiuso il GPS di un Hyrox non
     * sa dove sei (Luca: «metri dalla scheda»). Tranne l'OCR con una corsa o un trail, che si corre all'aperto
     * ({@link SportType#takesTheDistanceOf}). Un valore che la seduta non ha non cancella quello del dispositivo.
     *
     * @param deviceMeasuredTheDistance se metri e passo del dispositivo sono quelli della seduta
     */
    static void schedaDecides(Activity row, NewActivity scheda, boolean deviceMeasuredTheDistance) {
        row.setSportType(scheda.sportType());
        if (!blockSession(scheda.source(), scheda.sportType())) {
            if (scheda.durationSeconds() != null) {
                row.setDurationSeconds(scheda.durationSeconds());
            }
            if (scheda.movingTimeSeconds() != null) {
                row.setMovingTimeSeconds(scheda.movingTimeSeconds());
            }
        }
        if (!deviceMeasuredTheDistance) {
            if (scheda.distanceMeters() != null) {
                row.setDistanceMeters(ActivityService.scale(scheda.distanceMeters(), 1));
            }
            if (scheda.avgPaceSecondsPerKm() != null) {
                row.setAvgPaceSecondsPerKm(ActivityService.scale(scheda.avgPaceSecondsPerKm(), 1));
            }
        }
    }

    /**
     * Una lettura nuova della stessa foto (10/10): ogni cifra che porta prende il posto di quella letta prima, calorie
     * comprese. Fra due foto non decide l'ordine delle fonti ({@link #outranks}), che le mette alla pari: decide l'atleta,
     * che ha confermato la seconda.
     */
    static void rereadFrom(Activity existing, NewActivity incoming) {
        replaceWhenMeasured(existing, incoming);
        replaceTheReadings(existing, incoming);
        if (incoming.calories() != null) {
            existing.setCalories(incoming.calories());
        }
    }

    /**
     * Il resto di quello che un dispositivo ha misurato, sopra a una riga scritta a mano o letta da una foto: il battito,
     * la cadenza, il dislivello, la potenza (10/10). Un valore che il dispositivo non ha non cancella quello della riga.
     */
    private static void replaceTheReadings(Activity existing, NewActivity incoming) {
        if (incoming.avgHeartRate() != null) {
            existing.setAvgHr(ActivityService.toShort(incoming.avgHeartRate()));
        }
        if (incoming.maxHeartRate() != null) {
            existing.setMaxHr(ActivityService.toShort(incoming.maxHeartRate()));
        }
        if (incoming.avgCadence() != null) {
            existing.setAvgCadence(ActivityService.toShort(incoming.avgCadence()));
        }
        if (incoming.elevationGainMeters() != null) {
            existing.setElevationGainMeters(ActivityService.scale(incoming.elevationGainMeters(), 1));
        }
        if (incoming.avgPowerWatts() != null) {
            existing.setAvgPowerWatts(ActivityService.toShort(incoming.avgPowerWatts()));
        }
        if (incoming.maxPowerWatts() != null) {
            existing.setMaxPowerWatts(ActivityService.toShort(incoming.maxPowerWatts()));
        }
    }

    /** Quello che l'orologio ha misurato prende il posto della stima di una seduta a blocchi. */
    private static void replaceWhenMeasured(Activity existing, NewActivity incoming) {
        if (incoming.durationSeconds() != null) {
            existing.setDurationSeconds(incoming.durationSeconds());
        }
        if (incoming.movingTimeSeconds() != null) {
            existing.setMovingTimeSeconds(incoming.movingTimeSeconds());
        }
        if (incoming.distanceMeters() != null) {
            existing.setDistanceMeters(ActivityService.scale(incoming.distanceMeters(), 1));
        }
        if (incoming.avgPaceSecondsPerKm() != null) {
            existing.setAvgPaceSecondsPerKm(ActivityService.scale(incoming.avgPaceSecondsPerKm(), 1));
        }
        if (incoming.trainingLoad() != null) {
            existing.setTrainingLoad(ActivityService.scale(incoming.trainingLoad(), 1));
        }
    }
}
