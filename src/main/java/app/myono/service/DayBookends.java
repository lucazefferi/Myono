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
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import app.myono.dto.AthleteNow;
import app.myono.model.ChatMessage;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserActivitySummaryRepository;

/**
 * L'apertura e la chiusura della giornata, in chat, scritte dal modello (09/11).
 *
 * <p>Chiesto da Luca con la cattura di un'altra app («Apre e chiude la tua giornata»): <i>«Dobbiamo farlo anche noi»</i>, e poi
 * <i>«Non devono essere tre messaggi prestampati ma il mood e il tono e il contenuto dei messaggi deve sempre adattarsi agli
 * allenamenti precedenti e alla condizione attuale e note e dolori e impegni futuri dell'utente. Mi raccomando. Mess mattino
 * deve arrivare alle 8 e quello della sera alle 20»</i>; <i>«i dati non devono semplicemente essere riassunti ma devono venire
 * usati dal coach per consigliare e al tempo stesso deve farlo capire»</i>; <i>«il tono deve adattarsi al tono del coach
 * scelto»</i>; e, sui pasti, <i>«assunto calorie, non mangiato»</i>.
 *
 * <p>Quattro messaggi, uno per giorno ciascuno: l'apertura dalle 8 ({@link Moment#OPENING}), la chiusura dalle 20
 * ({@link Moment#CLOSING}), la risposta al check-up fatto dopo l'apertura ({@link Moment#CHECKUP}) e, dal 23/11, il sonno di
 * stanotte arrivato dopo l'apertura ({@link Moment#SLEEP}). Li scrive il modello,
 * con lo stesso contesto della chat ({@link ChatService#athleteDataFor}, {@link ChatService#measuredFactsFor}) e il tono
 * che l'atleta ha scelto ({@code CoachTone}); il giro è quello di ogni commento del coach, con il confine sulla salute e il
 * controllo del server ({@link OneShotCoach#writeForTheChat}). È l'eccezione scritta alla regola «quello che il coach scrive
 * da solo in chat è di Java» ({@link CoachNudges}): un consiglio che lega fra loro i dati di una giornata, e cambia tono con
 * lei, Java non lo sa scrivere senza diventare un modulo prestampato.
 *
 * <p>Il buongiorno porta anche la domanda su una nota da ricontrollare, quando c'è ({@link NoteFollowUp}, 09/11): «come va
 * il gomito, fa ancora male dopo le partite?», con le parole del coach.
 *
 * <p>Solo per chi è attivo negli ultimi sette giorni ({@link UserActivitySummaryRepository#findEngagedSince}): le notifiche
 * non ci sono ancora (DA-FARE §101, che era il §75), quindi il messaggio lo trova chi apre l'app, e chi non la apre più non costa due chiamate
 * al giorno. Una riga di {@code coach_nudges} per atleta e giorno lo tiene scritto una volta sola; se il modello non risponde
 * la riga si toglie, e il giro dopo riprova, al più {@link #ATTEMPTS_PER_DAY} volte al giorno per messaggio (14/11), dentro
 * i tentativi del servizio ({@link AiBudgetGuard#SERVICE_CALLS_PER_DAY}).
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
     * Quante volte al giorno, per atleta e per messaggio, si chiede il testo al modello (14/11). Fino ad allora un testo che
     * non arrivava - il fornitore giù, o la risposta fermata dal controllo del server, che è pagata lo stesso - si richiedeva
     * a ogni giro, ogni cinque minuti fino a mezzogiorno o a mezzanotte, e lo fermava solo il tetto di servizio
     * ({@link AiBudgetGuard#SERVICE_CALLS_PER_DAY}), dopo aver speso le chiamate del lavoro di notte. Due: il primo, e un
     * altro se il primo è caduto per un attimo. Contati dal registro delle chiamate e non in memoria
     * ({@link AiBudgetGuard#serviceCallsSince}), perché i deploy sono anche molti al giorno, e ognuno avrebbe ridato due
     * tentativi a tutti.
     */
    static final long ATTEMPTS_PER_DAY = 2;

    private final UserActivitySummaryRepository active;
    private final AthleteClock clock;
    private final CoachNudgeRepository claims;
    private final OneShotCoach coach;
    private final ChatService chat;
    private final UserService users;
    private final DailyCheckInService checkIns;
    private final NoteFollowUp followUps;
    private final AiBudgetGuard budget;
    /** Dove si legge il buongiorno di oggi, per il messaggio sul sonno (23/11). */
    private final app.myono.repository.ChatMessageRepository messages;
    /** Se la notte che finisce oggi c'è, per il messaggio sul sonno (23/11). */
    private final HealthSleepService sleep;
    private final boolean enabled;

     /** Senza il collaboratore del 27/11, per le prove che costruiscono la classe a mano. */
    public DayBookends(UserActivitySummaryRepository active, AthleteClock clock, CoachNudgeRepository claims,
            OneShotCoach coach, ChatService chat, UserService users, DailyCheckInService checkIns, NoteFollowUp followUps,
            AiBudgetGuard budget, app.myono.repository.ChatMessageRepository messages, HealthSleepService sleep,
            boolean enabled) {
        this(active, clock, claims, coach, chat, users, checkIns, followUps, budget, messages, sleep, enabled, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DayBookends(UserActivitySummaryRepository active, AthleteClock clock, CoachNudgeRepository claims,
            OneShotCoach coach, ChatService chat, UserService users, DailyCheckInService checkIns, NoteFollowUp followUps,
            AiBudgetGuard budget, app.myono.repository.ChatMessageRepository messages, HealthSleepService sleep,
            @Value("${app.day-bookends.enabled:true}") boolean enabled, SessionVerdicts verdicts) {
        this.messages = messages;
        this.sleep = sleep;
        this.active = active;
        this.clock = clock;
        this.claims = claims;
        this.coach = coach;
        this.chat = chat;
        this.users = users;
        this.checkIns = checkIns;
        this.followUps = followUps;
        this.budget = budget;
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

    /** Quale dei quattro messaggi, con il suo motivo in {@code coach_nudges}, il nome nel registro e le sue regole. */
    enum Moment {
        OPENING(CoachNudges.Kind.DAY_OPEN, ChatMessage.OfTheDay.OPENING, "day-open", """
                You are the athlete's coach, writing them the good-morning message in the chat, on your own, at eight in the
                morning: nobody asked. One message of 60 to 120 words, in flowing prose - no lists, no headings, no bold.
                Write one short paragraph for each day you speak about - today, then tomorrow, then the next days - and
                leave a blank line between two paragraphs: never one block of text. Say the day once: never open a paragraph
                with the day's name and then repeat it in the next words. A pain or an injury on file was already explained in
                earlier messages: mention it in a few words and say only what it changes today, never its causes, remedies or
                warning signs again as a list.
                Begin with a short greeting and exactly one emoji that fits the morning they are having; no other emoji.
                Use the athlete data below to ADVISE, and make it plain where each piece of advice comes from ("visto che",
                "per questo", "dato che"): what they have to do today and what it loads; how their last sessions went;
                today's check-up if they did it - sleep, soreness, pain, mood, their own words; their open pains, injuries
                and notes; what is coming in the next days - tests, races, hard sessions. Pick the two or three things that
                matter most today. Never recite the data, and never give a number without what to do with it.
                If CHECK-UP TODAY says no, ask them to do it - or to tell you here how they slept and how their legs and any
                pain feel - and say why it matters for what they have today.
                If MEASURED RECOVERY says last night's sleep has not been received from the phone yet, say so in one short
                sentence, and that as soon as last night's sleep arrives you will use it to adjust today - if CHECK-UP TODAY
                says no, the check-up is what helps until then. Never present an older night as last night's sleep.
                Let the mood follow their situation: gentler after a bad night, with pain or after a heavy stretch; more of
                a push before a key session when they are fresh. Never invent a fact, a session, a feeling or a number.
                If the context has QUESTION TO ASK TODAY, ask it once, in your own words, as part of the message: it is
                about something they told you weeks ago. Never say it was a note, never when they said it."""),
        CLOSING(CoachNudges.Kind.DAY_CLOSE, ChatMessage.OfTheDay.CLOSING, "day-close", """
                You are the athlete's coach, writing them the closing message of the day in the chat, on your own, at eight
                in the evening: nobody asked. One message of 60 to 120 words, in flowing prose - no lists, no headings, no
                bold. Write one short paragraph for each day you speak about - today and tonight, then tomorrow, then the
                next days - and leave a blank line between two paragraphs: never one block of text. Say the day once: never
                open a paragraph with "Domani," and then say "domani" again in the next words (Davide, 18/11: «domani, domani»).
                A pain or an injury on file was already explained in earlier messages: mention it in a few words and say only
                what it changes tonight or tomorrow, never its causes, remedies or warning signs again as a list.
                Exactly one emoji, the one that fits how the day went; no other emoji.
                Use the athlete data below to ADVISE for tonight and tomorrow, and make it plain where the advice comes from
                ("visto che", "per questo", "dato che"): what they took in today against their targets - in Italian say
                "assunto" or "assunte" for food, never "mangiato" - and what that means for tonight given tomorrow; what
                they trained today, or skipped, and how it went; their steps; their pains and notes; and what is coming
                tomorrow and in the next days - sessions, tests, races. Pick the two or three things that matter most. Never
                recite the data, and never give a number without what to do with it. Never name foods or meals: speak of
                calories, protein, carbohydrates.
                Let the mood follow the day they had: warm after a good one, plain and constructive after a hard or missed
                one. Never invent a fact, a session, a feeling or a number."""),
        CHECKUP(CoachNudges.Kind.CHECKUP_REPLY, ChatMessage.OfTheDay.CHECKUP, "day-checkup", """
                You are the athlete's coach. This morning you already wrote them good morning in the chat; they have just
                sent today's check-up. Write a short message of 40 to 90 words, in flowing prose - no greeting, no lists, no
                bold, at most one emoji, never more than 90 words. THEY HAVE JUST TYPED THE CHECK-UP: never hand back to them
                what they reported - not the hours of sleep, not the scores, not the list of where it is sore (Davide, 20/11:
                «sempre elenco asettico di informazioni che l'utente sa già»). Start from what changes today BECAUSE of it - the
                one or two things that matter for the session they have, or for tomorrow - and say it as a coach who read it,
                with one concrete suggestion. A pain or an injury on file was already explained in earlier messages: mention it
                in a few words and say only what it changes today, never its causes, its care measures or its warning signs. A
                medical report is named only when today's subject is in its area. Never a diagnosis. Never invent a fact, a
                session, a feeling or a number."""),
        SLEEP(CoachNudges.Kind.SLEEP_REPLY, ChatMessage.OfTheDay.SLEEP, "day-sleep", """
                You are the athlete's coach. This morning you wrote them good morning in the chat before their phone had sent
                last night's sleep, and you told them you would adjust the day once it arrived: it has just arrived, and it is
                in MEASURED RECOVERY as last night. Your good-morning message is below, as YOUR GOOD MORNING. Write a short
                message of at most 80 words, in flowing prose - no greeting, no lists, no bold, at most one emoji. Say whether
                last night's sleep confirms what you advised this morning or changes it: if it changes something, the one
                concrete change for today or tonight, and why; if it confirms it, one or two sentences and nothing more. Give the
                hours of sleep at most once, together with what they mean for today. If today's check-up is already in, read
                the two together. A pain or an injury on file was already explained: only what it changes today. Never repeat
                the good morning, never a diagnosis. Never invent a fact, a session, a feeling or a number.""");

        final CoachNudges.Kind kind;
        /** Il segno sul messaggio, che la chat richiama in cima (10/11). */
        final ChatMessage.OfTheDay mark;
        final String feature;
        final String rules;

        Moment(CoachNudges.Kind kind, ChatMessage.OfTheDay mark, String feature, String rules) {
            this.kind = kind;
            this.mark = mark;
            this.feature = feature;
            this.rules = rules;
        }
    }

    /**
     * Come il buongiorno, la buonasera e le due risposte parlano delle sedute di oggi e di domani (27/11). Segnalato così:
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
     * Una regola per i quattro messaggi, nell'impronta di nessuna cache: non ne hanno.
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
            which they confirm or refuse: never say it is already cancelled. Never write that line for any other session.
            YOUR PREVIOUS DAY MESSAGE is what you told them last time: when your advice about a session now differs from
            it, say plainly what changed ("visto che").""";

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
     * Il blocco delle sedute per i messaggi della giornata (27/11): oggi e domani da fare, numerate, ognuna con cosa dicono le
     * regole ({@link SessionVerdicts}) e se l'atleta l'ha tenuta; e il messaggio di prima - la sera il buongiorno di oggi, il
     * mattino la buonasera di ieri. Solo enum e giorni: niente parole dell'atleta, che stanno nel blocco dei suoi dati.
     * Numerate le sedute che si possono proporre di annullare, e solo quelle.
     */
    DaySessions sessionsFor(UUID userId, AthleteNow now, Moment moment) {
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
        ChatMessage.OfTheDay before = moment == Moment.OPENING ? ChatMessage.OfTheDay.CLOSING : ChatMessage.OfTheDay.OPENING;
        java.time.LocalDate since = moment == Moment.OPENING ? today.minusDays(1) : today;
        if (moment == Moment.OPENING || moment == Moment.CLOSING) {
            messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(userId,
                            ChatMessage.Role.ASSISTANT, ChatMessage.markOf(before), since.atStartOfDay(now.zone()).toInstant())
                    .map(ChatMessage::getContent)
                    .filter(content -> content != null && !content.isBlank())
                    .ifPresent(content -> text.append("\nYOUR PREVIOUS DAY MESSAGE (")
                            .append(moment == Moment.OPENING ? "last evening" : "this morning").append("):\n")
                            .append(content.strip()).append('\n'));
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
     * Se il buongiorno scritto dal modello sta per arrivare a questo atleta (20/11, Luca: «fai tacere quando l'apertura sta per
     * arrivare»): lo scrive solo chi è attivo, solo fino a mezzogiorno, e solo finché gli tentativi di oggi non sono finiti.
     * I messaggi di Java del mattino ({@link CoachNudges#SAID_BY_THE_OPENING}) aspettano finché è vero: se arrivano alle 06:55 e
     * alle 08:00 il modello dice la stessa cosa, è la stessa cosa detta due volte. Falso quando il modello non risponde o dopo
     * mezzogiorno: allora parlano loro, come prima.
     */
    boolean openingExpected(UUID userId, AthleteNow now) {
        // Il Gratuito non riceve il buongiorno del modello (22/11, lotto 6): i messaggi di Java del mattino parlano loro.
        if (!enabled || !now.time().isBefore(OPENING_UNTIL) || !features.allows(userId, PlanFeatures.Feature.DAY_MESSAGES)) {
            return false;
        }
        if (claims.taken(userId, CoachNudges.Kind.DAY_OPEN.name(), now.today().toString())) {
            return false;
        }
        if (budget.serviceCallsSince(userId, Moment.OPENING.feature, now.today().atStartOfDay(now.zone()).toInstant())
                >= ATTEMPTS_PER_DAY) {
            return false;
        }
        // Fermo quello che l'app scrive da sola (27/11: la parte automatica della settimana, o la spesa): il buongiorno del
        // modello non arriva, e i messaggi di Java del mattino non devono aspettarlo fino a mezzogiorno.
        if (budget.unpromptedStopped(userId)) {
            return false;
        }
        return active.isEngagedSince(userId, Instant.now().minus(ACTIVE_WINDOW),
                java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(ACTIVE_WINDOW.toDays() + 1));
    }

    /**
     * Il messaggio di quest'ora per un atleta, se c'è e non è ancora scritto, e il messaggio sul sonno quando è dovuto
     * ({@link #sleepDue}): il giro di ogni pochi minuti è la rete dell'evento, per un tentativo andato male o una notte
     * arrivata mentre il buongiorno si scriveva. Se ne ha scritto uno.
     */
    boolean writeDueFor(UUID userId) {
        AthleteNow now = clock.now(userId);
        Moment moment = momentAt(now.time());
        if (moment != null && write(userId, now, moment)) {
            return true;
        }
        return sleepDue(userId, now) && write(userId, now, Moment.SLEEP);
    }

    /** Il segno che il buongiorno di quel giorno ha promesso di riprendere i consigli con la notte (23/11). */
    static final String PROMISED = "promised:";

    /**
     * Se il messaggio sul sonno è dovuto adesso: il buongiorno di oggi è stato scritto senza la notte appena passata, e l'ha
     * promessa ({@link #PROMISED}); il messaggio non è ancora scritto; la notte che finisce oggi c'è; è prima delle 20, quando
     * la legge la buonanotte. Solo la promessa vera: un buongiorno scritto senza la riga del sonno (nessuna notte nella
     * settimana) non ha promesso niente, e il coach non deve ricordare una promessa mai fatta (revisione del 23/11).
     */
    boolean sleepDue(UUID userId, AthleteNow now) {
        String day = now.today().toString();
        return now.time().isBefore(CLOSES_AT)
                && claims.taken(userId, CoachNudges.Kind.SLEEP_REPLY.name(), PROMISED + day)
                && !claims.taken(userId, CoachNudges.Kind.SLEEP_REPLY.name(), day)
                && sleep.nightForTheCondition(userId, now.today()).isPresent();
    }

    /**
     * Il check-up arrivato dopo l'apertura: il coach risponde con quello che ci ha letto («Se ha fatto il check-up, risponde anche
     * in base a quello»). Prima delle 8 l'apertura lo legge da sé; dopo le 20 lo legge la chiusura.
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onCheckUp(DailyCheckInService.DailyCheckInSaved saved) {
        if (!enabled || saved == null || saved.userId() == null) {
            return;
        }
        UUID userId = saved.userId();
        AthleteNow now = clock.now(userId);
        if (!now.time().isBefore(CLOSES_AT)
                || !claims.taken(userId, CoachNudges.Kind.DAY_OPEN.name(), now.today().toString())) {
            return;
        }
        write(userId, now, Moment.CHECKUP);
    }

    /**
     * La notte appena passata arrivata dopo il buongiorno (23/11, Luca: «nel buongiorno deve scrivere tipo "il sonno di
     * stanotte non è ancora arrivato, per ora compila il check-up e appena arriva il sonno di stanotte lo considero per
     * aggiustare la tua giornata" e appena entra sonno nuovo messaggio in chat che lo integra nei consigli che ha dato prima
     * confermandoli o modificandoli»). Il telefono manda il sonno quando l'app si apre, e alle 8 di solito non c'è: il
     * buongiorno lo dice ({@link Moment#OPENING}), e questo messaggio lo riprende subito, quando le condizioni di
     * {@link #sleepDue} ci sono; se il tentativo non va, lo riprende il giro di {@link #writeDue}.
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onNightArrived(HealthSleepService.NightsArrived arrived) {
        if (!enabled || arrived == null || arrived.userId() == null) {
            return;
        }
        UUID userId = arrived.userId();
        AthleteNow now = clock.now(userId);
        if (arrived.dates().contains(now.today()) && sleepDue(userId, now)) {
            write(userId, now, Moment.SLEEP);
        }
    }

    /**
     * Scrive il messaggio una volta per giorno: prende il motivo, chiede il testo, e se il testo non c'è lascia il motivo.
     * Dopo {@link #ATTEMPTS_PER_DAY} tentativi di oggi lascia il motivo senza chiedere: il giorno resta senza quel messaggio.
     */
    boolean write(UUID userId, AthleteNow now, Moment moment) {
        // Scritti dal modello, quindi da Pro in su (22/11, lotto 6; DECISIONI 2026-11-21 (6) «I piani»): per il Gratuito niente, prima
        // del motivo e di ogni lettura. Al mattino arrivano i messaggi di Java ({@link #openingExpected} è falso); la sera e
        // dopo il check-up niente, perché Java una chiusura sua non ce l'ha.
        if (!features.allows(userId, PlanFeatures.Feature.DAY_MESSAGES)) {
            return false;
        }
        String day = now.today().toString();
        if (!claims.claim(userId, moment.kind.name(), day)) {
            return false;
        }
        boolean written = false;
        // Il messaggio sul sonno senza un buongiorno da riprendere (la conversazione cancellata) resta preso: niente da dire.
        boolean nothingToSay = false;
        try {
            if (budget.serviceCallsSince(userId, moment.feature, now.today().atStartOfDay(now.zone()).toInstant())
                    >= ATTEMPTS_PER_DAY) {
                return false;
            }
            // La parte automatica o la spesa ferme (27/11): niente contesto da preparare per una chiamata che il guardiano
            // rifiuterebbe; il giro dopo riprova, e domani o con la settimana nuova si scrive.
            if (budget.unpromptedStopped(userId)) {
                return false;
            }
            String context = contextFor(userId, now);
            if (moment == Moment.OPENING) {
                context += askedToday(userId, now);
            }
            DaySessions sessions = sessionsFor(userId, now, moment);
            context += sessions.text();
            if (moment == Moment.SLEEP) {
                String morning = goodMorningOf(userId, now);
                if (morning == null) {
                    nothingToSay = true;
                    return false;
                }
                context += "\nYOUR GOOD MORNING (written at " + OPENS_AT + " or later, before last night's sleep arrived):\n"
                        + morning + "\n";
            }
            Optional<OneShotCoach.Said> said = coach.writeForTheChat(userId, moment.feature, rulesFor(userId, moment),
                    context);
            // La riga CANCEL: non si legge mai in chat (27/11): Java la toglie e ne fa la proposta, sotto il messaggio.
            Cut cut = cut(said.map(OneShotCoach.Said::text).orElse(null));
            // Contro le regole di Java il testo non si scrive (27/11): il giorno resta libero, e il giro dopo lo richiede.
            String against = againstTheRules(cut.text(), sessions.ruled());
            if (against != null) {
                log.info("A day message ({}) was withheld: it advised \"{}\" against the app's rules", moment.feature,
                        against);
                return false;
            }
            if (cut.text() != null && !cut.text().isBlank()) {
                // Con la nota della diagnosi sotto, quando il controllo ne ha vista una (01/12).
                chat.fromTheCoach(userId, cut.text(), List.of(), null, moment.mark,
                        said.map(OneShotCoach.Said::note).orElse(null));
                written = true;
                proposeTheCancels(userId, moment, sessions, cut.numbers());
                // Il consiglio della home non si riscrive più qui (27/11): dal 19/11 si riscriveva con il buongiorno, anche per
                // chi la home non la apriva, e si paga solo quando la si apre (DECISIONI 2026-11-27).
                if (moment == Moment.OPENING) {
                    // Scritto senza la notte appena passata, ha promesso di riprendere i consigli quando arriva (23/11).
                    if (context.contains(RecoveryFacts.NOT_RECEIVED)) {
                        claims.claim(userId, CoachNudges.Kind.SLEEP_REPLY.name(), PROMISED + day);
                    }
                }
            }
        } finally {
            if (!written && !nothingToSay) {
                claims.release(userId, moment.kind.name(), day);
            }
        }
        return written;
    }

    /**
     * La proposta di annullare le sedute che il messaggio ha detto con {@code CANCEL:} (27/11): solo numeri della lista data al
     * modello, e la proposta la scrive la chat con la sua carta ({@link ChatService#proposeCancelsFromTheDay}). Ogni seduta
     * proposta si segna in {@code coach_nudges}, sotto il motivo del messaggio, perché i messaggi dopo sappiano che è stata
     * proposta ({@link #sessionsFor}). Un errore qui non toglie il messaggio, che è già scritto.
     */
    private void proposeTheCancels(UUID userId, Moment moment, DaySessions sessions, List<Integer> numbers) {
        List<UUID> ids = numbers.stream().filter(n -> n >= 1 && n <= sessions.numbered().size())
                .map(n -> sessions.numbered().get(n - 1)).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        try {
            if (chat.proposeCancelsFromTheDay(userId, ids)) {
                ids.forEach(id -> claims.claim(userId, moment.kind.name(), CANCEL_SUBJECT + id));
            }
        } catch (RuntimeException failed) {
            log.warn("The proposal to cancel a session from the day message failed: {}", failed.toString());
        }
    }

    /** Il testo del buongiorno di oggi, o null: quello che il messaggio sul sonno conferma o cambia. */
    private String goodMorningOf(UUID userId, AthleteNow now) {
        return messages.findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                        userId, ChatMessage.Role.ASSISTANT, ChatMessage.markOf(ChatMessage.OfTheDay.OPENING),
                        now.today().atStartOfDay(now.zone()).toInstant())
                .map(ChatMessage::getContent).orElse(null);
    }

    /**
     * La domanda su una nota da ricontrollare, per il buongiorno (09/11, {@link NoteFollowUp}), o niente: una domanda che
     * non si scrive non ferma il buongiorno.
     */
    private String askedToday(UUID userId, AthleteNow now) {
        try {
            return followUps.questionFor(userId, now)
                    .map(question -> "\nQUESTION TO ASK TODAY: " + question + "\n").orElse("");
        } catch (RuntimeException failed) {
            log.warn("The question about an old note failed: {}", failed.toString());
            return "";
        }
    }

    /**
     * Le regole del messaggio e il tono scelto dall'atleta (09/11, Luca: «il tono deve adattarsi al tono del coach scelto»):
     * quello del coach per tutto, e quello dell'alimentazione dove si parla di cibo, come nei riquadri della home.
     */
    String rulesFor(UUID userId, Moment moment) {
        var tones = users.getCoachTones(userId);
        String sessions = verdicts == null ? "" : SESSION_RULES;
        return moment.rules + sessions + "\n\n" + tones.coach().instruction()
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
