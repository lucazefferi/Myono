package app.myono.service;

import app.myono.dto.ConsentRow;
import app.myono.model.PhoneRead;
import app.myono.repository.HealthConsentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The consents to read the phone, one per reading, and the switches that stop a reading.
 *
 * <p>Its own class because it belongs to none of the services that read: steps, sleep and workouts each record their
 * own scope, but what may be read is one question, asked by the card, the home, the page «I tuoi consensi» and the
 * start of every read. Until 25/10 agreeing was a single act - one dialogue naming every reading, behind «Sincronizza» -
 * and since then each switch asks for its own (Luca: «Ogni interruttore deve chiedere permesso solo di quello che
 * riguarda se stesso»), and «Sincronizza» reads only what was agreed to and is switched on.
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
     * What a read takes now: the readings agreed to, to a text still valid, and switched on - the calories only with the
     * steps on. The rows of «Dal telefono» that are on, in their order, without the GPS (which is not read by
     * «Sincronizza»). Asked by the start of a read ({@code POST /api/health/context}), which a page drawn before a
     * withdrawal on another device can still call (taglio 9, D6), and by the card, which lists them under the button
     * (25/10, Luca: «Sotto il bottone sincronizza ci deve essere premendo il bottone sincronizzerai e poi l'elenco»).
     * Empty with the pilot off.
     */
    @Transactional(readOnly = true)
    public List<PhoneRead> readable(UUID userId) {
        return phoneRows(userId).stream()
                .filter(row -> row.on() && row.read().consentScope() != null)
                .map(ConsentRow::read).toList();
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
     * Il consenso di una lettura, dato dal suo interruttore in «I tuoi consensi», con il suo pop-up (25/10, Luca: «Ogni
     * interruttore deve chiedere permesso solo di quello che riguarda se stesso»). Concede quella lettura e la accende; le
     * calorie viaggiano dentro ai giorni dei passi ({@link PhoneRead#needs}), e il loro sì vale anche per i passi, se non
     * c'era ancora: il pop-up delle calorie lo dice ({@code consents.ask.energyWithSteps}). Le altre letture non le tocca.
     *
     * @return falso, e niente scritto, con il pilota spento o per una lettura senza consenso di Myono (il GPS)
     */
    @Transactional
    public boolean grantFrom(UUID userId, PhoneRead read, Instant when) {
        if (!enabled || read.consentScope() == null) {
            return false;
        }
        consents.grant(userId, read.consentScope(), when);
        consents.switchTo(userId, read, true, when);
        if (read.needs() != null) {
            consents.grant(userId, read.needs().consentScope(), when);
            consents.switchTo(userId, read.needs(), true, when);
        }
        return true;
    }

    /**
     * «No» on the first Home (28/12): the readings agreed to before - on the old setup, or in «I tuoi consensi» - stop too.
     * The consents and what has arrived stay, as for every switch.
     */
    @Transactional
    public void switchAllOff(UUID userId, Instant when) {
        phoneRows(userId).stream().filter(row -> row.read().consentScope() != null && row.state() != ConsentRow.State.NOT_GIVEN)
                .forEach(row -> consents.switchTo(userId, row.read(), false, when));
    }

    /** «Collega» on the first Home (28/12): one yes for every reading, each under its own consent and its own switch. */
    @Transactional
    public void grantAll(UUID userId, Instant when) {
        PhoneRead.CONSENTED.forEach(read -> grantFrom(userId, read, when));
    }
}
