package app.myono.service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.repository.EffortRepository;
import app.myono.repository.UserAccountRepository;

/**
 * <b>«Quanto hai spinto?»</b> (07/11, Luca: <i>«Aggiungi il tocco alla fine degli allenamenti e gare, tutti (gare si può
 * chiedere dopo) con 10 livelli come dolori, "quanto hai spinto?" 0/3 sono stato/a tranquillo/a, 3/6 [...] nella media,
 * 6/10 ho dato tutto»</i>; e poi <i>«Le richieste oltre alla home devono anche mandare notifiche in chat»</i>).
 *
 * <p>Una domanda per allenamento, su ogni riga di {@code activities}: quelli fatti nell'app, quelli arrivati da un
 * dispositivo, quelli scritti a mano e le gare, che arrivano come l'allenamento del loro giorno. Si chiede alla fine di una
 * seduta fatta nell'app, sulla sua pagina, e sulla Home per l'ultimo allenamento delle {@link #WINDOW} che non ce l'ha:
 * così anche una gara o un allenamento arrivato dall'orologio la sera si chiede dopo. E in chat, una volta, da
 * {@link CoachNudges} ({@code Kind.EFFORT}), con il collegamento alla carta.
 *
 * <p>Il numero lo legge la condizione fisica ({@link WorkoutCosts}): è il modo di sapere quanto è costato un allenamento
 * anche senza orologio né cardiofrequenzimetro. «Dopo» la toglie per questa visita: la domanda torna alla prossima,
 * finché l'allenamento è nella finestra.
 */
@Service
public class EffortAsk {

    /** Per quanto un allenamento senza sforzo si chiede: la finestra in cui la condizione lo conta. */
    public static final Duration WINDOW = Duration.ofHours(48);

    /** I gradini della scala, come quella del dolore. */
    public static final int MOST = 10;

    /**
     * La carta: l'allenamento, il nome con cui si dice, il giorno in parole («oggi», «ieri»), e se la prima fascia si dice
     * al femminile («Tranquilla», dal sesso del profilo).
     */
    public record Card(UUID activityId, String title, String when, boolean female) {
    }

    private final EffortRepository efforts;
    private final UserAccountRepository accounts;
    private final MessageSource messages;
    private final AthleteClock clock;
    /** Il riepilogo della Home, da rifare quando lo sforzo cambia la condizione; null nelle prove. */
    private final DashboardService dashboard;

    public EffortAsk(EffortRepository efforts, UserAccountRepository accounts, MessageSource messages,
            AthleteClock clock, DashboardService dashboard) {
        this.dashboard = dashboard;
        this.clock = clock;
        this.efforts = efforts;
        this.accounts = accounts;
        this.messages = messages;
    }

    /** L'ultimo allenamento delle {@link #WINDOW} senza sforzo, tolti quelli rimandati in questa visita. */
    public Optional<Card> waiting(UUID userId, AthleteNow now, Collection<UUID> later, Locale locale) {
        return waiting(userId, now, later, locale, null);
    }

    /**
     * La stessa carta, con il sesso che la pagina sa già (15/11, DA-FARE §83): la Home ha il profilo della richiesta, e la
     * carta rileggeva l'account per sapere se dire «Com'è andata?» al femminile.
     *
     * @param female dal profilo della pagina; null se la pagina non lo sa, e allora lo legge qui
     */
    public Optional<Card> waiting(UUID userId, AthleteNow now, Collection<UUID> later, Locale locale, Boolean female) {
        return efforts.waiting(userId, now.moment().toInstant().minus(WINDOW), later)
                .map(one -> cardOf(userId, one, now, locale, female));
    }

    /** La carta di un allenamento preciso, se è dell'atleta e non ha ancora lo sforzo (la pagina di una seduta finita). */
    public Optional<Card> forActivity(UUID userId, UUID activityId, Locale locale) {
        if (activityId == null) {
            return Optional.empty();
        }
        AthleteNow now = clock.now(userId);
        return efforts.unrated(userId, activityId, now.moment().toInstant().minus(WINDOW))
                .map(one -> cardOf(userId, one, now, locale, null));
    }

    /**
     * Segna lo sforzo, da 1 a {@link #MOST}.
     *
     * @return se è stato segnato: un numero fuori scala o un allenamento d'altri non scrive niente
     */
    public boolean rate(UUID userId, UUID activityId, int effort) {
        boolean rated = activityId != null && effort >= 1 && effort <= MOST && efforts.rate(userId, activityId, effort);
        if (rated && dashboard != null) {
            // La condizione lo legge (WorkoutCosts): il riepilogo in cache si rifà alla prossima apertura della Home.
            dashboard.invalidate(userId);
        }
        return rated;
    }

    /** La fascia di un numero: 1-3 tranquillo, 4-6 nella media, 7-10 ho dato tutto. */
    public static String bandOf(int effort) {
        return effort <= 3 ? "easy" : effort <= 6 ? "fair" : "all";
    }

    /** Se la prima fascia si dice al femminile: dal sesso del profilo, «Tranquillo» quando non c'è. */
    public boolean isFemale(UUID userId) {
        return accounts.findById(userId).map(account -> account.getSex() == Sex.FEMALE).orElse(false);
    }

    private Card cardOf(UUID userId, EffortRepository.Waiting one, AthleteNow now, Locale locale, Boolean female) {
        String title = one.title() == null || one.title().isBlank() ? sportName(one.sportType(), locale)
                : one.title().strip();
        String when = DaysInWords.phrase(LocalDate.ofInstant(one.startTime(), now.zone()), now.today(),
                        SupportedLanguage.fromTagOrDefault(locale.getLanguage()));
        return new Card(one.activityId(), title, when, female != null ? female : isFemale(userId));
    }

    private String sportName(String sportType, Locale locale) {
        String sport = sportType == null ? "training" : sportType.strip().toLowerCase(Locale.ROOT);
        return messages.getMessage("sport." + sport, null, messages.getMessage("sport.training", null, "", locale),
                locale);
    }
}
