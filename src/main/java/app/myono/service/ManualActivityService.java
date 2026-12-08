package app.myono.service;

import app.myono.dto.TextLimits;

import app.myono.dto.ManualActivityForm;
import app.myono.event.ActivityImportedEvent;
import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SorenessArea;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Training the athlete writes down themselves, because nothing recorded it.
 *
 * <p>The gap this closes: a run tracked on a watch arrives through the phone or a .FIT file, and a gym
 * session opened in the tracker records itself. Everything else — the walk to work, the weights done
 * without opening the app, an hour of padel — existed only in the athlete's head. It was missing from
 * the week strip, from the weekly targets, from the energy figure and from everything the coach reads.
 *
 * <p><b>One discipline per entry.</b> The form offers a single dropdown, so two disciplines cannot
 * arrive as one row; this service does not have to defend against it, and that is the point of the
 * shape. A row carrying "run and then weights" would have one duration to split between two sports,
 * a distance meaningless to half of it, and would settle two different weekly targets at once.
 *
 * <p>What it writes is an ordinary {@link Activity}, with {@code source = MANUAL} so it is always
 * distinguishable from something a device measured, and the same {@link ActivityImportedEvent} the
 * importers publish — which is what makes a manual entry tick off the planned session for the day,
 * refresh the dashboard and reach the coach, without any of them knowing this feature exists.
 *
 * <p><b>Su un giorno passato, fino a sette indietro</b> (14/11 e 15/11). Un tester: <i>«ieri sera mi sono allenato e l'ho
 * scritto sta mattina ma non capisco come inserirlo nella giornata di ieri»</i>: l'allenamento nasceva adesso, e contava
 * oggi. Ora il foglio dice «Oggi», «Ieri» o «Altro giorno» ({@link ManualActivityForm#dayIn}), il coach in chat passa il
 * giorno ({@code CoachGestures.proposeManualWorkout}), e per tutti e due il giorno vale da oggi a {@link #DAYS_BACK}
 * giorni fa, nel fuso dell'atleta. La seduta in programma di quel giorno la chiude l'evento dell'import, a qualunque
 * giorno ({@code PlannedSessionService.onWorkoutRecorded}). Senza ora: oggi e' adesso, un giorno passato e' mezzogiorno
 * ({@link #startOf}).
 */
@Service
public class ManualActivityService {

    private static final Logger log = LoggerFactory.getLogger(ManualActivityService.class);

    /**
     * What the form offers: every discipline an athlete can declare, and «something else». Anything else is a
     * request this application did not draw. Erano quattro - corsa, camminata, palestra, altro - e un atleta che
     * aveva dichiarato il nuoto non poteva segnare una nuotata (03/10: <i>«aggiungi le discipline»</i>).
     */
    private static final Set<SportType> OFFERED = java.util.Collections.unmodifiableSet(offered());

    /** Le discipline del foglio, anche per il coach che propone un allenamento scritto in chat ({@code CoachGestures}). */
    public static Set<SportType> recordable() {
        return OFFERED;
    }

    /** Modificabile: la vista che non si cambia la fa chi lo mette nel campo, dove SpotBugs la vede (13/11). */
    private static Set<SportType> offered() {
        Set<SportType> all = java.util.EnumSet.copyOf(SportType.declarable());
        all.add(SportType.OTHER);
        return all;
    }

    /** Bounds a session may plausibly fall inside; past them it is a typo, not a workout. */
    private static final int MAX_SECONDS = 12 * 60 * 60;
    private static final BigDecimal MAX_KM = new BigDecimal("300");

    /**
     * Quanti giorni indietro si scrive un allenamento, dal foglio «Registra» e dal coach in chat: sette, una costante per
     * le due strade (Luca, 15/11: <i>«Il coach deve poter registrare allenamenti fino a 7 giorni passati»</i>, e poi
     * <i>«anche il foglio «Registra un allenamento» arriva a 7 giorni»</i>). Fino al 15/11 il foglio ne aveva tre, legati
     * ai giorni in cui una seduta passata si cambia ancora ({@link PlannedSession#DAYS_STILL_CHANGEABLE}): quella regola
     * vale per i gesti sulle sedute (correggere, saltare, rimettere, spostare), non per registrare quello che si e' fatto.
     * La seduta in programma di quel giorno, se e' ancora da fare, la chiude l'evento dell'import anche dal quarto al
     * settimo giorno ({@code PlannedSessionService.onWorkoutRecorded}, come per un orologio che sincronizza dopo), e Luca
     * l'ha voluto. Oltre, il coach lo dice con la sua frase ({@code chat.manualWorkout.tooFarBack}).
     */
    public static final int DAYS_BACK = 7;

    /** As long as the column behind the title, so a description is cut rather than failing a write. */
    private static final int MAX_DESCRIPTION = TextLimits.MANUAL_ACTIVITY_DESCRIPTION;

    private final ActivityRepository activities;
    private final IdGenerator ids;
    private final ManualEffort effort;
    private final UserService users;
    private final AthleteLanguage language;
    private final org.springframework.context.MessageSource messages;
    private final ApplicationEventPublisher events;
    private final DuplicateWorkoutMerge merge;
    private final AthleteClock clock;
    private final PlannedSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final NamedSports namedSports;
    private final ActivityQueryRepository queries;

    public ManualActivityService(ActivityRepository activities, IdGenerator ids,
            ManualEffort effort, UserService users, AthleteLanguage language,
            org.springframework.context.MessageSource messages,
            ApplicationEventPublisher events, DuplicateWorkoutMerge merge, AthleteClock clock,
            PlannedSessionRepository sessions, TrainingPlanRepository plans, NamedSports namedSports,
            ActivityQueryRepository queries) {
        this.queries = queries;
        this.namedSports = namedSports;
        this.activities = activities;
        this.ids = ids;
        this.effort = effort;
        this.users = users;
        this.language = language;
        this.messages = messages;
        this.events = events;
        this.merge = merge;
        this.clock = clock;
        this.sessions = sessions;
        this.plans = plans;
    }

    /**
     * Il primo allenamento di questo sport già scritto quel giorno, nel fuso dell'atleta - dall'orologio, da una foto o a
     * mano - o vuoto. Il coach lo dice nella proposta, prima del «sì» (revisione del 15/11): un giorno passato si scrive
     * a mezzogiorno, e a quell'ora non si unisce alla corsa dell'orologio della sera (la fusione guarda il tempo in comune,
     * {@link DuplicateWorkoutMerge}), quindi la stessa corsa sarebbe due righe. Non si rifiuta: due corse lo stesso giorno
     * possono essere vere. Una lettura del giorno intero, con l'atleta nella query.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<Activity> sameSportOn(UUID userId, SportType sport, LocalDate day) {
        ZoneId zone = clock.zoneOf(userId);
        return activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId, day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1)).stream()
                .filter(activity -> SportType.normalize(activity.getSportType()) == sport)
                .findFirst();
    }

    /**
     * Se un giorno sta prima della settimana di oggi - con {@link #DAYS_BACK} giorni, sempre in quella prima. La settimana
     * va dal lunedi' alla domenica dell'atleta, come quella della home ({@code DashboardService}) e delle parole dei giorni
     * ({@link DaysInWords}). La conferma lo dice (15/11): «Adesso conta nella tua settimana» si diceva anche per la
     * domenica scritta il lunedi'.
     */
    static boolean inLastWeek(LocalDate day, LocalDate today) {
        return day.isBefore(today.with(java.time.DayOfWeek.MONDAY));
    }

    /**
     * Quello che scrive il foglio «Registra un allenamento»: dall'08/12 la palestra vuole la scheda fatta, e senza scheda il
     * foglio non ha il salva (mostra «Carica la scheda che hai fatto»). Un invio senza - una pagina aperta prima del
     * rilascio, o fatta a mano - si rifiuta con la frase; il coach in chat scrive ancora una palestra senza scheda, da
     * {@link #record}.
     */
    @Transactional
    public Recorded recordFromTheSheet(UUID userId, ManualActivityForm form) {
        if (form != null && sportOf(form.sport()) == SportType.STRENGTH && form.plan().isEmpty()) {
            return Recorded.refused("manual.error.card");
        }
        return record(userId, form);
    }

    /**
     * Records one session and hands back what it worked out about it: today or up to {@link #DAYS_BACK} days back, from
     * the sheet and from the coach in the chat. The coach checks the day already when it proposes, and says so with its
     * sentence; it is checked again here, because the «si'» comes later. A gym session with the card that was done (the
     * sheet, since 08/12) becomes that card's workout ({@link #recordTheCard}); without one it is a row with the duration
     * and the muscle groups, as the coach writes it.
     *
     * @return a {@link Recorded} carrying the refusal to show, or the figures the session yielded and the planned
     *         session it ticked off
     */
    @Transactional
    public Recorded record(UUID userId, ManualActivityForm form) {
        SportType sport = sportOf(form == null ? null : form.sport());
        if (sport == null) {
            return Recorded.refused("manual.error.sport");
        }

        // Il giorno, controllato qui e non dal calendario del telefono: min e max sul campo li scrive il browser, e una
        // pagina aperta da ieri o una richiesta fatta a mano mandano quello che vogliono.
        ZoneId zone = clock.zoneOf(userId);
        LocalDate today = LocalDate.now(zone);
        LocalDate day = form.dayIn(today);
        if (day == null || day.isAfter(today) || day.isBefore(today.minusDays(DAYS_BACK))) {
            return Recorded.refused("manual.error.day");
        }

        Integer durationSeconds = form.totalSeconds();
        if (durationSeconds == null || durationSeconds <= 0 || durationSeconds > MAX_SECONDS) {
            return Recorded.refused("manual.error.duration");
        }

        // La palestra con la scheda fatta (08/12): la sua seduta, con gli esercizi e le serie, e non una riga con la durata.
        java.util.Optional<UUID> card = sport == SportType.STRENGTH ? form.plan() : java.util.Optional.empty();
        if (card.isPresent()) {
            return recordTheCard(userId, card.get(), day, today, zone, durationSeconds);
        }

        BigDecimal km = null;
        if (sport.isDistanceBased()) {
            // Two columns, one distance. Either may be left at zero - "5 km" and "800 m" are both
            // whole answers - so they are added and the sum is what has to be a real distance.
            Integer wholeKm = wholeNumber(form.distanceKm());
            Integer metres = wholeNumber(form.distanceM());
            km = BigDecimal.valueOf(wholeKm == null ? 0 : wholeKm)
                    .add(BigDecimal.valueOf(metres == null ? 0 : metres, 3));
            if (km.signum() <= 0 || km.compareTo(MAX_KM) > 0) {
                return Recorded.refused("manual.error.distance");
            }
        }

        String description = null;
        if (sport == SportType.OTHER) {
            description = clean(form.description());
            if (description.isBlank()) {
                return Recorded.refused("manual.error.description");
            }
        }

        Set<SorenessArea> areas = sport == SportType.STRENGTH ? areasOf(form.areas()) : Set.of();

        BigDecimal meters = km == null ? null
                : km.multiply(BigDecimal.valueOf(1000)).setScale(1, RoundingMode.HALF_UP);

        UUID activityId = ids.newId();
        Activity activity = new Activity(activityId, userId, startOf(day, today, zone), sport.id());
        activity.setSource(Activity.SOURCE_MANUAL);
        // An id of its own, so a merge has something to write down as "this recording is accounted
        // for". Every other source gets one from the provider; this row had none, and a row with no
        // id cannot be recorded as merged - which is how the same workout came back on the next sync.
        activity.setExternalId(activityId.toString());
        activity.setDurationSeconds(durationSeconds);
        activity.setMovingTimeSeconds(durationSeconds);
        activity.setTitle(titleFor(userId, sport, areas, description));
        activity.setDistanceMeters(meters);

        // What the session cost, worked out from what was typed: the pace where there is one, the
        // calories against this athlete's own resting metabolism, and a training load on the same
        // scale as an imported workout's.
        //
        // The load is the one that changed. It used to be left empty on the honest grounds that
        // TRIMP needs a heart rate - and the consequence was that an athlete could run ten
        // kilometres, write it down, and watch the readiness ring not move at all. See ManualEffort
        // for how the intensity is derived instead of guessed. Deleting the row takes it all back
        // out again: the ratio is recomputed from the rows that remain, never accumulated.
        // «Altro»: le parole che Java conosce, poi la lettura del nome (14/11); senza né l'una né l'altra il ripiego, 6 MET
        // (15/11, WorkoutEnergyEstimate.metFor). La lettura di un nome nuovo parte adesso, in sottofondo, e quando
        // arriva ricalcola calorie e carico di questo allenamento (repriceFromTheName).
        ManualEffort.Effort cost = effort.of(sport, meters, durationSeconds,
                profileOf(userId), sport == SportType.OTHER
                        ? namedSports.metOf(userId, description).orElse(null) : null);
        activity.setCalories(cost.kcal());
        activity.setAvgPaceSecondsPerKm(cost.paceSecondsPerKm());
        if (cost.trainingLoad() != null) {
            activity.setTrainingLoad(BigDecimal.valueOf(cost.trainingLoad())
                    .setScale(1, RoundingMode.HALF_UP));
        }

        // Through the same funnel as every import, which is what this path never did. Reported as
        // "ho fatto sei sedute questa settimana, non tre": a run recorded by the watch and then
        // written down here was two rows, and WeekProgressRepository counts rows - so the week said
        // three runs where there had been two, and the coach advised on a week that had not happened.
        //
        // Merging rather than refusing. The athlete typing it is not making a mistake: they cannot
        // know whether the sync has already happened, and a box that answers "you already logged
        // that" when nothing is on screen yet is worse than the duplicate. What comes back is the
        // surviving row, so the event below still names an activity that exists.
        UUID merged = merge.mergeInto(userId, asImport(activity, sport));
        if (merged == null) {
            activities.save(activity);
        }
        UUID kept = merged == null ? activityId : merged;
        events.publishEvent(new ActivityImportedEvent(userId, kept));
        log.info("Recorded a manual {} activity for user {}{}", sport.id(), userId,
                merged == null ? "" : " (merged into an activity already on file)");
        return Recorded.saved(cost, tickedBy(userId, kept, day, today), inLastWeek(day, today));
    }

    /**
     * Una palestra fatta con una scheda, dal foglio (08/12): la seduta la scrive {@link WorkoutSessionService#recordDone},
     * con gli esercizi e le serie della scheda, ed entra nello storico come un «Termina»; da lì le calorie e la seduta in
     * programma che ha chiuso, per la conferma. Se un orologio aveva già lo stesso allenamento, la seduta si è unita a lui e
     * la riga di Myono non c'è: la conferma dice solo «registrato».
     *
     * <p><b>Il carico di allenamento è quello della palestra scritta a mano</b> ({@link ManualEffort}, dalla durata): una
     * seduta di «Termina» non ne ha uno, e senza la palestra registrata dal foglio non muoveva più la prontezza, come
     * prima della palestra a mano con il carico (revisione dell'08/12). Solo dove la riga non ne ha già uno: un orologio
     * unito porta il suo.
     */
    private Recorded recordTheCard(UUID userId, UUID planId, LocalDate day, LocalDate today, ZoneId zone, int seconds) {
        Instant[] span = cardSpan(day, today, zone, seconds, Instant.now());
        app.myono.dto.WorkoutStart written = gymSessions.getObject().recordDone(userId, planId, span[0], span[1]);
        if (!written.started()) {
            return Recorded.refused(written.refusalKey() != null ? written.refusalKey() : "manual.error.card");
        }
        java.util.Optional<Activity> row = activities.findByUserIdAndSourceAndExternalId(userId, Activity.SOURCE_IN_APP,
                written.sessionId().toString());
        ManualEffort.Effort load = effort.of(SportType.STRENGTH, null, seconds, profileOf(userId), null);
        row.filter(activity -> activity.getTrainingLoad() == null && load.trainingLoad() != null).ifPresent(activity -> {
            activity.setTrainingLoad(BigDecimal.valueOf(load.trainingLoad()).setScale(1, RoundingMode.HALF_UP));
            activities.save(activity);
        });
        ManualEffort.Effort cost = new ManualEffort.Effort(null, row.map(Activity::getCalories).orElse(null),
                load.trainingLoad());
        Ticked ticked = row.map(activity -> tickedBy(userId, activity.getId(), day, today)).orElse(null);
        return Recorded.saved(cost, ticked, inLastWeek(day, today));
    }

    /**
     * Quando cominciò e finì la palestra di una scheda, dentro al giorno scelto. Un giorno passato a mezzogiorno, come
     * {@link #startOf}. Oggi finita adesso e cominciata quanto è durata prima; ma mai prima della mezzanotte di oggi: alle
     * 00:30 un'ora scritta per «Oggi» cominciava ieri sera, contava nel giorno prima e chiudeva la sua seduta in programma
     * (revisione dell'08/12). Lì comincia a mezzanotte e dura quanto detto, anche se finisce dopo adesso, come la palestra a
     * mano, che comincia adesso.
     *
     * @return l'inizio e la fine
     */
    static Instant[] cardSpan(LocalDate day, LocalDate today, ZoneId zone, int seconds, Instant now) {
        if (!day.equals(today)) {
            Instant noon = startOf(day, today, zone);
            return new Instant[] {noon, noon.plusSeconds(seconds)};
        }
        Instant midnight = today.atStartOfDay(zone).toInstant();
        Instant start = now.minusSeconds(seconds);
        if (start.isBefore(midnight)) {
            return new Instant[] {midnight, midnight.plusSeconds(seconds)};
        }
        return new Instant[] {start, now};
    }

    /**
     * Chi scrive la seduta di una scheda: dato da Spring dopo il costruttore, e letto solo quando serve. Il servizio delle
     * sedute sta sopra al coach, e il coach in chat scrive allenamenti da qui ({@code CoachGestures}): dal costruttore
     * sarebbe un cerchio fra bean (src/main/java/CLAUDE.md).
     */
    private org.springframework.beans.factory.ObjectProvider<WorkoutSessionService> gymSessions;

    @org.springframework.beans.factory.annotation.Autowired
    public void setGymSessions(org.springframework.beans.factory.ObjectProvider<WorkoutSessionService> gymSessions) {
        this.gymSessions = gymSessions;
    }

    /**
     * Le calorie e il carico degli allenamenti salvati con il ripiego, ricalcolati dalla lettura del loro nome appena
     * arrivata (15/11). La chiama il lettore ({@link SportNameReader}) quando scrive una lettura che dice uno sport.
     *
     * <p><b>Perché c'è.</b> Un nome scritto per la prima volta nel foglio, o in «Altro sport» dal vivo, non è ancora letto
     * quando l'allenamento si salva: la lettura parte in quel momento, in sottofondo, e l'allenamento si salva con il
     * ripiego, 6 MET ({@link WorkoutEnergyEstimate#metFor}). Luca: <i>«Se sport è riconosciuto stima»</i>. Quando la lettura arriva, gli allenamenti «Altro» dell'atleta con quel nome
     * - scritti a mano o dal vivo, {@link NamedSports#namedByTheAthlete} - prendono calorie e carico dallo sport letto, con
     * lo stesso conto del foglio ({@link ManualEffort}) e il MET di {@link NamedSports#metOf(SportLoad, String)}, sul
     * tempo di ognuno.
     *
     * <p><b>Sono tutti salvati con il ripiego.</b> La lettura di un nome si scrive una volta: prima di adesso non c'era,
     * quindi ogni allenamento con quel nome l'ha contato senza - con il ripiego, o con le parole che Java conosce
     * («padel»), che {@code metOf} mette prima della lettura e che danno lo stesso numero. <b>Tranne quelli osservati da un
     * dispositivo</b>: un orologio unito a una riga fatta qui la lascia {@code IN_APP} o {@code MANUAL} con i numeri suoi,
     * e la query non li prende ({@link ActivityQueryRepository#namedByTheAthlete}). Si rifà il conto con il profilo
     * di oggi: un peso cambiato da allora sposta di poco anche le calorie.
     *
     * <p><b>Due istruzioni, non una per riga</b>: gli allenamenti con un nome, e i numeri nuovi scritti insieme
     * ({@link ActivityQueryRepository#repriceNamed}); il nome si confronta in Java, con la regola dei nomi
     * ({@link NamedSports#keyOf}). E un evento solo, perché la «Condizione» in cache si rifaccia.
     *
     * @return quanti allenamenti sono stati ricalcolati
     */
    @Transactional
    public int repriceFromTheName(UUID userId, String name, SportLoad read) {
        String key = NamedSports.keyOf(name);
        java.math.BigDecimal met = key == null ? null : NamedSports.metOf(read, name).orElse(null);
        app.myono.dto.AthleteProfile profile = met == null ? null : profileOf(userId);
        if (profile == null) {
            // Niente nome, niente MET o niente profilo: senza profilo non c'erano né calorie né carico da ricalcolare.
            return 0;
        }
        java.util.Map<UUID, ActivityQueryRepository.Priced> priced = new java.util.LinkedHashMap<>();
        for (ActivityQueryRepository.Named workout : queries.namedByTheAthlete(userId)) {
            if (key.equals(NamedSports.keyOf(workout.title()))) {
                ManualEffort.Effort cost = effort.of(SportType.OTHER, null, workout.seconds(), profile, met);
                if (cost.kcal() != null || cost.trainingLoad() != null) {
                    priced.put(workout.id(), new ActivityQueryRepository.Priced(cost.kcal(), cost.trainingLoad() == null
                            ? null : BigDecimal.valueOf(cost.trainingLoad()).setScale(1, RoundingMode.HALF_UP)));
                }
            }
        }
        if (priced.isEmpty()) {
            return 0;
        }
        int repriced = queries.repriceNamed(userId, priced);
        if (repriced > 0) {
            // Uno per atleta, non uno per allenamento: chi ascolta rifà la «Condizione» e i riquadri dell'atleta intero.
            events.publishEvent(new app.myono.event.ActivityChangedEvent(userId, priced.keySet().iterator().next()));
        }
        log.info("Repriced {} named workouts of user {} once their sport was read", repriced, userId);
        return repriced;
    }

    /**
     * Quando comincia l'allenamento, che il foglio non chiede: adesso per oggi, mezzogiorno nel fuso dell'atleta per un
     * giorno passato.
     *
     * <p>Mezzogiorno perche' ogni lettura di «gli allenamenti di un giorno» - la seduta in programma da chiudere, la
     * settimana, il carico, l'energia, il coach - prende il giorno dall'inizio nel fuso dell'atleta, e mezzogiorno e' il
     * punto piu' lontano dai due bordi: nessun cambio d'ora lo porta sul giorno accanto, e nemmeno un fuso che cambia di
     * qualche ora dopo un viaggio. E' la stessa scelta della lettura di una foto senza ora ({@code WorkoutFromPhoto}).
     * Un'ora inventata, che lo storico mostra come «12:00»: il prezzo di un foglio senza ora.
     */
    static Instant startOf(LocalDate day, LocalDate today, ZoneId zone) {
        return day.equals(today) ? Instant.now() : day.atTime(LocalTime.NOON).atZone(zone).toInstant();
    }

    /**
     * La seduta in programma che l'allenamento ha appena chiuso, per dirlo nella conferma; null se non ne ha chiusa
     * nessuna.
     *
     * <p>Dopo, e non prima. Il foglio poteva dirlo mentre si sceglie il giorno - «Ieri c'era «Lento 6 km» in programma: lo
     * segno fatto» - ma avrebbe indovinato: a chiudere la seduta e' {@code PlannedSessionService.onWorkoutRecorded}, con
     * le sue regole (la disciplina, quello che una disciplina chiude, una seduta per allenamento, il nome di «Altro»), e
     * una frase scritta prima sarebbe una seconda copia di quelle regole, che un giorno dice il falso. L'evento e'
     * sincrono, quindi qui la seduta e' gia' chiusa, e la frase dice quello che e' successo.
     */
    private Ticked tickedBy(UUID userId, UUID activityId, LocalDate day, LocalDate today) {
        return sessions.findByUserIdAndDoneActivityId(userId, activityId).stream()
                .filter(session -> day.equals(session.getPlannedOn()))
                .findFirst()
                .map(session -> new Ticked(nameOf(userId, session), (int) ChronoUnit.DAYS.between(day, today), day))
                .orElse(null);
    }

    /** Come la home chiama la seduta: il nome della sua scheda, il nome scritto di «Altro», o la disciplina. */
    private String nameOf(UUID userId, PlannedSession session) {
        if (session.getPlanId() != null) {
            String card = plans.findByIdAndUserId(session.getPlanId(), userId).map(TrainingPlan::getName).orElse(null);
            if (card != null && !card.isBlank()) {
                return card;
            }
        }
        if (session.getSport() == SportType.OTHER && session.getSportName() != null
                && !session.getSportName().isBlank()) {
            return session.getSportName();
        }
        return messages.getMessage("sport." + session.getSport().id().toLowerCase(Locale.ROOT), null,
                language.of(userId).toLocale());
    }

    /**
     * La seduta in programma che l'allenamento scritto ha segnato fatta: il suo nome e il giorno, detti nella conferma.
     * Viaggia nel flash, quindi si puo' serializzare.
     *
     * @param daysAgo 0 oggi, 1 ieri, fino a {@link #DAYS_BACK}
     */
    public record Ticked(String name, int daysAgo, LocalDate day) implements java.io.Serializable {

        /**
         * Il giorno con la maiuscola nelle parole di {@link DaysInWords}, rispetto al giorno del salvataggio:
         * «Mercoledì», «Sabato scorso». Con sette giorni indietro il nome da solo non bastava piu': sette giorni fa e' lo
         * stesso giorno della settimana di oggi, e «Sabato c'era…» il sabato dopo diceva oggi.
         */
        public String dayName(Locale locale) {
            String words = DaysInWords.phrase(day, day.plusDays(daysAgo),
                    app.myono.model.SupportedLanguage.fromTagOrDefault(locale.getLanguage()));
            return words.substring(0, 1).toUpperCase(locale) + words.substring(1);
        }
    }

    /**
     * The row as the merge reads it: the same figures, in the shape every importer hands over.
     *
     * <p>Only the fields the merge looks at. It is not a general conversion and should not become
     * one - the title, for instance, is composed here in the athlete's language and has no place in
     * an importer's vocabulary.
     */
    private static NewActivity asImport(Activity activity, SportType sport) {
        return new NewActivity(
                activity.getStartTime(),
                sport.id(),
                activity.getDurationSeconds(),
                activity.getMovingTimeSeconds(),
                activity.getDistanceMeters() == null ? null
                        : activity.getDistanceMeters().doubleValue(),
                null, null,
                activity.getAvgPaceSecondsPerKm() == null ? null
                        : activity.getAvgPaceSecondsPerKm().doubleValue(),
                null, null, null, null,
                activity.getCalories(),
                activity.getTrainingLoad() == null ? null
                        : activity.getTrainingLoad().doubleValue(),
                activity.getExternalId(),
                Activity.SOURCE_MANUAL);
    }

    /**
     * The outcome of one attempt: what to fix, or what the session came to.
     *
     * <p>The figures travel back because the athlete asked to see them — <i>"il box deve restituire
     * la velocità media e calcolare il dispendio calorico"</i> — and because the alternative was the
     * page reading them back out of the database it had just written to.
     *
     * @param errorKey the message to show and nothing written, or null
     * @param effort   what the session cost, when it was written
     * @param ticked   la seduta in programma che ha segnato fatta, o null
     * @param lastWeek se l'allenamento e' andato nella settimana prima di quella di oggi ({@link #inLastWeek}): la
     *                 conferma dice «e' registrato nella settimana scorsa» invece di «adesso conta nella tua settimana»
     */
    public record Recorded(String errorKey, ManualEffort.Effort effort, Ticked ticked, boolean lastWeek) {

        /** Della settimana in corso, o rifiutato: le prove e le pagine che non guardano la settimana. */
        public Recorded(String errorKey, ManualEffort.Effort effort, Ticked ticked) {
            this(errorKey, effort, ticked, false);
        }

        static Recorded refused(String errorKey) {
            return new Recorded(errorKey, null, null);
        }

        static Recorded saved(ManualEffort.Effort effort, Ticked ticked, boolean lastWeek) {
            return new Recorded(null, effort, ticked, lastWeek);
        }

        public boolean isSaved() {
            return errorKey == null;
        }
    }

    /**
     * What the row will be called: "Palestra — Petto, Spalle", "Padel", or the discipline's own name.
     *
     * <p>Written in the athlete's language and stored as it is, the same way the coach's notes are:
     * this string is shown in their history and read back to the coach, and both want words rather
     * than an enum. Composed here rather than at render time because a title is a fact about the
     * session, and re-deriving it on every page would mean a row that renames itself if somebody
     * switches language.
     */
    private String titleFor(UUID userId, SportType sport, Set<SorenessArea> areas,
            String description) {
        if (sport == SportType.OTHER) {
            return description;
        }
        Locale locale = language.of(userId).toLocale();
        String name = messages.getMessage(
                "sport." + sport.id().toLowerCase(Locale.ROOT), null, locale);
        if (sport != SportType.STRENGTH || areas.isEmpty()) {
            return name;
        }
        List<String> labels = new ArrayList<>();
        areas.forEach(area -> labels.add(messages.getMessage(area.messageKey(), null, locale)));
        return name + " — " + String.join(", ", labels);
    }

    /** Only the four the form draws, and only by their own names. */
    private static SportType sportOf(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            SportType sport = SportType.valueOf(raw.strip().toUpperCase(Locale.ROOT));
            return OFFERED.contains(sport) ? sport : null;
        } catch (IllegalArgumentException notASport) {
            return null;
        }
    }

    /** The muscle groups, ignoring anything not on the list the check-in already uses. */
    private static Set<SorenessArea> areasOf(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<SorenessArea> areas = new LinkedHashSet<>();
        for (String name : raw) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                areas.add(SorenessArea.valueOf(name.strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException notAnArea) {
                // A value this application never drew. Dropped rather than refused: the athlete
                // still trained, and the entry is worth more than the label.
                log.debug("Ignoring unknown muscle area on a manual activity: {}", name);
            }
        }
        return areas;
    }

    private static Integer wholeNumber(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : Integer.valueOf(raw.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }


    /**
     * One plain line, cut to the column.
     *
     * <p>Free text the athlete typed, which is later read back to the coach as part of their history,
     * so it is stripped of the control characters that let one value pose as several lines of a
     * prompt — the same rule {@code AiPhotoRules.sanitize} applies to what a model reads out of a
     * photograph, for the same reason.
     */
    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String line = raw.replace('<', '(').replace('>', ')')
                .replaceAll("\\p{Cntrl}", " ")
                .replaceAll("\\s+", " ")
                .strip();
        return line.length() <= MAX_DESCRIPTION ? line : line.substring(0, MAX_DESCRIPTION);
    }

    /**
     * The athlete's profile, or null when it cannot be read.
     *
     * <p>Every figure this class estimates degrades on its own when a field is missing — no weight
     * means no calories, no profile at all means no training load — so a missing profile is a
     * quieter row, never a failed save.
     */
    private app.myono.dto.AthleteProfile profileOf(UUID userId) {
        try {
            return users.getProfile(userId);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
