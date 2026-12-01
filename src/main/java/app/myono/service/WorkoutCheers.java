package app.myono.service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.model.Activity;
import app.myono.model.AppSection;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.UserAccountRepository;

/**
 * <b>Il messaggio in chat cinque minuti dopo un allenamento</b>, scritto da Java (01/12, Davide: <i>«5 minuti dopo che, ad
 * esempio, io ho fatto una scheda di palestra tramite applicazione, la chiudo [...] deve arrivare una notifica in chat con
 * scritto tipo Strava [...] complimenti per il tuo allenamento, oppure bravo Davide, seduta conclusa [...] deve dirgli anche il
 * numero di allenamento della settimana [...] un po' randomico e motivazionale, deve celebrare l'impegno [...] se invece io
 * faccio una corsa solo con l'orologio e poi me la manda a salute, 5 minuti dopo mi arriva la notifica in chat, è entrata la
 * seduta di corsa da salute [...] guarda com'è andata la tua seduta»</i>; DECISIONI 2026-12-01 (14)).
 *
 * <p>Una responsabilità che nessuna classe aveva: {@link CoachNudges} scrive quando l'atleta apre la Home o la chat, e questo
 * messaggio deve arrivare anche con l'app chiusa, con la notifica. Quindi un giro ogni minuto ({@link #cheerDue}) che cerca
 * <b>con una query sola, per tutti gli atleti</b>, gli allenamenti entrati in Myono fra sei ore e cinque minuti fa che non hanno
 * ancora il loro messaggio ({@link CoachNudgeRepository#workoutsWithoutTheirMessage}); per ognuno prende il motivo
 * ({@link CoachNudges.Kind#WORKOUT_DONE}, con l'id della riga come soggetto: una volta, anche con più istanze) e scrive. Un
 * allenamento fatto in app e arrivato anche dall'orologio è una riga sola ({@code DuplicateWorkoutMerge}), quindi un messaggio
 * solo. Per ognuno anche due letture, il conto della settimana e il nome: sono per messaggio, non per atleta, e i messaggi di
 * un minuto sono pochi.
 *
 * <p>Il testo: il nome, lo sport, il numero dell'allenamento nella settimana dell'atleta (da lunedì a domenica nel suo fuso,
 * ogni allenamento di ogni sport, lui compreso) a parole, e una frase diversa per uno fatto in app, uno arrivato da Salute o da
 * Health Connect, e uno entrato in un altro modo (un {@code .FIT}, una foto, scritto a mano). Le frasi cambiano con un seme
 * dell'allenamento. Sotto, «Guarda com'è andata»: un indirizzo fisso ({@link AppSection#LAST_WORKOUT}) che cerca l'ultimo
 * allenamento di chi lo tocca, mai un id nel messaggio. Nessuna chiamata al modello, niente da contare in nessun tetto.
 *
 * <p><b>Cosa non fa, di proposito.</b> Un allenamento entrato più di {@link #UNTIL} fa non si festeggia più (un riavvio lungo,
 * un deploy fermo: il giorno dopo non è una festa); uno cominciato più di {@link #STARTED_WITHIN} fa nemmeno, perché la prima
 * sincronizzazione di Salute porta in un minuto le settimane di prima, e non sono trenta messaggi.
 */
@Service
public class WorkoutCheers {

    private static final Logger log = LoggerFactory.getLogger(WorkoutCheers.class);

    /** Davide: «5 minuti dopo». Il tempo di correggere un allenamento chiuso per sbaglio, o che l'orologio si unisca. */
    static final Duration AFTER = Duration.ofMinutes(5);

    /** Oltre questo dall'entrata non si scrive più: il messaggio è di quel momento. */
    static final Duration UNTIL = Duration.ofHours(6);

    /** Solo un allenamento cominciato da poco: lo storico che una sincronizzazione porta tutto insieme non si festeggia. */
    static final Duration STARTED_WITHIN = Duration.ofHours(24);

    /** Al più tanti messaggi per giro: il resto al giro dopo, un minuto più tardi. */
    static final int A_ROUND = 200;

    /** Fino a quale numero l'allenamento della settimana si dice a parole («il quattordicesimo»); oltre, con la cifra. */
    static final int ORDINALS = 14;

    /** Quante frasi per un allenamento fatto in app, arrivato dal telefono, entrato in un altro modo. */
    static final int IN_APP_PHRASES = 4;
    static final int FROM_HEALTH_PHRASES = 3;
    static final int OTHER_PHRASES = 2;

    /** Da dove arriva un allenamento letto da Salute (iPhone) o da Health Connect (Android): le fonti del telefono. */
    static final String HEALTHKIT = "HEALTHKIT";
    static final String HEALTH_CONNECT = "HEALTH_CONNECT";

    private final CoachNudgeRepository claims;
    private final ChatService chat;
    private final AthleteClock clock;
    private final AthleteLanguage language;
    private final UserAccountRepository accounts;
    private final MessageSource messages;
    private final boolean enabled;

    public WorkoutCheers(CoachNudgeRepository claims, ChatService chat, AthleteClock clock, AthleteLanguage language,
            UserAccountRepository accounts, MessageSource messages,
            @Value("${app.workout-cheers.enabled:true}") boolean enabled) {
        this.claims = claims;
        this.chat = chat;
        this.clock = clock;
        this.language = language;
        this.accounts = accounts;
        this.messages = messages;
        this.enabled = enabled;
    }

    /**
     * Ogni minuto, gli allenamenti maturi. Un allenamento che fallisce non ferma gli altri, e il suo motivo si lascia: il giro
     * dopo riprova, finché è nelle sei ore.
     */
    @Scheduled(fixedDelayString = "${app.workout-cheers.every:PT1M}", initialDelayString = "${app.workout-cheers.first:PT1M}")
    public void cheerDue() {
        if (!enabled) {
            return;
        }
        Instant now = Instant.now();
        int written = 0;
        for (CoachNudgeRepository.WorkoutDone done : claims.workoutsWithoutTheirMessage(CoachNudges.Kind.WORKOUT_DONE.name(),
                now.minus(UNTIL), now.minus(AFTER), now.minus(STARTED_WITHIN), A_ROUND)) {
            try {
                if (cheer(done)) {
                    written++;
                }
            } catch (RuntimeException failed) {
                log.warn("The message after a workout failed: {}", failed.toString());
            }
        }
        if (written > 0) {
            log.info("Workout messages written: {}", written);
        }
    }

    /** Il messaggio di un allenamento, se nessuno l'ha già preso. Se l'ha scritto. */
    boolean cheer(CoachNudgeRepository.WorkoutDone done) {
        String kind = CoachNudges.Kind.WORKOUT_DONE.name();
        String subject = done.activityId().toString();
        if (!claims.claim(done.userId(), kind, subject)) {
            return false;
        }
        boolean written = false;
        try {
            ZoneId zone = clock.zoneOf(done.userId());
            Instant monday = done.startTime().atZone(zone).toLocalDate()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant();
            int ordinal = claims.workoutsStartedBetween(done.userId(), monday, done.startTime());
            String name = accounts.findById(done.userId()).map(account -> account.getDisplayName()).orElse(null);
            Locale locale = language.of(done.userId()).toLocale();
            chat.fromTheCoach(done.userId(), say(phrase(done, name, ordinal), locale), List.of(AppSection.LAST_WORKOUT),
                    null);
            written = true;
        } finally {
            if (!written) {
                claims.release(done.userId(), kind, subject);
            }
        }
        return true;
    }

    /** Da dove è entrato un allenamento, per la frase. */
    enum Way { IN_APP, FROM_HEALTH, OTHER }

    static Way wayOf(String source) {
        if (Activity.SOURCE_IN_APP.equals(source)) {
            return Way.IN_APP;
        }
        return HEALTHKIT.equals(source) || HEALTH_CONNECT.equals(source) ? Way.FROM_HEALTH : Way.OTHER;
    }

    /**
     * Una frase da scrivere: la chiave e i suoi argomenti, che sono a loro volta chiavi ({@link Words}) o parole già pronte.
     */
    record Phrase(String key, List<Object> args) {
        Phrase {
            args = args == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(args));
        }
    }

    /** Un argomento che è una chiave a sua volta (il numero a parole, lo sport, l'app del telefono), con uno spazio davanti se serve. */
    record Words(String key, boolean spaced) {
    }

    /**
     * La frase di un allenamento, senza leggere niente: le prove la chiamano con i fatti che vogliono. Gli argomenti delle frasi
     * {@code nudge.workoutDone.*}: {0} il nome con uno spazio davanti, o niente; {1} il numero nella settimana a parole con
     * l'articolo («il terzo», «l'ottavo»: in italiano l'articolo cambia con la parola); {2} lo sport con lo spazio davanti («
     * di corsa»), o niente per un allenamento senza disciplina; {3} l'app del telefono. Oltre {@link #ORDINALS} il numero è una
     * cifra, in una frase sua ({@code nudge.workoutDone.many}).
     */
    static Phrase phrase(CoachNudgeRepository.WorkoutDone done, String name, int ordinal) {
        java.util.SplittableRandom pick = new java.util.SplittableRandom(done.activityId().hashCode());
        String named = name == null || name.isBlank() ? "" : " " + name.strip();
        SportType sport = SportType.normalize(done.sportType());
        Object sportWords = sport == SportType.OTHER || sport == SportType.TRAINING ? ""
                : new Words("nudge.workoutDone.sport." + sport.name().toLowerCase(Locale.ROOT), true);
        int count = Math.max(1, ordinal);
        if (count > ORDINALS) {
            return new Phrase("nudge.workoutDone.many", List.of(named, count, sportWords));
        }
        Words nth = new Words("nudge.workoutDone.nth." + count, false);
        return switch (wayOf(done.source())) {
            case IN_APP -> new Phrase("nudge.workoutDone.app." + (1 + pick.nextInt(IN_APP_PHRASES)),
                    List.of(named, nth, sportWords));
            case FROM_HEALTH -> new Phrase("nudge.workoutDone.health." + (1 + pick.nextInt(FROM_HEALTH_PHRASES)),
                    List.of(named, nth, sportWords, new Words("nudge.workoutDone.from." + done.source(), false)));
            case OTHER -> new Phrase("nudge.workoutDone.other." + (1 + pick.nextInt(OTHER_PHRASES)),
                    List.of(named, nth, sportWords));
        };
    }

    /** La frase nella lingua dell'atleta. */
    String say(Phrase phrase, Locale locale) {
        Object[] args = phrase.args().stream().map(arg -> arg instanceof Words words
                ? (words.spaced() ? " " : "") + messages.getMessage(words.key(), null, words.key(), locale)
                : arg).toArray();
        return messages.getMessage(phrase.key(), args, phrase.key(), locale);
    }
}
