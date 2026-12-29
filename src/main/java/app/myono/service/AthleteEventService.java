package app.myono.service;

import app.myono.dto.Pages;
import app.myono.dto.TextLimits;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.RaceCourse;
import app.myono.dto.RaceRun;
import app.myono.dto.ResultView;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Le date che l'atleta ha segnato, e cosa il coach deve saperne.
 *
 * <p><b>Il difetto che questa classe chiude.</b> Il giorno <em>dopo</em> una gara di 5 km il coach ha
 * scritto <i>"con la gara di 5 km in arrivo, è fondamentale accumulare più chilometri"</i>. Non aveva
 * sbagliato a leggere: leggeva una nota dell'atleta che diceva <i>"oggi ho una gara da 5 km"</i>,
 * scritta due giorni prima. Una frase con dentro "oggi" è vera un giorno solo, e le note non
 * scadono.
 *
 * <p>Una data invece si può sottrarre. Il coach non riceve più una frase da datare: riceve
 * <i>"RACE «Gara 5 km» — 1 giorno fa"</i> oppure <i>"fra 23 giorni"</i>, contato qui. È la regola
 * della casa — non far ricavare un numero al modello — applicata alla differenza fra due date, che è
 * il conto che sbaglia più spesso.
 */
@Service
public class AthleteEventService {

    /**
     * Quanto indietro guardare: sei mesi, come tutto il riassunto lungo ({@link LongMemory}).
     *
     * <p>Erano 60 giorni, poi 30 per qualche ora il 03/10 (lotto D del piano), poi Luca ha deciso
     * «riassunto a più o meno 180 giorni»: le gare fatte sono poche righe, già contate in giorni, e
     * sono quello che il coach deve avere davanti quando parla della prossima.
     */
    private static final int DAYS_BEHIND = LongMemory.DAYS;

    /**
     * Quanto avanti: oltre, una gara è un progetto, non qualcosa che cambia questa settimana.
     *
     * <p>Visibile perché è lo stesso limite che il coach deve rispettare quando <em>propone</em> una
     * data in chat: due numeri per la stessa finestra sono due numeri che un giorno divergono, e il
     * giorno in cui divergono il coach propone una gara che la home non mostrerebbe.
     */
    static final int DAYS_AHEAD = LongMemory.DAYS;

    private final AthleteEventRepository events;
    private final AthleteClock clock;
    private final DashboardService dashboard;
    private final AthleteResultService results;
    private final RaceRuns raceRuns;
    private final PlannedSessionRepository sessions;
    private final CoachNudgeRepository asked;

    /** Senza le sedute del calendario: per le prove che non guardano i test annullati. */
    public AthleteEventService(AthleteEventRepository events, AthleteClock clock,
            DashboardService dashboard, AthleteResultService results, RaceRuns raceRuns) {
        this(events, clock, dashboard, results, raceRuns, null, null);
    }

    /**
     * Con le sedute del calendario, per dire al coach quali test sono annullati con la loro seduta, e il registro dei suoi
     * messaggi, per non chiedere perché di un test annullato in chat (10/11).
     */
    @Autowired
    public AthleteEventService(AthleteEventRepository events, AthleteClock clock,
            DashboardService dashboard, AthleteResultService results, RaceRuns raceRuns,
            PlannedSessionRepository sessions, CoachNudgeRepository asked) {
        this.sessions = sessions;
        this.asked = asked;
        this.events = events;
        this.clock = clock;
        this.dashboard = dashboard;
        this.results = results;
        this.raceRuns = raceRuns;
    }

    /**
     * Gli eventi come li legge la home: quelli che contano ancora, con i giorni gia' contati.
     *
     * <p>Non tutti. Una gara di marzo, a settembre, non e' una cosa da fare ma una cosa da
     * ricordare, e una lista che cresce per sempre e' una lista che nessuno guarda piu'. La finestra
     * e' la stessa che vede il coach, e per la stessa ragione: se una data non cambia piu' niente,
     * non sta ne' sulla pagina ne' nel prompt.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> forTheDashboard(UUID userId) {
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(
                        userId, today.minusDays(DAYS_BEHIND), today.plusDays(DAYS_AHEAD))
                .stream()
                .map(event -> AthleteEventView.of(event, today))
                .toList();
    }

    /**
     * Le date segnate fra due giorni compresi, per un calendario che si sfoglia.
     *
     * <p>Non {@link #forTheDashboard}: quella risponde a «cosa arriva», sessanta giorni indietro e
     * centottanta avanti, e usata dal calendario del mese - che si sfoglia di un anno per parte -
     * nascondeva ogni gara fuori da quella finestra senza dirlo (scan S-064, e la trappola di
     * {@code CLAUDE.md}: una query della home non risponde alla domanda di un altro schermo).
     * Limitata dall'intervallo che chi chiama mostra, quindi da una pagina.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> between(UUID userId, LocalDate from, LocalDate to) {
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, from, to)
                .stream()
                .map(event -> AthleteEventView.of(event, today))
                .toList();
    }

    /**
     * Una data segnata, per id e per atleta.
     *
     * <p>Serve alla pagina del programma, che ci arriva da un link dopo che l'atleta ha messo una
     * gara in calendario. L'ownership sta dentro la query come ovunque qui: un id che non è di questo
     * atleta non è un errore, è semplicemente niente.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<app.myono.dto.AthleteEventView> view(UUID userId, UUID eventId,
            LocalDate today) {
        if (userId == null || eventId == null) {
            return java.util.Optional.empty();
        }
        return events.findByIdAndUserId(eventId, userId)
                .map(event -> app.myono.dto.AthleteEventView.of(event, today));
    }

    /**
     * Le date di oggi e future legate solo a questo piano e senza un risultato: quelle che il foglio «Eliminare il piano?» elenca
     * fra cui l'atleta spunta quelle da togliere (05/11). Vuoto quando non ce ne sono, e allora il cestino chiede come sempre.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> goingWithThePlan(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return List.of();
        }
        LocalDate today = clock.today(userId);
        return events.goingWithThePlan(userId, planId, today).stream().map(event -> AthleteEventView.of(event, today)).toList();
    }

    /**
     * Toglie le date spuntate fra quelle che vanno con il piano, prima di eliminarlo (05/11, Luca: «eliminando un piano si deve
     * chiedere se eliminare anche gli eventi correlati o tenerli per integrarli in piani futuri», e poi: «deve sempre chiedere di
     * selezionare eventi del piano da eliminare. Diversamente devono rimanere»). Solo quelle di {@link #goingWithThePlan} che
     * l'atleta ha spuntato: un id che non è fra quelle - di un altro piano, già corsa, d'un altro atleta - resta dov'è. Va chiamata
     * prima di eliminare il piano, perché i legami se ne vanno con lui (V128, {@code ON DELETE CASCADE}).
     *
     * @return quante date ha tolto
     */
    @Transactional
    public int forgetWithThePlan(UUID userId, UUID planId, java.util.Collection<UUID> chosen) {
        if (userId == null || planId == null || chosen == null || chosen.isEmpty()) {
            return 0;
        }
        List<AthleteEvent> going = events.goingWithThePlan(userId, planId, clock.today(userId)).stream()
                .filter(event -> chosen.contains(event.getId())).toList();
        if (!going.isEmpty()) {
            events.deleteAll(going);
            dashboard.invalidate(userId);
        }
        return going.size();
    }

    /**
     * Le date con questi id, se sono di questo atleta, in ordine di data.
     *
     * <p>Per la pagina dei piani, che mostra quali date prepara ognuno: una query per tutte, non una
     * per riga. Un id che non e' di questo atleta non torna, come in {@link #view}.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> byIds(UUID userId, java.util.Collection<UUID> ids) {
        if (userId == null || ids == null || ids.isEmpty()) {
            return List.of();
        }
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndIdIn(userId, ids).stream()
                .sorted(java.util.Comparator.comparing(AthleteEvent::getEventOn))
                .map(event -> AthleteEventView.of(event, today))
                .toList();
    }

    /**
     * Ne aggiunge uno, e restituisce quello aggiunto.
     *
     * <p>Il titolo è l'unica cosa obbligatoria oltre alla data: senza, la riga direbbe "GARA" e
     * basta, e fra un mese l'atleta non saprebbe quale.
     *
     * <p>Restituiva un booleano. Adesso restituisce l'id: <i>"quando l'utente fissa una data in
     * calendario per gara o test dobbiamo chiedergli se creare un piano di allenamento apposta"</i>,
     * e per costruire quel collegamento serve sapere <em>quale</em> riga è stata appena scritta.
     * Vuoto quando non ha salvato niente, che è l'unico altro esito possibile.
     *
     * <p>L'id e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di raggiungere un
     * controller, e la regola ha fermato la prima stesura di questo metodo. Al chiamante serve solo
     * l'id — il titolo ce l'ha già, gliel'ha appena passato lui.
     */
    @Transactional
    public java.util.Optional<UUID> add(UUID userId, LocalDate when, EventKind kind,
            String title, String note, SportType sport) {
        return add(userId, when, kind, title, note, sport, null, null);
    }

    /**
     * La stessa, con l'ora di partenza e la durata prevista.
     *
     * <p>Tutte e due facoltative, e la data resta l'unica cosa che manca puo' fermare il
     * salvataggio: chi segna una gara a sei mesi non sa ancora a che ora parte. Servono a sapere
     * quando la gara e' <b>finita</b>, per chiedere il risultato dopo e non mentre si corre.
     */
    @Transactional
    public java.util.Optional<UUID> add(UUID userId, LocalDate when, EventKind kind,
            String title, String note, SportType sport,
            java.time.LocalTime startsAt, Short expectedMinutes) {
        return add(userId, when, kind, title, note, sport, startsAt, expectedMinutes, null);
    }

    /** The same, with where the race is and how long (29/12). */
    @Transactional
    public java.util.Optional<UUID> add(UUID userId, LocalDate when, EventKind kind,
            String title, String note, SportType sport, java.time.LocalTime startsAt, Short expectedMinutes,
            RaceCourse course) {
        if (when == null || title == null || title.isBlank()) {
            return java.util.Optional.empty();
        }
        String name = trimmed(title, TextLimits.EVENT_TITLE);
        String extra = note == null || note.isBlank() ? null : trimmed(note, TextLimits.EVENT_NOTE);
        // L'id è assegnato dal costruttore, quindi è già noto qui: leggerlo da quello che save()
        // restituisce sarebbe la stessa cosa in produzione e un NullPointerException sotto un
        // repository finto, che è esattamente come si è rotto un test la prima volta.
        AthleteEvent event = new AthleteEvent(userId, when, kind, name, extra, sport);
        event.planTiming(startsAt, minutesWithin(expectedMinutes));
        event.describeCourse(course);
        events.save(event);
        giveTheTestItsSession(userId, event);
        // La stessa invalidazione delle sedute: la lettura del coach cambia, quindi va rifatta.
        dashboard.invalidate(userId);
        return java.util.Optional.of(event.getId());
    }

    /**
     * A test in the place of one session (26/12, {@code TestPlacement}): the session, still to do and of the test's
     * discipline, goes, and the test is written on its day through {@link #add}, which gives it its own session. Nothing is
     * written when the session is not there any more, is done, or is of another discipline.
     *
     * @return the test's id, or empty when nothing was written
     */
    @Transactional
    public java.util.Optional<UUID> addInPlaceOf(UUID userId, UUID sessionId, String title, String note, SportType sport) {
        if (sessions == null || sessionId == null || sport == null) {
            return java.util.Optional.empty();
        }
        java.util.Optional<PlannedSession> replaced = sessions.findByUserIdAndIdIn(userId, List.of(sessionId)).stream()
                .filter(one -> isOpenOf(one, sport)).findFirst();
        if (replaced.isEmpty()) {
            return java.util.Optional.empty();
        }
        LocalDate day = replaced.get().getPlannedOn();
        sessions.delete(replaced.get());
        return add(userId, day, EventKind.TEST, title, note, sport);
    }

    /** The strength test's card, for the session of a strength test; lazy, because the card service sits above this one. */
    private org.springframework.beans.factory.ObjectProvider<StrengthTestCard> strengthTestCard;

    /** A setter, so the tests that build this service by hand stay as they are. */
    @Autowired
    void setStrengthTestCard(org.springframework.beans.factory.ObjectProvider<StrengthTestCard> strengthTestCard) {
        this.strengthTestCard = strengthTestCard;
    }

    /**
     * A test is a session (11/12, Luca: «Il test VALE come una seduta! Devono essere trattati allo stesso modo»): a test with a
     * discipline has a session of it on its day, so the week, «In programma», «Riorganizza» and the calendar see one. Only when
     * that day has none, planned or done; a strength test's session opens the strength test card.
     */
    private void giveTheTestItsSession(UUID userId, AthleteEvent test) {
        if (sessions == null || test.getKind() != EventKind.TEST || test.getSport() == null) {
            return;
        }
        LocalDate day = test.getEventOn();
        SportType sport = test.getSport();
        if (!sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, day, sport, app.myono.model.PlannedStatus.PLANNED)
                .isEmpty()
                || !sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId, day, sport, app.myono.model.PlannedStatus.DONE)
                        .isEmpty()) {
            return;
        }
        PlannedSession own = new PlannedSession(userId);
        own.describe(sport, day, null, null, null, null, test.getTitle());
        StrengthTestCard card = strengthTestCard == null ? null : strengthTestCard.getIfAvailable();
        if (sport == SportType.STRENGTH && card != null) {
            card.idFor(userId, org.springframework.context.i18n.LocaleContextHolder.getLocale()).ifPresent(own::openWith);
        }
        sessions.save(own);
    }

    /**
     * La durata, stretta fra un minuto e ventiquattro ore, oppure nulla.
     *
     * <p>Gli stessi estremi del vincolo sulla colonna, e stretti <b>qui</b> e non lasciati al
     * database: un valore fuori intervallo che arriva fin la' torna indietro come un errore che
     * nessuna schermata sa spiegare. Fuori scala vuol dire "non l'ha detto", come ovunque qui.
     */
    private static Short minutesWithin(Short minutes) {
        return minutes == null || minutes < 1 || minutes > 1440 ? null : minutes;
    }

    /**
     * Segna una data, ma una volta sola.
     *
     * <p><b>Segnalato così:</b> <i>"quando creo un programma di allenamenti per una gara si deve
     * automaticamente creare la gara fissata in quel giorno, perché ora un piano per una gara non
     * genera l'icona della stella nel calendario né il promemoria in homepage"</i> — e, due giorni
     * prima, con una schermata cerchiata: la stessa gara segnata <b>due volte</b>.
     *
     * <p>Le due cose vengono dallo stesso punto. Aprire un piano scriveva la gara sul calendario
     * <em>solo se</em> l'atleta compilava il campo del nome, che è facoltativo: lasciato vuoto — ed è
     * quello che succede, perché la data sopra è già compilata e il modulo sembra finito — il piano
     * nasceva senza nessuna data segnata, quindi niente stella nel mese, niente riga in home, niente
     * nel prompt del coach. E chi invece il nome lo scriveva, riaprendo il piano per correggerlo, ne
     * segnava una seconda identica.
     *
     * <p>Quindi: si segna <b>sempre</b>, e si segna <b>una volta</b>. Stesso giorno e stesso nome
     * vuol dire la stessa gara, e la riga che c'è già si riusa così com'è — con la sua nota, il suo
     * eventuale sport e il suo id, che resta quello delle righe del calendario e della home.
     *
     * <p>Il confronto è sul nome ripulito e senza maiuscole: "HYROX Milano" e "Hyrox Milano" battute
     * a un mese di distanza sono la stessa gara, e due righe identiche a occhio sono esattamente ciò
     * che è stato riportato.
     *
     * <p>Deliberatamente <b>non</b> dentro {@link #add}. Dal 25/09 il foglio «Fissa una gara o un
     * evento» e' uno solo con due comandi: «Salva la data» e «Fissa la data» passano da {@code add},
     * che ammette due righe nello stesso giorno - due gare lo stesso giorno esistono, e un doppione
     * fatto a mano l'atleta lo vede e lo cancella; «Costruisci il programma» passa da qui, che non le
     * ammette, perche' la riga la scrive l'applicazione aprendo il piano, e un doppione scritto da
     * lei l'atleta non se lo spiega.
     *
     * <p>Una riga nuova prende tutto quello che il foglio manda - nota, disciplina, ora e durata -
     * e la nota passa da {@code remember} come ogni altra, cioe' dal tetto delle note da un modulo.
     * <b>Una riga riusata no</b>: si riusa com'e', e quello che si e' scritto in «Altri dettagli»
     * non arriva. E' un limite scritto (DECISIONI, 25/09; DA-FARE §23): fonderli sarebbe una
     * funzione nuova, e la riga si corregge in un tocco dalla sua penna.
     *
     * @return l'id della data segnata, nuova o già esistente; vuoto solo se non si è potuto scrivere
     */
    @Transactional
    public java.util.Optional<UUID> markOnce(UUID userId, LocalDate when, EventKind kind,
            String title, String note, SportType sport, java.time.LocalTime startsAt,
            Short expectedMinutes) {
        if (userId == null || when == null || title == null || title.isBlank()) {
            return java.util.Optional.empty();
        }
        String wanted = trimmed(title, TextLimits.EVENT_TITLE);
        java.util.Optional<UUID> already = events
                .findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, when, when).stream()
                .filter(event -> event.getKind() == kind)
                .filter(event -> event.getTitle() != null
                        && event.getTitle().strip().equalsIgnoreCase(wanted))
                .findFirst()
                .map(AthleteEvent::getId);
        return already.isPresent() ? already
                : add(userId, when, kind, wanted, note, sport, startsAt, expectedMinutes);
    }

    // Fino al 03/10 segnare una data scriveva anche una nota, «Ha in programma una gara il
    // 03/05/2026: Milano», per farla vedere fra le note (DECISIONI 2026-09-13 (12)). Era la copia di
    // una riga di questa tabella, e la regola nuova le vieta: la data sta qui, il coach la legge da
    // qui (MarkedDates), la pagina «Gare, eventi e obiettivi» la mostra (lotto B3 di
    // docs/lavoro/CONTESTO-E-ABITUDINI.md).

    /**
     * Com'è finita una correzione. Tre esiti e non un {@code boolean}: una gara tolta in un'altra scheda
     * e un modulo senza nome dicevano tutti e due «falso», e la pagina rispondeva a tutti e due con la
     * frase del modulo incompleto (taglio 8, critica al piano, E4).
     */
    public enum Change {
        CHANGED,
        /** Manca il giorno o il nome. */
        INCOMPLETE,
        /** Non c'è, o non è dell'atleta: la stessa risposta, come {@link #remove}. */
        NOT_FOUND,
        /** Una gara che resterebbe senza sport (M6, 01/11): né scelto nel modulo, né quello che aveva. */
        NO_SPORT,
        /**
         * Una data già passata, o spostata nel passato (04/11, Luca: <i>«Si deve poter modificare solo cose di oggi e
         * future non cose passate (tranne i risultati delle gare e degli allenamenti e test)»</i>): del passato si scrive
         * solo com'è andata, con il risultato.
         */
        PAST
    }

    /**
     * What an athlete says of the race of a new plan, on its date (29/12): the sport, the place, the length, and the details
     * as its note. A part left empty erases nothing: the date can have been written with more.
     */
    @Transactional
    public void tell(UUID userId, UUID eventId, SportType sport, RaceCourse course, String details) {
        if (eventId == null) {
            return;
        }
        events.findByIdAndUserId(eventId, userId).filter(event -> event.getKind().canHaveAResult()).ifPresent(event -> {
            event.correct(event.getEventOn(), event.getKind(), event.getTitle(),
                    details == null || details.isBlank() ? event.getNote() : trimmed(details, TextLimits.EVENT_NOTE),
                    sport == null ? event.getSport() : sport);
            event.describeCourse(course == null ? event.course() : course.over(event.course()));
            dashboard.invalidate(userId);
        });
    }

    /** The correction of a date that says nothing of its place and its length: they stay as they were. */
    @Transactional
    public Change change(UUID userId, UUID eventId, LocalDate when, EventKind kind,
            String title, String note, SportType sport,
            java.time.LocalTime startsAt, Short expectedMinutes) {
        return change(userId, eventId, when, kind, title, note, sport, startsAt, expectedMinutes, null);
    }

    /** @param course where it is and how long, as its sheet says them; null when the caller does not speak of them */
    @Transactional
    public Change change(UUID userId, UUID eventId, LocalDate when, EventKind kind,
            String title, String note, SportType sport,
            java.time.LocalTime startsAt, Short expectedMinutes, RaceCourse course) {
        LocalDate today = clock.today(userId);
        return events.findByIdAndUserId(eventId, userId).map(event -> {
            // Prima di tutto il resto: una data passata non si corregge, nemmeno con un modulo incompleto (04/11).
            if (event.getEventOn().isBefore(today) || (when != null && when.isBefore(today))) {
                return Change.PAST;
            }
            if (when == null || title == null || title.isBlank()) {
                return Change.INCOMPLETE;
            }
            // Una gara tiene il suo sport (M6, 01/11): un modulo che non lo manda non lo toglie, e una gara che resterebbe
            // senza non si salva. Le gare segnate prima senza sport lo prendono alla prima correzione.
            SportType kept = kind == EventKind.RACE && sport == null ? event.getSport() : sport;
            if (kind == EventKind.RACE && kept == null) {
                return Change.NO_SPORT;
            }
            String name = trimmed(title, TextLimits.EVENT_TITLE);
            String extra = note == null || note.isBlank() ? null : trimmed(note, TextLimits.EVENT_NOTE);
            LocalDate before = event.getEventOn();
            boolean wasTheSameTest = event.getKind() == EventKind.TEST && kind == EventKind.TEST && kept != null
                    && kept == event.getSport();
            event.correct(when, kind, name, extra, kept);
            // Un test spostato su un altro giorno porta con sé la sua seduta e prende il posto di quelle del giorno nuovo. Solo
            // un test che resta un test della stessa disciplina: con il tipo o la disciplina cambiati insieme alla data, la
            // seduta del giorno di prima non è la sua (revisione del 13/11).
            if (wasTheSameTest && !when.equals(before)) {
                moveTheTestSession(userId, kept, before, when);
            }
            giveTheTestItsSession(userId, event);
            event.planTiming(startsAt, minutesWithin(expectedMinutes));
            event.describeCourse(course == null ? event.course() : course);
            dashboard.invalidate(userId);
            return Change.CHANGED;
        }).orElse(Change.NOT_FOUND);
    }

    /**
     * Lo toglie. Per id e per atleta, come ogni cosa qui dentro.
     *
     * <p><b>La nota resta.</b> Non e' una svista: la nota dice che il 17/09 c'era una gara in
     * programma, ed e' un fatto su cio' che l'atleta aveva deciso - non sparisce perche' la riga di
     * calendario sparisce. Togliere anche quella vorrebbe dire cercarla per contenuto e cancellarla,
     * cioe' costruire un legame fra due cose che vivono per conto loro. Se la nota non serve piu',
     * l'elenco delle note ha il suo "dimentica".
     *
     * <p><b>Il risultato no: va via con la gara</b> (V115, scan S-176). Un tempo senza gara non lo
     * mostra nessuna pagina, e restava nei record senza che l'atleta potesse vederlo o toglierlo. Lo
     * fa il database, così vale per ogni strada che toglie una gara.
     */
    @Transactional
    public boolean remove(UUID userId, UUID eventId) {
        return events.findByIdAndUserId(eventId, userId).map(event -> {
            events.delete(event);
            dashboard.invalidate(userId);
            return true;
        }).orElse(false);
    }

    /**
     * Gli eventi attorno a oggi, già datati in giorni, per il prompt del coach.
     *
     * <p>Restituisce righe già scritte e non oggetti: il conto dei giorni è la cosa che serve, ed è
     * la cosa che il modello sbaglia. <i>"1 giorno fa"</i> e <i>"fra 23 giorni"</i> sono fatti; due
     * date da sottrarre sono un compito. Accanto alle righe, le gare e i test della stessa lettura, per il blocco
     * degli obiettivi ({@link GoalsAndRaces}), che li confronta con quello per cui l'atleta si allena.
     *
     * <p><b>Il passato è dichiarato passato in lettere.</b> Non basta dare la data: è esattamente
     * così che una gara di ieri è diventata <i>"la gara in arrivo"</i>. La riga dice DONE o UPCOMING
     * prima di ogni altra cosa.
     *
     * <p><b>E una gara già corsa dice com'è andata</b> (04/10, Luca: <i>«il coach non usa il collegamento
     * gara–corsa: sistema»</i>). Fino ad allora la riga diceva che la mezza c'era stata e basta: il
     * risultato scritto l'aveva solo uno strumento, e la corsa dell'orologio collegata alla gara
     * ({@link RaceRuns}) nessuno. Ora una gara o un test già passati - o di oggi, con il risultato già
     * scritto - portano il risultato dell'atleta e la corsa dell'orologio, con tutte le sue cifre
     * ({@link CoachPrompt#describeSession}). Due query in più, e solo quando nella finestra c'è una gara
     * già corsa: il risultato di tutte, le attività dei loro giorni.
     *
     * <p><b>E una gara già corsa chiude il suo obiettivo</b> (02/11, Luca, il giorno dopo la sua 10 km: <i>«si riferisce
     * a un obiettivo che io avevo per una gara che ho fatto ieri e non oggi»</i>). La sua riga finisce con
     * {@link MarkedDates#SETTLED}, e l'ultima riga dice quale gara c'è davanti, o che non ce n'è nessuna
     * ({@link MarkedDates#nextRace}): il conto lo fa Java, e il modello non deve ricavarlo dalle frasi.
     *
     * <p>Il giorno arriva da chi chiama, letto una volta per richiesta ({@code AthleteNow}): qui l'orologio si leggeva
     * per conto suo, una seconda risposta alla domanda «che giorno è» dentro lo stesso prompt.
     *
     * @param today il giorno dell'atleta, dall'{@code AthleteNow} della richiesta
     * @param zone  il suo fuso, dallo stesso
     */
    @Transactional(readOnly = true)
    public MarkedDates.Window forThePrompt(UUID userId, LocalDate today, ZoneId zone) {
        List<AthleteEvent> marked = events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(
                userId, today.minusDays(DAYS_BEHIND), today.plusDays(DAYS_AHEAD));
        // I test annullati con la loro seduta (10/11, Luca: «Test annullato coach sa»): una lettura delle sedute dei giorni dei
        // test, e solo se ce n'è uno.
        Set<UUID> calledOff = calledOff(userId, marked);
        List<AthleteEvent> raced = marked.stream()
                .filter(event -> event.getKind().canHaveAResult() && !event.getEventOn().isAfter(today))
                .toList();
        Map<UUID, ResultView> resultOf = Map.of();
        Map<UUID, RaceRun> runOf = Map.of();
        Set<UUID> run = Set.of();
        if (!raced.isEmpty()) {
            resultOf = results.byEvent(userId, raced.stream().map(AthleteEvent::getId).toList());
            Map<UUID, ResultView> written = resultOf;
            // Una gara di oggi conta solo con il risultato già scritto: prima, la corsa dell'orologio vicina
            // alla partenza può essere il riscaldamento, e la gara non è ancora una cosa successa.
            List<AthleteEventView> done = raced.stream()
                    .filter(event -> event.getEventOn().isBefore(today) || written.containsKey(event.getId()))
                    .map(event -> AthleteEventView.of(event, today))
                    .toList();
            runOf = raceRuns.forRaces(userId, done);
            run = done.stream().map(AthleteEventView::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
        List<String> lines = new java.util.ArrayList<>();
        List<MarkedDates.Race> races = new java.util.ArrayList<>();
        for (AthleteEvent event : marked) {
            StringBuilder line = new StringBuilder(describe(event, today));
            if (runOf.containsKey(event.getId())) {
                line.append(outcome(resultOf.get(event.getId()), runOf.get(event.getId()).linked(), zone, today));
            }
            if (run.contains(event.getId())) {
                line.append(MarkedDates.SETTLED);
            } else if (calledOff.contains(event.getId())) {
                line.append(MarkedDates.CALLED_OFF);
            }
            lines.add(line.toString());
            if (event.getKind().canHaveAResult()) {
                races.add(new MarkedDates.Race(event.getKind(), event.getSport(), event.getTitle(), event.getEventOn(),
                        run.contains(event.getId())));
            }
        }
        if (!lines.isEmpty()) {
            lines.add(MarkedDates.nextRace(races, today));
        }
        return new MarkedDates.Window(List.copyOf(lines), List.copyOf(races), today);
    }

    /**
     * Le gare e i test che una corsa registrata ha già corso: quelli di oggi o passati fra le date date, con l'attività che
     * {@link RaceRuns} collega (scelta dall'atleta o trovata dalla regola, entro tre ore dalla partenza). La settimana
     * della home li disegna fatti, e la corsa è la gara e non un'attività in più (01/11, Luca: <i>«nonostante abbia
     * registrato attività di corsa nell'orario previsto per la gara, anziché contarla come gara e dare conclusa la gara segna
     * una nuova attività di corsa chiusa e lascia la gara come non completata nella settimana»</i>). Una query, e nessuna
     * quando fra le date non c'è una gara già arrivata.
     */
    @Transactional(readOnly = true)
    public Set<UUID> racesRun(UUID userId, List<AthleteEventView> marked, LocalDate today) {
        if (marked == null || marked.isEmpty()) {
            return Set.of();
        }
        List<AthleteEventView> arrived = marked.stream()
                .filter(event -> event.kind() != null && event.kind().canHaveAResult() && !event.eventOn().isAfter(today))
                .toList();
        if (arrived.isEmpty()) {
            return Set.of();
        }
        return raceRuns.forRaces(userId, arrived).entrySet().stream()
                .filter(race -> race.getValue().linked() != null)
                .map(Map.Entry::getKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /**
     * Com'è andata una gara o un test già corsi, in coda alla loro riga: il risultato che l'atleta ha scritto,
     * e la corsa che l'orologio ha registrato per la gara, una seduta scritta come le altre. Quando non c'è né
     * l'uno né l'altra lo dice: un coach che non sa com'è andata deve saperlo, non riempire il vuoto.
     */
    static String outcome(ResultView result, ActivitySummary run, ZoneId zone, LocalDate today) {
        StringBuilder text = new StringBuilder();
        if (result != null && result.saysAnything()) {
            List<String> figures = new java.util.ArrayList<>();
            if (result.durationAsWritten() != null) {
                figures.add("time " + result.durationAsWritten());
            }
            if (result.distanceKm() != null) {
                figures.add(result.distanceKm().toPlainString() + " km");
            }
            if (result.averageHeartRate() != null) {
                figures.add("avg HR " + result.averageHeartRate() + " bpm");
            }
            if (result.elevationMetres() != null) {
                figures.add("climb " + result.elevationMetres().stripTrailingZeros().toPlainString() + " m");
            }
            if (!figures.isEmpty()) {
                text.append(". THE RESULT THEY WROTE: ").append(String.join(", ", figures));
            }
            if (result.note() != null && !result.note().isBlank()) {
                text.append(". Their words on it: \"").append(trimmed(result.note(), OpenInjuries.NOTE_CHARS)).append('"');
            }
        }
        if (run != null) {
            text.append(". THE WORKOUT THEIR WATCH RECORDED FOR IT: ")
                    .append(CoachPrompt.describeSession(run, zone, today));
        }
        if (text.isEmpty()) {
            text.append(". No result written, and no workout of that day linked to it");
        }
        return text.toString();
    }

    /**
     * Lo storico delle gare e dei test: <b>dal più recente</b>, una pagina per volta.
     *
     * <p>Non è {@link #forTheDashboard(UUID)} filtrata, ed è la correzione di un difetto vero:
     * quella legge una finestra di sessanta giorni indietro perché risponde a «cosa arriva», e
     * usata per «cosa hai fatto» nascondeva ogni gara più vecchia di due mesi. Una gara dell'anno
     * scorso è esattamente ciò che si cerca su uno storico.
     *
     * <p>I tipi che possono avere un risultato li dice {@code EventKind}, non questa query: un
     * elenco ribattuto qui sarebbe la copia che si dimentica.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> pastRaces(UUID userId, int page, int size) {
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndEventOnLessThanAndKindInOrderByEventOnDescIdDesc(
                        userId, today, EventKind.thoseWithAResult(),
                        org.springframework.data.domain.PageRequest.of(Pages.within(page), size))
                .stream()
                .map(event -> AthleteEventView.of(event, today))
                .toList();
    }

    /**
     * Se una data così sta sullo storico delle gare: un tipo che ha un risultato, e un giorno prima di
     * oggi. <b>Lo stesso giorno di {@link #pastRaces}</b>, letto dallo stesso orologio: con un secondo
     * orologio, alle 23:30 di Roma per chi è a New York, una gara di ieri si sarebbe salvata dallo
     * storico e poi non ci sarebbe stata (taglio 8, D2 e la critica, R4).
     */
    @Transactional(readOnly = true)
    public boolean belongsToTheHistory(UUID userId, LocalDate day, EventKind kind) {
        return day != null && kind != null && kind.canHaveAResult()
                && day.isBefore(clock.today(userId));
    }

    /** Quante ne ha concluse in tutto: il numero che dice se esiste una pagina dopo. */
    @Transactional(readOnly = true)
    public long pastRaceCount(UUID userId) {
        return events.countByUserIdAndEventOnLessThanAndKindIn(
                userId, clock.today(userId), EventKind.thoseWithAResult());
    }

    /** Una riga sola, con il verso del tempo davanti a tutto. */
    private static String describe(AthleteEvent event, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, event.getEventOn());
        String when = days == 0 ? "TODAY"
                : days > 0 ? "UPCOMING, in " + days + " day(s)"
                : "ALREADY HAPPENED, " + (-days) + " day(s) ago";

        StringBuilder line = new StringBuilder("- ")
                .append(event.getKind().name());
        // Di quale disciplina, dove il tipo ne ha una: "una gara" e "una gara di nuoto" chiedono due
        // settimane diverse, e il titolo - "10k Manesseno" - non lo dice a chi non conosce la corsa.
        if (event.getSport() != null) {
            line.append(" (").append(event.getSport().name()).append(')');
        }
        line.append(" \"").append(event.getTitle())
                .append("\" on ").append(event.getEventOn())
                .append(" — ").append(when);
        RaceCourse course = event.course();
        if (course.km() != null) {
            line.append(". Distance: ").append(course.km().toPlainString()).append(" km");
        }
        if (course.climb() != null) {
            line.append(". Climb: ").append(course.climb()).append(" m");
        }
        if (course.place() != null) {
            line.append(". Place: \"").append(course.place()).append('"');
        }
        if (event.getNote() != null) {
            line.append(". Their note: \"").append(event.getNote()).append('"');
        }
        return line.toString();
    }

    private static String trimmed(String text, int most) {
        String clean = text.strip().replaceAll("\\s+", " ");
        return clean.length() > most ? clean.substring(0, most) : clean;
    }

    /**
     * La seduta annullata dal coach in chat era quella di un test (10/11): la domanda «come mai?» su quel test si segna come
     * fatta, perché il motivo l'atleta l'ha appena detto al coach, o il coach gliel'ha chiesto lì
     * ({@code CoachNudges}, il motivo {@code TEST_MISSED} con l'id della data per soggetto).
     */
    public void calledOffInChat(UUID userId, SportType sport, LocalDate day) {
        if (asked == null || userId == null || day == null) {
            return;
        }
        events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, day, day).stream()
                .filter(event -> event.getKind() == EventKind.TEST)
                .filter(event -> event.getSport() == null || event.getSport() == sport)
                .forEach(test -> asked.claim(userId, CoachNudges.Kind.TEST_MISSED.name(), test.getId().toString()));
    }

    /** Dei test segnati, quelli annullati con la loro seduta ({@link app.myono.dto.DayPlan#calledOff DayPlan.calledOff}). */
    private Set<UUID> calledOff(UUID userId, List<AthleteEvent> marked) {
        List<AthleteEvent> tests = marked.stream().filter(event -> event.getKind() == EventKind.TEST).toList();
        if (sessions == null || tests.isEmpty()) {
            return Set.of();
        }
        LocalDate from = tests.get(0).getEventOn();
        LocalDate to = tests.get(tests.size() - 1).getEventOn();
        List<PlannedSession> rows = sessions.between(userId, from, to);
        Set<UUID> off = new HashSet<>();
        for (AthleteEvent test : tests) {
            List<PlannedSession> ofTheDay = rows.stream()
                    .filter(row -> test.getEventOn().equals(row.getPlannedOn())).toList();
            if (CoachNudges.isCalledOff(test.getSport(), ofTheDay)) {
                off.add(test.getId());
            }
        }
        return off;
    }

    /**
     * I test che seguono le loro sedute (06/11, Davide: «va solo lo spostamento delle icone degli allenamenti che doppiano i test
     * e non quello dei test»): la seduta della disciplina di un test, spostata dall'agenda, è il test, e la data «Test» del suo
     * giorno va con lei. Solo la data: il nome, la nota e la disciplina restano. Un test di un'altra disciplina resta dov'è. Dal
     * 13/11 nel giorno nuovo il test prende il posto delle sedute della sua disciplina ({@link #takeTheDay}), tranne quelle in
     * {@code movedIds}, spostate nello stesso gesto.
     *
     * @param movedIds tutte le sedute spostate dal gesto ({@code Rearranged.movedIds}), non solo quelle che portano un test
     *
     * @return quante date si sono spostate
     */
    @Transactional
    public int testsFollow(UUID userId, List<PlannedSessionService.Moved> moves, java.util.Collection<UUID> movedIds) {
        if (userId == null || moves == null || moves.isEmpty()) {
            return 0;
        }
        int moved = 0;
        Set<UUID> done = new HashSet<>();
        for (PlannedSessionService.Moved one : moves) {
            if (one.from() == null || one.to() == null || one.sport() == null) {
                continue;
            }
            for (AthleteEvent test : events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, one.from(), one.from())) {
                if (test.getKind() == EventKind.TEST && test.getSport() == one.sport() && done.add(test.getId())) {
                    test.correct(one.to(), test.getKind(), test.getTitle(), test.getNote(), test.getSport());
                    // E prende il posto delle sedute della sua disciplina del giorno nuovo, tranne quelle spostate nello
                    // stesso gesto (movedIds, tutte, non solo quelle che portano un test): le ha messe lì l'atleta (13/11).
                    takeTheDay(userId, test.getSport(), one.to(), movedIds == null ? Set.of() : Set.copyOf(movedIds));
                    moved++;
                    break;
                }
            }
        }
        if (moved > 0) {
            dashboard.invalidate(userId);
        }
        return moved;
    }

    /**
     * La seduta di un test spostato va con lui: la prima da fare della sua disciplina nel giorno di prima, quella che la Home
     * mostra come il test (DayPlan#testSessionOf); e nel giorno nuovo il test prende il posto delle altre ({@link #takeTheDay}).
     */
    private void moveTheTestSession(UUID userId, SportType sport, LocalDate from, LocalDate to) {
        if (sessions == null || sport == null) {
            return;
        }
        PlannedSession own = ownSession(userId, sport, from);
        if (own != null) {
            own.moveTo(to);
        }
        takeTheDay(userId, sport, to, own == null ? Set.of() : Set.of(own.getId()));
    }

    /** La seduta di un test nel suo giorno: la prima da fare della sua disciplina, come sulla Home (DayPlan#testSessionOf). */
    private PlannedSession ownSession(UUID userId, SportType sport, LocalDate day) {
        return sessions.between(userId, day, day).stream().filter(session -> isOpenOf(session, sport)).findFirst()
                .orElse(null);
    }

    /**
     * Le sedute che un test spostato da {@code from} a {@code to} toglierebbe ({@link #takeTheDay}): per dirlo nella domanda
     * della chat prima del «sì» (13/11), e non scoprirlo dopo. Le stesse che toglie lo spostamento, con la stessa regola.
     */
    @Transactional(readOnly = true)
    public List<PlannedSession> wouldReplace(UUID userId, SportType sport, LocalDate from, LocalDate to) {
        if (sessions == null || sport == null || from == null || to == null || from.equals(to)) {
            return List.of();
        }
        PlannedSession own = ownSession(userId, sport, from);
        return sessions.between(userId, to, to).stream()
                .filter(session -> isOpenOf(session, sport) && (own == null || !java.util.Objects.equals(own.getId(), session.getId())))
                .toList();
    }

    /**
     * Un test spostato sul giorno di una seduta della sua disciplina ne prende il posto (13/11, Luca: <i>«Un test spostato nel
     * giorno in cui c'è già una seduta della stessa disciplina deve sostituirla e eliminare quella seduta se non viene
     * automaticamente spostata»</i>): le sedute da fare della sua disciplina in quel giorno si tolgono - il test è la seduta di
     * quel giorno, e la Home le nascondeva già dietro alla sua carta (DayPlan#withoutTests), mentre il modello le leggeva
     * (il «lungo da 7 km» il giorno del «Test dei 5 km»). Solo la stessa disciplina, come ha chiesto Luca: un test senza
     * disciplina non toglie niente (revisione del 13/11: avrebbe tolto la palestra e il nuoto del giorno). Le fatte e le saltate
     * restano: sono storia; e le sedute di gara. Restano anche quelle in {@code keep}: la seduta del test, e quelle spostate
     * nello stesso gesto.
     *
     * @return quante ne ha tolte
     */
    private int takeTheDay(UUID userId, SportType sport, LocalDate day, Set<UUID> keep) {
        if (sessions == null || sport == null) {
            return 0;
        }
        List<PlannedSession> replaced = sessions.between(userId, day, day).stream()
                .filter(session -> isOpenOf(session, sport) && !keep.contains(session.getId())).toList();
        if (!replaced.isEmpty()) {
            sessions.deleteAll(replaced);
        }
        return replaced.size();
    }

    /**
     * Una seduta ancora da fare della disciplina di un test. Mai una seduta di gara del piano: un test spostato sul giorno di una
     * gara non la toglie (revisione del 13/11).
     */
    private static boolean isOpenOf(PlannedSession session, SportType sport) {
        return session.getStatus() == app.myono.model.PlannedStatus.PLANNED && sport == session.getSport()
                && session.getSessionKind() != app.myono.model.SessionKind.RACE;
    }
}
