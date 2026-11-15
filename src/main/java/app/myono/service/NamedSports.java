package app.myono.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.dto.TextLimits;
import app.myono.event.OtherSportNamed;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.NamedSportLoadRepository;
import app.myono.repository.NamedSportLoadRepository.Stored;
import app.myono.service.SessionLoads.Intensity;

/**
 * Cosa carica uno sport «Altro» per il nome che l'atleta gli ha dato: la risposta che tutti i conti di Java usano al
 * posto della regola «come la corsa» (14/11, DECISIONI 2026-11-15 (5)).
 *
 * <p><b>Una lettura per nome, non per seduta.</b> Il nome si legge una volta ({@link SportNameReader}) e resta in
 * {@code named_sport_loads} (V233), per atleta: le sedute, gli allenamenti registrati e i dolori chiedono qui, per nome.
 * Il nome si confronta minuscolo e con gli spazi compattati ({@link #keyOf}): «MOTOCROSS» e «motocross» sono lo stesso
 * nome, «moto cross» un altro.
 *
 * <p><b>Solo i nomi scritti dall'atleta.</b> Il nome di una seduta «Altro», e il titolo di un allenamento «Altro» scritto
 * a mano o fatto dal vivo ({@link #namedByTheAthlete}): il titolo di un'attività importata non è un nome di sport.
 *
 * <p><b>Chi non trova una lettura la chiede, e intanto resta sulla regola di prima.</b> Un nome mai letto - una seduta
 * scritta prima del 14/11, o la lettura non ancora arrivata - pubblica {@link OtherSportNamed} (una volta ogni trenta
 * minuti per nome) e torna vuoto: chi chiama
 * conta come la corsa, e la volta dopo trova la lettura. Un nome letto come «non è uno sport» resta vuoto senza
 * richiederlo.
 *
 * <p>Sta sotto agli strumenti del coach e non conosce il modello: solo il database e un evento
 * ({@code TheBeansHaveNoCycleTest}).
 */
@Service
public class NamedSports {

    /** Ogni quanto lo stesso nome non letto si richiede: il lettore ha la stessa attesa ({@code SportNameReader}). */
    static final Duration ASK_AGAIN_AFTER = Duration.ofMinutes(30);

    private final NamedSportLoadRepository stored;
    private final ApplicationEventPublisher events;

    /**
     * Quello che la tabella ha detto di un nome, per atleta e per nome, per trenta minuti: la riga, o vuoto per un nome che
     * la tabella non ha ancora. Due motivi, misurati.
     *
     * <p><b>Un evento per nome, non uno per conto.</b> Un nome senza lettura lo cercano cinque conti a ogni visita
     * (l'impronta, il blocco del coach, le colonne, la condizione, le zone di ieri), e ognuno pubblicava un evento: cinque
     * lavori in sottofondo per lo stesso nome, e oltre i tre in coda per atleta l'esecutore scarta con un avviso, anche
     * lavori che non c'entrano. Ora la richiesta parte quando il «non c'è» entra qui: una volta ogni trenta minuti.
     *
     * <p><b>La Home sotto il suo tetto.</b> Con uno sport «Altro» in programma e uno fatto ieri la seconda apertura
     * della Home costava 66 istruzioni contro le 64 del tetto ({@code TheHomeCountsItsQueriesIT}, 15/11): due letture di
     * questa tabella per pagina. Una riga è scritta una volta e non cambia, quindi tenerla costa niente; e il lettore,
     * quando scrive, toglie il «non c'è» ({@link #landed}), così la lettura arrivata si vede subito.
     *
     * <p>Risultati ricalcolabili e non entità, la chiave porta l'atleta, un tetto e una scadenza
     * ({@code src/main/java/CLAUDE.md}). Una riga tolta a mano, o da «ricomincia da capo», resta qui al più trenta minuti:
     * è la lettura di un nome, e lo stesso nome avrebbe la stessa lettura.
     */
    private final Cache<String, Optional<Stored>> known = Caffeine.newBuilder()
            .expireAfterWrite(ASK_AGAIN_AFTER).maximumSize(10_000).build();

    public NamedSports(NamedSportLoadRepository stored, ApplicationEventPublisher events) {
        this.stored = stored;
        this.events = events;
    }

    /**
     * Il nome di uno sport come lo tiene l'app, o null quando non è un nome da leggere. Una regola sola con le sedute
     * ({@link PlannedSession#cleanSportName}: lettere, cifre, spazi e pochi segni): «Motocross 🏍» scritto in «Registra un
     * allenamento» e «Motocross» messo in programma sono lo stesso sport, e al modello va il nome pulito. Null quando è
     * più lungo del nome di uno sport ({@link TextLimits#OTHER_SPORT_NAME}), <b>guardato prima di pulire</b>: «Che cosa
     * hai fatto?» del modulo a mano accetta una frase, e una frase tagliata a quaranta caratteri non è un nome.
     */
    public static String cleanName(String name) {
        if (name == null) {
            return null;
        }
        String written = name.strip().replaceAll("\\s+", " ");
        return written.isEmpty() || written.length() > TextLimits.OTHER_SPORT_NAME ? null
                : PlannedSession.cleanSportName(written);
    }

    /** Il nome come lo confronta l'app: quello pulito ({@link #cleanName}), minuscolo; null quando non è un nome. */
    public static String keyOf(String name) {
        String clean = cleanName(name);
        return clean == null ? null : clean.toLowerCase(Locale.ROOT);
    }

    /**
     * Se il titolo di un allenamento è il nome di uno sport scritto dall'atleta: solo un allenamento «Altro» che ha scritto
     * l'app - a mano, o fatto dal vivo dalla sua seduta. Un'attività arrivata da un orologio, da un file o dal telefono no,
     * anche quando l'app non ne conosce lo sport: il suo titolo l'ha scritto il fornitore o è una frase dell'atleta
     * («Sciata a Cervinia con papà»), e non va al modello. La regola sta qui, una volta, per le colonne dei sette giorni,
     * la condizione e le zone lavorate ieri: scritta in ognuno dei tre con {@code SportType.normalize}, prendeva anche
     * «Yoga» e «AlpineSki» di un orologio, che {@code normalize} porta su «Altro».
     *
     * @param sportType lo sport come sta in {@code activities.sport_type}
     * @param source    da dove viene l'allenamento, {@code activities.source}
     */
    public static boolean namedByTheAthlete(String sportType, String source) {
        return sportType != null && SportType.OTHER.id().equalsIgnoreCase(sportType.strip())
                && (Activity.SOURCE_MANUAL.equals(source) || Activity.SOURCE_IN_APP.equals(source));
    }

    /**
     * Le letture di questi nomi, per chiave ({@link #keyOf}): una query per tutti. Dentro ci sono solo gli sport
     * riconosciuti; per un nome mai letto parte la richiesta di leggerlo.
     */
    @Transactional(readOnly = true)
    public Map<String, SportLoad> of(UUID userId, Collection<String> names) {
        Map<String, String> asWritten = new LinkedHashMap<>();
        for (String name : names) {
            String key = keyOf(name);
            if (key != null) {
                asWritten.putIfAbsent(key, cleanName(name));
            }
        }
        Map<String, SportLoad> read = new LinkedHashMap<>();
        if (asWritten.isEmpty()) {
            return read;
        }
        Map<String, Optional<Stored>> rows = new LinkedHashMap<>();
        Set<String> toAsk = new LinkedHashSet<>();
        for (String key : asWritten.keySet()) {
            Optional<Stored> remembered = known.getIfPresent(userId + ":" + key);
            if (remembered == null) {
                toAsk.add(key);
            } else {
                rows.put(key, remembered);
            }
        }
        if (!toAsk.isEmpty()) {
            Map<String, Stored> found = stored.findByUserIdAndNameKeyIn(userId, toAsk);
            for (String key : toAsk) {
                Optional<Stored> row = Optional.ofNullable(found.get(key));
                known.put(userId + ":" + key, row);
                rows.put(key, row);
                if (row.isEmpty()) {
                    // Mai letto: si chiede adesso, e per trenta minuti nessun altro conto lo richiede.
                    events.publishEvent(new OtherSportNamed(userId, asWritten.get(key)));
                }
            }
        }
        rows.forEach((key, row) -> row.flatMap(NamedSports::loadOf).ifPresent(load -> read.put(key, load)));
        return read;
    }

    /**
     * La lettura di un nome è appena stata scritta (o qualcuno l'aveva già scritta): quello che si ricordava di quel nome
     * si butta, e il prossimo conto lo rilegge dalla tabella. Lo chiama il lettore, {@link SportNameReader}.
     */
    void landed(UUID userId, String key) {
        known.invalidate(userId + ":" + key);
    }

    /**
     * La lettura di un nome fra quelle già lette da {@link #of(UUID, Collection)}, o null: anche per una seduta senza nome,
     * che è quasi ogni seduta - e {@code Map.of().get(null)} solleva ({@code src/main/java/CLAUDE.md}).
     */
    public static SportLoad readFor(Map<String, SportLoad> read, String name) {
        String key = keyOf(name);
        return key == null ? null : read.get(key);
    }

    /** La lettura di un nome, o vuoto: non letto ancora, o non uno sport. */
    @Transactional(readOnly = true)
    public Optional<SportLoad> of(UUID userId, String name) {
        String key = keyOf(name);
        return key == null ? Optional.empty() : Optional.ofNullable(of(userId, Set.of(name)).get(key));
    }

    /**
     * Il MET di uno sport scritto dall'atleta: prima le parole che Java conosce ({@link
     * WorkoutEnergyEstimate#metForDescription}: «padel», «yoga»), poi la lettura del nome; vuoto quando non c'è né l'una né
     * l'altra, e chi chiama resta sul MET di «Altro».
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> metOf(UUID userId, String name) {
        // Le parole note prima della tabella: per «padel» non serve nemmeno una lettura.
        Optional<BigDecimal> known = metOf((SportLoad) null, name);
        return known.isPresent() ? known : metOf(of(userId, name).orElse(null), name);
    }

    /**
     * La stessa regola per chi ha già le letture in mano (le colonne dei sette giorni): prima le parole che Java conosce,
     * poi la lettura. Una regola sola, o un «Padel» salvava le calorie con il MET delle parole e disegnava la colonna con
     * quello della lettura.
     *
     * @param read la lettura del nome, o null
     */
    public static Optional<BigDecimal> metOf(SportLoad read, String name) {
        BigDecimal known = WorkoutEnergyEstimate.metForDescription(name);
        return known != null ? Optional.of(known) : Optional.ofNullable(read).map(load -> load.effort().met());
    }

    /**
     * Se uno sport «Altro» si misura in distanza, con il GPS, per il nome che l'atleta gli ha dato (15/11, Luca: <i>«coach
     * deve capire che sport è e applicare gps se ha senso»</i>; non per gli sport a motore, che la lettura dice di no:
     * <i>«nessuno gira in moto col telefono»</i>). Lo dice la lettura del nome; falso finché il nome non è
     * stato letto o quando non dice uno sport - e allora «Altro sport» resta a tempo, com'è dall'08/11
     * ({@code LiveWorkoutService.TIME_ONLY}). Chi lo chiede per un nome mai letto ne fa partire la lettura.
     */
    @Transactional(readOnly = true)
    public boolean measuredByDistance(UUID userId, String name) {
        return of(userId, name).map(SportLoad::byDistance).orElse(false);
    }

    /**
     * Se un nome ha gia' la sua lettura, qualunque cosa dica - uno sport, in distanza o no, o «non è uno sport». Lo chiede
     * la pagina dal vivo per sapere se ha senso aspettare ({@code LiveWorkoutController}): uno yoga gia' letto non diventera'
     * uno sport in distanza fra tre secondi, e richiederlo a ogni apertura erano cinque richieste per niente (revisione,
     * 15/11). Come ogni altra domanda, per un nome mai letto ne fa partire la lettura. Vero anche per quello che non e' un
     * nome da leggere: non c'e' niente da aspettare.
     */
    @Transactional(readOnly = true)
    public boolean alreadyRead(UUID userId, String name) {
        String key = keyOf(name);
        if (key == null) {
            return true;
        }
        of(userId, Set.of(name));
        Optional<Stored> row = known.getIfPresent(userId + ":" + key);
        return row != null && row.isPresent();
    }

    /** Un nome appena scritto in una seduta: se nessuno l'ha letto, si chiede di leggerlo. Non aspetta la lettura. */
    @Transactional(readOnly = true)
    public void readSoon(UUID userId, String name) {
        of(userId, name);
    }

    /**
     * Una riga come lettura, o vuoto: «non è uno sport», o un valore che l'elenco di oggi non ha più (una riga scritta da
     * una versione con un valore in più non deve fermare la pagina: si resta sulla regola di prima).
     */
    static Optional<SportLoad> loadOf(Stored row) {
        if (!row.recognised() || row.effort() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new SportLoad(intensity(row.lower()), intensity(row.upper()), intensity(row.core()),
                    row.hard(), SportLoad.Effort.valueOf(row.effort()), row.byDistance()));
        } catch (IllegalArgumentException unknownValue) {
            return Optional.empty();
        }
    }

    private static Intensity intensity(String stored) {
        return stored == null ? null : Intensity.valueOf(stored);
    }
}
