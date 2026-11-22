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
 * <p>Tre messaggi, uno per giorno ciascuno: l'apertura dalle 8 ({@link Moment#OPENING}), la chiusura dalle 20
 * ({@link Moment#CLOSING}), e la risposta al check-up fatto dopo l'apertura ({@link Moment#CHECKUP}). Li scrive il modello,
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
 * non ci sono ancora (DA-FARE §75), quindi il messaggio lo trova chi apre l'app, e chi non la apre più non costa due chiamate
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
    private final org.springframework.context.ApplicationEventPublisher events;
    private final boolean enabled;

    public DayBookends(UserActivitySummaryRepository active, AthleteClock clock, CoachNudgeRepository claims,
            OneShotCoach coach, ChatService chat, UserService users, DailyCheckInService checkIns, NoteFollowUp followUps,
            AiBudgetGuard budget, org.springframework.context.ApplicationEventPublisher events,
            @Value("${app.day-bookends.enabled:true}") boolean enabled) {
        this.events = events;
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
    }

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /** Quale dei tre messaggi, con il suo motivo in {@code coach_nudges}, il nome nel registro e le sue regole. */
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
                session, a feeling or a number.""");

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
        return active.isEngagedSince(userId, Instant.now().minus(ACTIVE_WINDOW),
                java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(ACTIVE_WINDOW.toDays() + 1));
    }

    /** Il messaggio di quest'ora per un atleta, se c'è e non è ancora scritto; se l'ha scritto. */
    boolean writeDueFor(UUID userId) {
        AthleteNow now = clock.now(userId);
        Moment moment = momentAt(now.time());
        return moment != null && write(userId, now, moment);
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
        try {
            if (budget.serviceCallsSince(userId, moment.feature, now.today().atStartOfDay(now.zone()).toInstant())
                    >= ATTEMPTS_PER_DAY) {
                return false;
            }
            String context = contextFor(userId, now);
            if (moment == Moment.OPENING) {
                context += askedToday(userId, now);
            }
            Optional<String> text = coach.writeForTheChat(userId, moment.feature, rulesFor(userId, moment), context);
            if (text.isPresent() && !text.get().isBlank()) {
                chat.fromTheCoach(userId, text.get().strip(), List.of(), null, moment.mark);
                written = true;
                // Il consiglio della home si riscrive con il buongiorno (19/11, Davide): lo stesso giorno, gli stessi fatti.
                if (moment == Moment.OPENING) {
                    events.publishEvent(new DayMessageWritten(userId));
                }
            }
        } finally {
            if (!written) {
                claims.release(userId, moment.kind.name(), day);
            }
        }
        return written;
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
        return moment.rules + "\n\n" + tones.coach().instruction()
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
