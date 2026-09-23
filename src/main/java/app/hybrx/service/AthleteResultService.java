package app.hybrx.service;

import app.hybrx.dto.TextLimits;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ResultView;
import app.hybrx.model.AthleteResult;
import app.hybrx.repository.AthleteEventRepository;
import app.hybrx.repository.AthleteResultRepository;

/**
 * Registra com'è andata una gara o un test, e rilegge lo storico.
 *
 * <p><b>Ogni numero arriva come testo e "illeggibile" vuol dire "non l'ha detto".</b> È la scelta
 * che questo progetto ha già preso due volte — {@code PlanSaveForm}, il livello dichiarato — e qui
 * pesa di più: il modulo si compila la sera di una gara, con il telefono in mano e la testa
 * altrove. Un errore di binding che respinge l'intero modulo perché il tempo è scritto «1:42:07»
 * invece che in secondi sarebbe un risultato perso per sempre, perché nessuno lo riscrive.
 */
@Service
public class AthleteResultService {

    /** Quanti ne legge {@link #history}, al massimo. Niente si legge mai tutto. */
    public static final int A_PAGE = 50;

    private final AthleteResultRepository results;
    private final AthleteEventRepository events;
    private final DashboardService dashboard;

    public AthleteResultService(AthleteResultRepository results, AthleteEventRepository events,
            DashboardService dashboard) {
        this.results = results;
        this.events = events;
        this.dashboard = dashboard;
    }

    /**
     * Scrive il risultato di una data segnata, o corregge quello che c'è già.
     *
     * <p><b>Sicuro da premere due volte</b>, che è la regola di ogni riga scritta per conto
     * dell'atleta vista da qui: l'unico modulo che scrive in questa tabella è legato a una data, e
     * ricaricare la pagina dopo il salvataggio non deve produrre due tempi per la stessa gara. Lo
     * tiene anche un {@code UNIQUE} sulla colonna, perché una regola che vive solo in Java è una
     * regola che il giorno di una richiesta concorrente non c'è.
     *
     * @return vuoto se la data non è di questo atleta, o non è una cosa di cui si chiede il
     *     risultato
     */
    @Transactional
    public Optional<UUID> record(UUID userId, UUID eventId, String duration, String distanceKm,
            String heartRate, String elevation, String note) {
        return events.findByIdAndUserId(eventId, userId)
                .filter(event -> event.getKind().canHaveAResult())
                .map(event -> {
                    AthleteResult result = results.findByEventIdAndUserId(eventId, userId)
                            .orElseGet(() -> new AthleteResult(
                                    userId, eventId, event.getEventOn(), event.getSport()));
                    result.record(
                            Durations.secondsFrom(duration),
                            kilometresAsMetres(within(distanceKm, TextLimits.RESULT_DISTANCE_KM)),
                            small(within(heartRate, TextLimits.RESULT_HEART_RATE), 30, 250),
                            decimal(within(elevation, TextLimits.RESULT_ELEVATION), 0, 30000),
                            note == null || note.isBlank() ? null : trimmed(note));
                    results.save(result);
                    // Il coach legge lo storico: una gara appena registrata cambia quello che ha da
                    // dire, quindi la sua lettura va rifatta.
                    dashboard.invalidate(userId);
                    return result.getId();
                });
    }

    /**
     * I risultati dal più recente, fino a {@link #A_PAGE}: la prima pagina e basta, senza un
     * parametro per le altre. Oggi nessun chiamante (codice morto, scan di produzione).
     */
    @Transactional(readOnly = true)
    public List<ResultView> history(UUID userId) {
        return results.findByUserIdOrderByHappenedOnDesc(userId, PageRequest.of(0, A_PAGE))
                .stream().map(ResultView::of).toList();
    }

    /**
     * I risultati già registrati, per id della data segnata, per le gare che una pagina disegna.
     *
     * <p>Una mappa e una query sola: il template chiede «questa gara ha già un risultato?» una
     * volta per riga, e senza la mappa sarebbe una query per riga.
     */
    @Transactional(readOnly = true)
    public java.util.Map<UUID, ResultView> byEvent(UUID userId, List<UUID> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return java.util.Map.of();
        }
        return results.findByUserIdAndEventIdIn(userId, eventIds).stream()
                .collect(java.util.stream.Collectors.toMap(
                        AthleteResult::getEventId, ResultView::of));
    }

    /** Quello già registrato per una data segnata, per riaprire il modulo com'era. */
    @Transactional(readOnly = true)
    public Optional<ResultView> forEvent(UUID userId, UUID eventId) {
        return results.findByEventIdAndUserId(eventId, userId).map(ResultView::of);
    }

    private static String trimmed(String note) {
        String clean = note.trim();
        return clean.length() <= TextLimits.RESULT_NOTE
                ? clean : clean.substring(0, TextLimits.RESULT_NOTE);
    }

    /**
     * Il numero scritto, o null se e' piu' lungo di quanto la pagina lascia scrivere: vale come un
     * numero che non si legge, cioe' il campo resta vuoto. Chiesto prima di costruire il numero,
     * perche' dopo e' tardi: {@code kilometresAsMetres} fa {@code setScale} anche su un valore che il
     * controllo d'intervallo ha lasciato passare, e su {@code 1e-9999999} ci mette secondi.
     */
    private static String within(String typed, int most) {
        return TextLimits.fits(typed, most) ? typed : null;
    }

    /**
     * I chilometri che l'atleta scrive, in metri.
     *
     * <p>Si chiedono in chilometri perché è così che si parla di una gara — «la 21 di Verona» — e
     * si tengono in metri perché è così che li tiene {@code activities}, e due unità per la stessa
     * grandezza sono una conversione dimenticata da qualche parte.
     */
    private static BigDecimal kilometresAsMetres(String typed) {
        BigDecimal km = decimal(typed, 0, 1000);
        return km == null ? null : km.multiply(BigDecimal.valueOf(1000)).setScale(1,
                java.math.RoundingMode.HALF_UP);
    }

    private static Short small(String typed, int least, int most) {
        BigDecimal value = decimal(typed, least, most);
        return value == null ? null : value.shortValue();
    }

    private static BigDecimal decimal(String typed, int least, int most) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(typed.trim().replace(',', '.'));
            return value.compareTo(BigDecimal.valueOf(least)) >= 0
                    && value.compareTo(BigDecimal.valueOf(most)) <= 0 ? value : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
