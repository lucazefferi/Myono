package app.myono.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.TextLimits;
import app.myono.event.OtherSportNamed;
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
 * <p><b>Chi non trova una lettura la chiede, e intanto resta sulla regola di prima.</b> Un nome mai letto - una seduta
 * scritta prima del 14/11, o la lettura non ancora arrivata - pubblica {@link OtherSportNamed} e torna vuoto: chi chiama
 * conta come la corsa, e la volta dopo trova la lettura. Un nome letto come «non è uno sport» resta vuoto senza
 * richiederlo.
 *
 * <p>Sta sotto agli strumenti del coach e non conosce il modello: solo il database e un evento
 * ({@code TheBeansHaveNoCycleTest}).
 */
@Service
public class NamedSports {

    private final NamedSportLoadRepository stored;
    private final ApplicationEventPublisher events;

    public NamedSports(NamedSportLoadRepository stored, ApplicationEventPublisher events) {
        this.stored = stored;
        this.events = events;
    }

    /**
     * Il nome come lo confronta l'app: minuscolo, gli spazi compattati; null quando non c'è, o quando è più lungo del nome
     * di uno sport ({@link TextLimits#OTHER_SPORT_NAME}) - «Che cosa hai fatto?» del modulo a mano accetta una frase, e una
     * frase non è un nome da leggere.
     */
    public static String keyOf(String name) {
        if (name == null) {
            return null;
        }
        String key = name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return key.isEmpty() || key.length() > TextLimits.OTHER_SPORT_NAME ? null : key;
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
                asWritten.putIfAbsent(key, name.strip());
            }
        }
        Map<String, SportLoad> read = new LinkedHashMap<>();
        if (asWritten.isEmpty()) {
            return read;
        }
        Map<String, Stored> rows = stored.findByUserIdAndNameKeyIn(userId, asWritten.keySet());
        asWritten.forEach((key, name) -> {
            Stored row = rows.get(key);
            if (row == null) {
                events.publishEvent(new OtherSportNamed(userId, name));
            } else {
                loadOf(row).ifPresent(load -> read.put(key, load));
            }
        });
        return read;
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
        BigDecimal known = WorkoutEnergyEstimate.metForDescription(name);
        return known != null ? Optional.of(known) : of(userId, name).map(load -> load.effort().met());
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
                    row.hard(), SportLoad.Effort.valueOf(row.effort())));
        } catch (IllegalArgumentException unknownValue) {
            return Optional.empty();
        }
    }

    private static Intensity intensity(String stored) {
        return stored == null ? null : Intensity.valueOf(stored);
    }
}
