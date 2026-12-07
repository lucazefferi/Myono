package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.model.ChatMessage;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;

/**
 * L'apertura e la chiusura della giornata, in chat (09/11): il buongiorno di Java, la buonanotte del modello.
 *
 * <p>Chiesto da Luca con la cattura di un'altra app («Apre e chiude la tua giornata»): <i>«Dobbiamo farlo anche noi»</i>, e poi
 * <i>«Non devono essere tre messaggi prestampati ma il mood e il tono e il contenuto dei messaggi deve sempre adattarsi agli
 * allenamenti precedenti e alla condizione attuale e note e dolori e impegni futuri dell'utente. Mi raccomando. Mess mattino
 * deve arrivare alle 8 e quello della sera alle 20»</i>; <i>«i dati non devono semplicemente essere riassunti ma devono venire
 * usati dal coach per consigliare e al tempo stesso deve farlo capire»</i>; <i>«il tono deve adattarsi al tono del coach
 * scelto»</i>; e, sui pasti, <i>«assunto calorie, non mangiato»</i>.
 *
 * <p><b>Due messaggi al giorno dal 01/12, ed è il modello solo la sera</b> (Davide: <i>«eliminare il messaggio in chat dopo la
 * risposta al checkup. La risposta al checkup l'utente la vede già in home, quindi scendono a 2, buongiorno e chiusura»</i>, e
 * <i>«il buongiorno scritto da Java e la buonanotte alle 8, semmai ci mettiamo il modello in modo che sia un po' più
 * adattato, più sensato e avvisi, tenga in conto cosa ha fatto quel giorno l'atleta, la sua condizione, legga cosa c'è il
 * giorno dopo e gli dia dei consigli un po' più sensati»</i>; DECISIONI 2026-12-01 (14)). Il buongiorno, dalle 8, lo scrive
 * Java ({@link CoachNudges#goodMorning}): il saluto, il programma di oggi, la gara o il test vicini, l'invito al check-up; non
 * costa niente. La buonanotte, dalle 20, la scrive il modello ({@link #CLOSING_RULES}), con lo stesso contesto della chat
 * ({@link ChatService#athleteDataFor}, {@link ChatService#measuredFactsFor}) e il tono che l'atleta ha scelto
 * ({@code CoachTone}); il giro è quello di ogni commento del coach, con il confine sulla salute e il controllo del server
 * ({@link OneShotCoach#writeForTheChat}). È l'eccezione scritta alla regola «quello che il coach scrive da solo in chat è di
 * Java» ({@link CoachNudges}). Fino al 01/12 il modello scriveva anche il buongiorno, la risposta al check-up fatto dopo e il
 * messaggio sul sonno arrivato dopo il buongiorno: quattro chiamate al giorno, che con i commenti della Home non stavano
 * nella parte automatica di un giorno.
 *
 * <p>Dopo il buongiorno, quando c'è, la domanda su una nota da ricontrollare ({@link NoteFollowUp}, 09/11): «come va il
 * gomito, fa ancora male dopo le partite?». La scrive il modello, nella sua corsia ({@code service:note-follow-up}); fino al
 * 01/12 stava dentro al buongiorno del modello, e da allora è un messaggio suo, subito dopo quello di Java.
 *
 * <p>Solo per chi è attivo negli ultimi sette giorni ({@link UserActivitySummaryRepository#findEngagedSince}), e solo per i
 * piani che hanno i messaggi della giornata ({@link PlanFeatures.Feature#DAY_MESSAGES}): al Gratuito restano i messaggi del
 * mattino di {@link CoachNudges}. Una riga di {@code coach_nudges} per atleta e giorno tiene ognuno scritto una volta sola,
 * anche con più istanze; se il modello non scrive la buonanotte la riga si toglie, e il giro dopo riprova, al più
 * {@link #ATTEMPTS_PER_DAY} volte al giorno (14/11), dentro i tentativi del servizio
 * ({@link AiBudgetGuard#SERVICE_CALLS_PER_DAY}). Il messaggio va in chat da {@link ChatService#fromTheCoach}, che lo
 * annuncia ({@code CoachWrote}), e la notifica parte anche con l'app chiusa.
 */
@Service
public class DayBookends {

    private static final Logger log = LoggerFactory.getLogger(DayBookends.class);

    /** Dalle 8: «Mess mattino deve arrivare alle 8». Fino a mezzogiorno si recupera un giro saltato; dopo non è più un buongiorno. */
    static final LocalTime OPENS_AT = LocalTime.of(8, 0);
    static final LocalTime OPENING_UNTIL = LocalTime.of(12, 0);
    /** Dalle 20: «quello della sera alle 20». Fino a mezzanotte. */
    static final LocalTime CLOSES_AT = LocalTime.of(20, 0);
    /** Chi è attivo: un allenamento, una pesata, un check-up o un pasto in questi giorni, come per il lavoro di notte. */
    static final Duration ACTIVE_WINDOW = Duration.ofDays(7);

    /**
     * Quante volte al giorno, per atleta, si chiede la buonanotte al modello (14/11). Fino ad allora un testo che non arrivava -
     * il fornitore giù, o la risposta fermata dal controllo del server, che è pagata lo stesso - si richiedeva a ogni giro,
     * ogni cinque minuti fino a mezzanotte, e lo fermava solo il tetto di servizio ({@link AiBudgetGuard#SERVICE_CALLS_PER_DAY}),
     * dopo aver speso le chiamate del lavoro di notte. Due: il primo, e un altro se il primo è caduto per un attimo. Contati
     * dal registro delle chiamate e non in memoria ({@link AiBudgetGuard#serviceCallsSince}), perché i deploy sono anche molti
     * al giorno, e ognuno avrebbe ridato due tentativi a tutti.
     */
    static final long ATTEMPTS_PER_DAY = 2;

    /** Il nome della buonanotte nel registro delle chiamate, senza la corsia ({@code service:day-close}). */
    static final String CLOSING_FEATURE = "day-close";

    /**
     * Le regole della buonanotte (riscritte il 01/12, Davide: <i>«tenga in conto cosa ha fatto quel giorno l'atleta, la sua
     * condizione, legga cosa c'è il giorno dopo e gli dia dei consigli un po' più sensati»</i>, e che «avvisi»): com'è andata
     * oggi, come sta, cosa arriva domani e nei giorni dopo, due o tre consigli per stasera e domani, e un avviso quando
     * qualcosa lo chiede. La lunghezza, il formato, i giorni detti una volta, il cibo assunto e mai i cibi restano quelli di
     * prima.
     */
    static final String CLOSING_RULES = """
            You are the athlete's coach, writing them the closing message of the day in the chat, on your own, at eight
            in the evening: nobody asked. One message of 60 to 120 words, in flowing prose - no lists, no headings, no
            bold. Write one short paragraph for each part - today, then tonight and tomorrow, then the next days - and
            leave a blank line between two paragraphs: never one block of text. Say the day once: never open a paragraph
            with "Domani," and then say "domani" again in the next words (Davide, 18/11: «domani, domani»).
            Exactly one emoji, the one that fits how the day went; no other emoji.
            Read the athlete data below and build the message on three things, in this order. TODAY: what they trained
            or skipped, and how it went; what they took in against their targets - in Italian say "assunto" or "assunte"
            for food, never "mangiato" - and their steps. HOW THEY ARE: today's check-up if they did it, last night's
            sleep, soreness, their open pains and injuries. WHAT COMES NEXT: what is planned tomorrow and in the next days
            - sessions, tests, races. Then give two or three concrete, sensible pieces of advice for tonight and tomorrow
            that follow from those facts - recovery, sleep, what to take in tonight given tomorrow - and make it plain
            where each one comes from ("visto che", "per questo", "dato che").
            WARN when something needs attention, plainly and with what to watch for: a pain or an injury in the part of
            the body tomorrow's session loads; a hard session tomorrow after a poor day - little sleep, a low check-up,
            little taken in, a heavy session today; a race or a test close with something off.
            A pain or an injury on file was already explained in earlier messages: mention it in a few words and say only
            what it changes tonight or tomorrow, never its causes, remedies or warning signs again as a list.
            Never recite the data, and never give a number without what to do with it. Never name foods or meals: speak
            of calories, protein, carbohydrates.
            Let the mood follow the day they had: warm after a good one, plain and constructive after a hard or missed
            one. Never invent a fact, a session, a feeling or a number.""";

    private final UserActivitySummaryRepository active;
    private final AthleteClock clock;
    private final CoachNudgeRepository claims;
    private final OneShotCoach coach;
    private final ChatService chat;
    private final UserService users;
    private final DailyCheckInService checkIns;
    private final NoteFollowUp followUps;
    private final AiBudgetGuard budget;
    /** Chi scrive il buongiorno (01/12). */
    private final CoachNudges nudges;
    /** La lingua dell'atleta, per il buongiorno di Java. */
    private final AthleteLanguage language;
    private final boolean enabled;

    /** Senza le regole delle sedute, per le prove che costruiscono la classe a mano. */
    public DayBookends(UserActivitySummaryRepository active, AthleteClock clock, CoachNudgeRepository claims,
            OneShotCoach coach, ChatService chat, UserService users, DailyCheckInService checkIns, NoteFollowUp followUps,
            AiBudgetGuard budget, CoachNudges nudges, AthleteLanguage language, boolean enabled) {
        this(active, clock, claims, coach, chat, users, checkIns, followUps, budget, nudges, language, enabled, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DayBookends(UserActivitySummaryRepository active, AthleteClock clock, CoachNudgeRepository claims,
            OneShotCoach coach, ChatService chat, UserService users, DailyCheckInService checkIns, NoteFollowUp followUps,
            AiBudgetGuard budget, CoachNudges nudges, AthleteLanguage language,
            @Value("${app.day-bookends.enabled:true}") boolean enabled, SessionVerdicts verdicts) {
        this.active = active;
        this.clock = clock;
        this.claims = claims;
        this.coach = coach;
        this.chat = chat;
        this.users = users;
        this.checkIns = checkIns;
        this.followUps = followUps;
        this.budget = budget;
        this.nudges = nudges;
        this.language = language;
        this.enabled = enabled;
        this.verdicts = verdicts;
    }

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    /**
     * Cosa dicono le regole di Java delle sedute di oggi e di domani (27/11, {@link #sessionsFor}); null nelle prove che
     * costruiscono la classe a mano e non lo danno, e allora il messaggio è com'era. Dal costruttore: con un setter SpotBugs
     * lo segnalava (EI_EXPOSE_REP2), e l'eccezione approvata copre solo i costruttori (CI della PR #222).
     */
    private final SessionVerdicts verdicts;

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /**
     * Come la buonanotte parla delle sedute di oggi e di domani (27/11; fino al 01/12 anche il buongiorno e le due risposte
     * del modello). Segnalato così:
     * <i>«consiglia in alcuni posti di annullare sedute, in altri le considera da fare; il consiglio di annullare sedute non ha
     * un'azione con anteprima, come invece c'è per abbassarle»</i>. La sera del 26/11 diceva la forza di domani da fare, il
     * mattino dopo «annulla la Forza [...] e cancella anche quella di domani», in prosa, senza un comando sotto e con regole
     * sue: ogni messaggio decideva da capo dal modello, mentre la carta della Home decideva con quelle di Java.
     *
     * <p>Deciso dall'atleta lo stesso giorno: <b>decide Java, il messaggio spiega</b>. Il messaggio riceve per ogni seduta cosa
     * dicono le regole della carta della Home e del dolore ({@link SessionVerdicts}); propone di annullare solo una seduta che
     * le regole annullano, con la riga {@link #CANCEL_LINE} che diventa la carta; e non consiglia di annullare o di
     * alleggerire quello che le regole tengono, nemmeno a parole - lo controlla il server ({@link #againstTheRules}). Una
     * seduta tenuta con «No», o con «Lascia com'è» sulla carta, resta tenuta finché le regole non leggono qualcosa di nuovo.
     * Nell'impronta di nessuna cache: il messaggio non ne ha. Fino al 01/12 il blocco portava anche il messaggio della giornata
     * di prima («YOUR PREVIOUS DAY MESSAGE»), perché il buongiorno e la buonanotte del modello non si smentissero; il
     * buongiorno di Java non consiglia niente, e la riga se n'è andata.
     */
    static final String SESSION_RULES = """

            THE APP'S RULES FOR TODAY'S AND TOMORROW'S SESSIONS lists each session still to do and what the app's own
            training rules decide for it: keep it, make it lighter, or cancel it. The app decides; you explain why, with the
            facts. Never advise cancelling, skipping or making lighter a session the rules say to keep - not even as a
            suggestion, not even in other words: if you think it is a lot, say what to watch for during it. A session marked
            lighter you may advise to keep lighter, never to cancel. A session marked "kept by the athlete" stays: do not
            bring it up again as something to cancel or lighten.
            For a session the rules say to cancel, say so and end the message with one more line, exactly: CANCEL:
            followed by its number, or several numbers separated by commas. The app shows the athlete a card for it,
            which they confirm or refuse: never say it is already cancelled. Never write that line for any other session.""";

    /** La riga con cui il messaggio chiede di annullare: tolta dal testo prima che si salvi, e letta da Java. */
    static final java.util.regex.Pattern CANCEL_LINE = java.util.regex.Pattern.compile(
            "(?im)^[ \\t*_>-]*CANCEL[ \\t*_]*:([^\\n]*)$");

    private static final java.util.regex.Pattern A_NUMBER = java.util.regex.Pattern.compile("\\d{1,2}");

    /** Il soggetto in {@code coach_nudges} di una seduta che un messaggio della giornata ha proposto di annullare. */
    static final String CANCEL_SUBJECT = "cancel:";

    /** Il testo del messaggio senza la riga {@code CANCEL:}, e i numeri che la riga diceva. */
    record Cut(String text, List<Integer> numbers) {

        Cut {
            numbers = numbers == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(numbers));
        }
    }

    /** Toglie dal testo ogni riga {@code CANCEL:}, e ne legge i numeri. */
    static Cut cut(String text) {
        if (text == null) {
            return new Cut(null, List.of());
        }
        List<Integer> numbers = new java.util.ArrayList<>();
        java.util.regex.Matcher line = CANCEL_LINE.matcher(text);
        while (line.find()) {
            java.util.regex.Matcher number = A_NUMBER.matcher(line.group(1));
            while (number.find()) {
                numbers.add(Integer.parseInt(number.group()));
            }
        }
        return new Cut(CANCEL_LINE.matcher(text).replaceAll("").strip(), numbers);
    }

    /**
     * Le sedute che il messaggio può proporre di annullare, numerate, e il blocco che le dice al modello con quello che è già
     * stato deciso e il messaggio di prima.
     */
    record DaySessions(String text, List<UUID> numbered, List<SessionVerdicts.One> ruled) {

        DaySessions {
            numbered = numbered == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(numbered));
            ruled = ruled == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(ruled));
        }

        static DaySessions none() {
            return new DaySessions("", List.of(), null);
        }
    }

    /**
     * Il blocco delle sedute per la buonanotte (27/11): oggi e domani da fare, numerate, ognuna con cosa dicono le regole
     * ({@link SessionVerdicts}) e se l'atleta l'ha tenuta. Solo enum e giorni: niente parole dell'atleta, che stanno nel blocco
     * dei suoi dati. Numerate le sedute che si possono proporre di annullare, e solo quelle.
     */
    DaySessions sessionsFor(UUID userId, AthleteNow now) {
        if (verdicts == null) {
            return DaySessions.none();
        }
        java.time.LocalDate today = now.today();
        List<SessionVerdicts.One> all = verdicts.of(userId, now);
        StringBuilder text = new StringBuilder("\nTHE APP'S RULES FOR TODAY'S AND TOMORROW'S SESSIONS (still to do):\n");
        List<UUID> numbered = new java.util.ArrayList<>();
        List<SessionVerdicts.One> ruled = new java.util.ArrayList<>();
        for (SessionVerdicts.One one : all) {
            ruled.add(one);
            text.append("- ");
            if (one.mayCancel()) {
                numbered.add(one.sessionId());
                text.append(numbered.size()).append(". ");
            }
            text.append(SessionVerdicts.described(one.day(), one.sport(), one.kind(), today)).append(": ")
                    .append(one.keptAndUnchanged() ? "keep it as planned (kept by the athlete; nothing has changed since)"
                            : SessionVerdicts.WORDS.get(one.verdict()))
                    .append('\n');
        }
        if (all.isEmpty()) {
            text.append("- none\n");
        }
        return new DaySessions(text.toString(), numbered, ruled);
    }

    /**
     * Le parole che consigliano di annullare o saltare una seduta, in italiano e in inglese: l'imperativo, l'infinito e la
     * prima plurale, non il participio. «La soglia resta annullata» racconta una seduta già tolta, e non si ferma.
     */
    static final java.util.regex.Pattern CANCELS = java.util.regex.Pattern.compile(
            "(?iu)\\b(annulla(?:la|le|lo|li)?|annullare|annulliamo|cancella(?:la|le|lo|li)?|cancellare|cancelliamo"
            + "|rinuncia(?:ci)?|rinunciare|rinunciamo|salta(?:la|le|re)?\\s+(?:la|le|il|i|lo|gli)?\\s*"
            + "(?:sedut|allenament|forz|cors|palestr|ripetut|lung|soglia|nuot)\\w*"
            + "|cancel\\s+(?:it|the|today|tomorrow)|skip\\s+(?:it|the|today|tomorrow))\\b");

    /** Le parole che consigliano di alleggerire una seduta. */
    static final java.util.regex.Pattern EASES = java.util.regex.Pattern.compile(
            "(?iu)\\b(abbass\\w*|alleggeri\\w*|riduci\\w*|ridurre|accorci\\w*|più\\s+legger\\w*|meno\\s+intens\\w*"
            + "|dimezz\\w*|ease\\s+off|lighter|shorten\\w*|reduce\\w*)");

    /**
     * Se il testo consiglia di annullare o di alleggerire contro le regole (27/11): parole che annullano senza una seduta che
     * le regole annullano, o parole che alleggeriscono senza una seduta che le regole alleggeriscono o annullano. Il controllo
     * è del messaggio intero, non della singola seduta: largo di proposito, perché un consiglio contro le regole non arrivi
     * mai; il prezzo è un messaggio riscritto al giro dopo.
     *
     * @return la parola che ha fermato il testo, o null
     */
    static String againstTheRules(String text, List<SessionVerdicts.One> ruled) {
        if (text == null || ruled == null) {
            return null;
        }
        boolean mayCancel = ruled.stream().anyMatch(SessionVerdicts.One::mayCancel);
        boolean mayEase = ruled.stream().anyMatch(SessionVerdicts.One::mayEase);
        java.util.regex.Matcher cancels = CANCELS.matcher(text);
        if (!mayCancel && cancels.find()) {
            return cancels.group();
        }
        java.util.regex.Matcher eases = EASES.matcher(text);
        if (!mayEase && eases.find()) {
            return eases.group();
        }
        return null;
    }

    /** Il buongiorno, dalle 8 a mezzogiorno, o la buonanotte, dalle 20 a mezzanotte. */
    enum Moment { OPENING, CLOSING }

    /** Il messaggio di quest'ora, o null: dalle 8 a mezzogiorno l'apertura, dalle 20 a mezzanotte la chiusura. */
    static Moment momentAt(LocalTime time) {
        if (!time.isBefore(OPENS_AT) && time.isBefore(OPENING_UNTIL)) {
            return Moment.OPENING;
        }
        if (!time.isBefore(CLOSES_AT)) {
            return Moment.CLOSING;
        }
        return null;
    }

    /**
     * Ogni pochi minuti, per ogni atleta attivo, il messaggio della sua ora se non c'è ancora. Ogni atleta ha il suo fuso
     * ({@link AthleteClock#now}): le 8 di Roma non sono le 8 di chi si allena a New York. Un atleta che fallisce non ferma gli
     * altri.
     */
    @Scheduled(fixedDelayString = "${app.day-bookends.every:PT5M}", initialDelayString = "${app.day-bookends.first:PT2M}")
    public void writeDue() {
        if (!enabled) {
            return;
        }
        Instant now = Instant.now();
        List<UUID> athletes = active.findEngagedSince(now.minus(ACTIVE_WINDOW),
                java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(ACTIVE_WINDOW.toDays() + 1));
        for (UUID athlete : athletes) {
            try {
                writeDueFor(athlete);
            } catch (RuntimeException failed) {
                log.warn("The day message for one athlete failed: {}", failed.toString());
            }
        }
    }

    /**
     * Se il buongiorno sta per arrivare a questo atleta (20/11, Luca: «fai tacere quando l'apertura sta per arrivare»): lo
     * scrive solo chi è attivo, con un piano che ha i messaggi della giornata, e solo fino a mezzogiorno. I messaggi di Java
     * del mattino che dice anche lui ({@link CoachNudges#SAID_BY_THE_OPENING}) aspettano finché è vero: se arrivano alle 06:55
     * e alle 08:00 il buongiorno dice la stessa cosa, è la stessa cosa detta due volte. Falso dopo mezzogiorno: allora
     * parlano loro, come prima. Dal 01/12 il buongiorno è di Java e non ha un tetto di spesa né tentativi da contare.
     */
    boolean openingExpected(UUID userId, AthleteNow now) {
        // Il Gratuito non riceve il buongiorno (22/11, lotto 6): i messaggi di Java del mattino parlano loro.
        if (!enabled || !now.time().isBefore(OPENING_UNTIL) || !features.allows(userId, PlanFeatures.Feature.DAY_MESSAGES)) {
            return false;
        }
        if (claims.taken(userId, CoachNudges.Kind.DAY_OPEN.name(), now.today().toString())) {
            return false;
        }
        return active.isEngagedSince(userId, Instant.now().minus(ACTIVE_WINDOW),
                java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(ACTIVE_WINDOW.toDays() + 1));
    }

    /** Il messaggio di quest'ora per un atleta, se c'è e non è ancora scritto. Se ne ha scritto uno. */
    boolean writeDueFor(UUID userId) {
        AthleteNow now = clock.now(userId);
        Moment moment = momentAt(now.time());
        if (moment == Moment.OPENING) {
            return open(userId, now);
        }
        return moment == Moment.CLOSING && close(userId, now);
    }

    /**
     * Il buongiorno di Java, una volta al giorno (01/12, {@link CoachNudges#goodMorning}): prende il motivo, scrive il testo
     * nella lingua dell'atleta, e se qualcosa va storto lascia il motivo, così il giro dopo riprova. Poi, una volta scritto,
     * la domanda su una nota ({@link #askAboutANote}).
     */
    boolean open(UUID userId, AthleteNow now) {
        // Da Pro in su, come prima (22/11, lotto 6): per il Gratuito al mattino arrivano i messaggi di Java di CoachNudges.
        if (!features.allows(userId, PlanFeatures.Feature.DAY_MESSAGES)) {
            return false;
        }
        String day = now.today().toString();
        if (!claims.claim(userId, CoachNudges.Kind.DAY_OPEN.name(), day)) {
            return false;
        }
        boolean written = false;
        try {
            CoachNudges.SaidByJava morning = nudges.goodMorning(userId, now, language.of(userId).toLocale());
            chat.fromTheCoach(userId, morning.text(), morning.links(), null, ChatMessage.OfTheDay.OPENING);
            written = true;
        } finally {
            if (!written) {
                claims.release(userId, CoachNudges.Kind.DAY_OPEN.name(), day);
            }
        }
        askAboutANote(userId, now);
        return true;
    }

    /**
     * La domanda su una nota da ricontrollare, subito dopo il buongiorno (09/11, {@link NoteFollowUp}): scritta dal modello
     * nella sua corsia, con la nota della diagnosi sotto come ogni testo del modello. Fino al 01/12 stava dentro al
     * buongiorno del modello; con il buongiorno di Java è un messaggio suo. Una domanda che non si scrive non ferma niente.
     */
    private void askAboutANote(UUID userId, AthleteNow now) {
        try {
            followUps.questionFor(userId, now).ifPresent(question -> chat.fromTheCoach(userId, question.text(), List.of(),
                    null, null, question.note()));
        } catch (RuntimeException failed) {
            log.warn("The question about an old note failed: {}", failed.toString());
        }
    }

    /**
     * La buonanotte del modello, una volta al giorno: prende il motivo, chiede il testo, e se il testo non c'è lascia il
     * motivo. Un testo fermato dalle regole si richiede subito, con il perché ({@link #refused}). Dopo
     * {@link #ATTEMPTS_PER_DAY} tentativi di oggi lascia il motivo senza chiedere: il giorno resta senza.
     */
    boolean close(UUID userId, AthleteNow now) {
        // Scritta dal modello, quindi da Pro in su (22/11, lotto 6; DECISIONI 2026-11-21 (6) «I piani»): per il Gratuito
        // niente, prima del motivo e di ogni lettura, perché Java una chiusura sua non ce l'ha.
        if (!features.allows(userId, PlanFeatures.Feature.DAY_MESSAGES)) {
            return false;
        }
        String kind = CoachNudges.Kind.DAY_CLOSE.name();
        String day = now.today().toString();
        if (!claims.claim(userId, kind, day)) {
            return false;
        }
        boolean written = false;
        try {
            long used = budget.serviceCallsSince(userId, CLOSING_FEATURE,
                    now.today().atStartOfDay(now.zone()).toInstant());
            if (used >= ATTEMPTS_PER_DAY) {
                return false;
            }
            // La parte automatica o la spesa ferme (27/11): niente contesto da preparare per una chiamata che il guardiano
            // rifiuterebbe; il giro dopo riprova, e domani si scrive.
            if (budget.unpromptedStopped(userId)) {
                return false;
            }
            DaySessions sessions = sessionsFor(userId, now);
            String firstRules = rulesFor(userId);
            String rules = firstRules;
            String context = contextFor(userId, now) + sessions.text();
            Optional<OneShotCoach.Said> said;
            Cut cut;
            String against;
            do {
                said = coach.writeForTheChat(userId, CLOSING_FEATURE, rules, context);
                used++;
                // La riga CANCEL: non si legge mai in chat (27/11): Java la toglie e ne fa la proposta, sotto il messaggio.
                cut = cut(said.map(OneShotCoach.Said::text).orElse(null));
                // Contro le regole di Java il testo non si scrive (27/11). E si richiede subito, dicendo al modello cosa è
                // stato rifiutato (07/12): richiesto uguale al giro dopo rispondeva uguale, e la sera restava senza.
                against = againstTheRules(cut.text(), sessions.ruled());
                if (against != null) {
                    log.info("A day message ({}) was withheld: it advised \"{}\" against the app's rules",
                            CLOSING_FEATURE, against);
                    // Dalle regole di partenza, non da quelle già allungate: il perché è uno, quello dell'ultimo testo.
                    rules = firstRules + refused(against, sessions.ruled().stream().anyMatch(SessionVerdicts.One::mayEase));
                }
            } while (against != null && used < ATTEMPTS_PER_DAY);
            if (against != null) {
                return false;
            }
            if (cut.text() != null && !cut.text().isBlank()) {
                // Con la nota della diagnosi sotto (01/12).
                chat.fromTheCoach(userId, cut.text(), List.of(), null, ChatMessage.OfTheDay.CLOSING,
                        said.map(OneShotCoach.Said::note).orElse(null));
                written = true;
                proposeTheCancels(userId, sessions, cut.numbers());
            }
        } finally {
            if (!written) {
                claims.release(userId, kind, day);
            }
        }
        return written;
    }

    /**
     * Cosa dire al modello quando il suo testo è stato fermato (07/12). Luca, il 07/12: <i>«Non è arrivata la notifica delle 20
     * col messaggio in chat»</i>: il 06/12 e il 07/12 la buonanotte diceva «alleggerisci» e «più leggeri» con le sedute che
     * le regole tengono (un dolore aperto, la seduta di domani da fare), il server la fermava, e il giro dopo rimandava la
     * stessa domanda: stesso testo, fermato di nuovo, e dopo {@link #ATTEMPTS_PER_DAY} tentativi la sera restava vuota. Il
     * secondo tentativo sa cosa non va, e che le parole fermate lo sono anche per il cibo: il controllo le guarda tutte. Se
     * una seduta le regole la alleggeriscono, la parola fermata annullava, e si vieta solo quella.
     *
     * @param mayEase se una delle sedute le regole la alleggeriscono o la annullano
     */
    static String refused(String word, boolean mayEase) {
        String head = "\n\nYOUR PREVIOUS DRAFT WAS REFUSED: it advised \"" + word + "\", and the app's rules above do not allow it.";
        // Con una seduta che le regole alleggeriscono la parola fermata annullava (revisione del 07/12): si toglie solo
        // quella, e il consiglio di tenerla più leggera resta, come dicono le regole.
        if (mayEase) {
            return head + " Write the message again without advising to cancel or skip any session, and without those words"
                    + " at all (in Italian: annullare, cancellare, saltare, rinunciare). A session the rules mark lighter you"
                    + " may still advise to keep lighter.";
        }
        return head + " Write the message again without advising to cancel, skip, lighten, reduce, shorten or lower anything -"
                + " not a session, not a load, not the evening's intake - and without those words at all (in Italian:"
                + " annullare, cancellare, saltare, rinunciare, alleggerire, più leggero, ridurre, abbassare, accorciare, meno"
                + " intenso, dimezzare). For a pain, say what to watch for during the session, and that they can write to you"
                + " here.";
    }

    /**
     * La proposta di annullare le sedute che la buonanotte ha detto con {@code CANCEL:} (27/11): solo numeri della lista data
     * al modello, e la proposta la scrive la chat con la sua carta ({@link ChatService#proposeCancelsFromTheDay}). Ogni seduta
     * proposta si segna in {@code coach_nudges}, sotto il motivo del messaggio, perché si sappia che è stata proposta. Un
     * errore qui non toglie il messaggio, che è già scritto.
     */
    private void proposeTheCancels(UUID userId, DaySessions sessions, List<Integer> numbers) {
        List<UUID> ids = numbers.stream().filter(n -> n >= 1 && n <= sessions.numbered().size())
                .map(n -> sessions.numbered().get(n - 1)).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        try {
            if (chat.proposeCancelsFromTheDay(userId, ids)) {
                ids.forEach(id -> claims.claim(userId, CoachNudges.Kind.DAY_CLOSE.name(), CANCEL_SUBJECT + id));
            }
        } catch (RuntimeException failed) {
            log.warn("The proposal to cancel a session from the day message failed: {}", failed.toString());
        }
    }

    /**
     * Le regole della buonanotte e il tono scelto dall'atleta (09/11, Luca: «il tono deve adattarsi al tono del coach
     * scelto»): quello del coach per tutto, e quello dell'alimentazione dove si parla di cibo, come nei riquadri della home.
     */
    String rulesFor(UUID userId) {
        var tones = users.getCoachTones(userId);
        String sessions = verdicts == null ? "" : SESSION_RULES;
        return CLOSING_RULES + sessions + "\n\n" + tones.coach().instruction()
                + "\nWhen you speak about food and intake, use this tone instead:\n" + tones.nutrition().instruction() + "\n";
    }

    /** Il momento, se il check-up di oggi c'è, e quello che il coach della chat sa dell'atleta. */
    String contextFor(UUID userId, AthleteNow now) {
        String weekday = now.today().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        boolean checkedIn = checkIns.today(userId).isPresent();
        return "NOW: " + weekday + " " + now.today() + ", " + now.time() + "\n"
                + "CHECK-UP TODAY: " + (checkedIn ? "yes" : "no") + "\n\n"
                + chat.measuredFactsFor(userId, now) + "\n"
                + chat.athleteDataFor(userId, now, chat.summaryFor(userId));
    }
}
