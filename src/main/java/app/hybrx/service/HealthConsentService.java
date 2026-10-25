package app.hybrx.service;

import app.hybrx.dto.ConsentRow;
import app.hybrx.model.PhoneRead;
import app.hybrx.repository.HealthConsentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The consent the one button on the card asks for, which covers both readings at once.
 *
 * <p>Its own class because it belongs to neither of the two services that read: steps and workouts
 * each record and withdraw their own scope, but *agreeing* is a single act by the athlete — one
 * dialogue naming both readings, answered once. Hanging it off whichever service happened to be
 * nearby is how a rule ends up in two places, and there is a note in {@code CLAUDE.md} about that.
 *
 * <p>The pilot flag is read here, not by the callers: two pages draw this state and a switch
 * consulted in two places is a switch that ends up meaning two things. With the pilot off the
 * answer is {@code NONE}, which is also what a page with nothing to offer looks like.
 */
@Service
public class HealthConsentService {

    private final HealthConsentRepository consents;
    private final boolean enabled;

    public HealthConsentService(HealthConsentRepository consents,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.consents = consents;
        this.enabled = enabled;
    }

    /**
     * What the athlete has agreed to, and when each reading last landed.
     *
     * <p>One query, drawn by the card and by the home: the card to decide whether the next tap
     * needs the dialogue, the home to decide whether opening the app may read again yet.
     */
    @Transactional(readOnly = true)
    public HealthConsentRepository.State state(UUID userId) {
        return enabled ? consents.state(userId) : HealthConsentRepository.State.NONE;
    }

    /**
     * Whether the phone may be read now: every reading agreed to, to a text still valid. Asked by the
     * start of a read ({@code POST /api/health/context}), which a page drawn before a withdrawal on
     * another device can still call (taglio 9, D6).
     */
    @Transactional(readOnly = true)
    public boolean mayRead(UUID userId) {
        return state(userId).complete();
    }

    /**
     * Le righe di «Dal telefono» della pagina «I tuoi consensi» (23/10), nell'ordine del mock: passi, calorie, sonno,
     * allenamenti, GPS. Con il pilota spento solo il GPS: le altre quattro non si leggono per nessuno, e un interruttore
     * che non comanda niente è una promessa falsa.
     *
     * <p>Due query, quale che sia il numero delle righe: i consensi con la loro data e le letture spente.
     */
    @Transactional(readOnly = true)
    public List<ConsentRow> phoneRows(UUID userId) {
        Map<PhoneRead, Instant> off = consents.switchedOff(userId);
        Map<String, Instant> granted = enabled ? consents.grantedAt(userId) : Map.of();
        List<ConsentRow> rows = new ArrayList<>();
        for (PhoneRead read : PhoneRead.values()) {
            if (read.consentScope() == null) {
                rows.add(off.containsKey(read) ? new ConsentRow(read, ConsentRow.State.OFF, off.get(read))
                        : new ConsentRow(read, ConsentRow.State.ON, null));
                continue;
            }
            if (!enabled) {
                continue;
            }
            Instant given = granted.get(read.consentScope());
            if (given == null) {
                rows.add(new ConsentRow(read, ConsentRow.State.NOT_GIVEN, null));
            } else if (off.containsKey(read)) {
                rows.add(new ConsentRow(read, ConsentRow.State.OFF, off.get(read)));
            } else if (read.needs() != null && off.containsKey(read.needs())) {
                rows.add(new ConsentRow(read, ConsentRow.State.WAITS, given));
            } else {
                rows.add(new ConsentRow(read, ConsentRow.State.ON, given));
            }
        }
        return rows;
    }

    /**
     * Le letture spente, come le legge {@code health-sync.js} ({@code data-off}): gli id separati da uno spazio, in un
     * ordine fisso. Una query, e nessuna con il pilota spento, che non legge niente: la home la chiede a ogni apertura, e
     * la query in più l'aveva portata a 51 su un tetto di 50 (`TheHomeCountsItsQueriesIT`, main rosso il 23/10).
     */
    @Transactional(readOnly = true)
    public String switchedOffIds(UUID userId) {
        if (!enabled) {
            return "";
        }
        return consents.switchedOff(userId).keySet().stream().map(PhoneRead::id)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    /** Se il GPS è spento: la corsa e le ripetute misurano solo il tempo, senza chiedere la posizione. */
    @Transactional(readOnly = true)
    public boolean locationOff(UUID userId) {
        return consents.isOff(userId, PhoneRead.LOCATION);
    }

    /**
     * Accende o spegne una lettura, subito: la lettura dopo la rispetta (Luca: «Ferma solo la lettura», 23/10). Non tocca
     * il consenso né i dati arrivati - per quello c'è «Elimina i dati importati».
     */
    @Transactional
    public void switchTo(UUID userId, PhoneRead read, boolean on, Instant when) {
        consents.switchTo(userId, read, on, when);
    }

    /**
     * Il primo consenso, dato accendendo una lettura in «I tuoi consensi» (25/10, Luca: «L'interruttore deve essere
     * sempre attivabile e disattivabile. Se uno lo sta attivando per la prima volta, gli mostri il pop-up»). Il pop-up è
     * quello di Sincronizzazioni, che nomina tutte le letture, e il sì le concede tutte, come «Sincronizza»
     * ({@link #grantAll}); accesa resta la lettura toccata, con quella di cui ha bisogno (le calorie con i passi), e le
     * altre mai concesse prima restano spente: si accendono una per una, senza un altro pop-up.
     *
     * @return falso, e niente scritto, con il pilota spento o per una lettura senza consenso di Hybrx (il GPS)
     */
    @Transactional
    public boolean grantFrom(UUID userId, PhoneRead read, Instant when) {
        if (!enabled || read.consentScope() == null) {
            return false;
        }
        Map<String, Instant> granted = consents.grantedAt(userId);
        List<PhoneRead> neverGiven = java.util.Arrays.stream(PhoneRead.values())
                .filter(other -> other.consentScope() != null && granted.get(other.consentScope()) == null).toList();
        grantAll(userId, when);
        for (PhoneRead other : neverGiven) {
            if (other != read && other != read.needs()) {
                consents.switchTo(userId, other, false, when);
            }
        }
        consents.switchTo(userId, read, true, when);
        if (read.needs() != null) {
            consents.switchTo(userId, read.needs(), true, when);
        }
        return true;
    }

    /**
     * The athlete said yes, to every reading, in the dialogue that names them all.
     *
     * <p>Written at the moment of the answer rather than at the first upload. An agreement that is
     * only recorded when data happens to arrive is an agreement that cannot be produced for the
     * athlete whose phone returned nothing — and the reading happened all the same.
     */
    @Transactional
    public void grantAll(UUID userId, Instant when) {
        consents.grant(userId, HealthConsentRepository.STEPS, when);
        consents.grant(userId, HealthConsentRepository.WORKOUTS, when);
        consents.grant(userId, HealthConsentRepository.SLEEP, when);
    }
}
