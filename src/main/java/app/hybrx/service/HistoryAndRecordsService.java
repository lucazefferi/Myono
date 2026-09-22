package app.hybrx.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.GymRecord;
import app.hybrx.dto.PersonalRecord;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.AthleteRecord;
import app.hybrx.model.RecordArea;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.AthleteInjuryRepository;
import app.hybrx.repository.AthleteRecordRepository;
import app.hybrx.repository.GymRecordRepository;

/**
 * Lo storico e i record: quello che è già successo, letto da dove già sta.
 *
 * <p><b>Tre sorgenti e nessuna copia.</b> I record di corsa si calcolano dalle attività e dai
 * risultati di gara dichiarati; i massimali di palestra si calcolano dalle serie spuntate; e solo
 * ciò che l'applicazione <i>non ha visto</i> è scritto a mano. Una tabella dei record che
 * raccogliesse tutto sarebbe una seconda copia, e il giorno che diverge nessuno sa quale ha
 * ragione.
 */
@Service
public class HistoryAndRecordsService {

    /** Quanti infortuni legge l'elenco in una volta. Niente si legge mai tutto. */
    public static final int A_PAGE = 50;

    private final ActivityQueryRepository activities;
    private final GymRecordRepository lifts;
    private final AthleteRecordRepository declared;
    private final AthleteInjuryRepository injuries;

    public HistoryAndRecordsService(ActivityQueryRepository activities, GymRecordRepository lifts,
            AthleteRecordRepository declared, AthleteInjuryRepository injuries) {
        this.activities = activities;
        this.lifts = lifts;
        this.declared = declared;
        this.injuries = injuries;
    }

    // ---------------------------------------------------------------- i record

    /** I record di corsa, calcolati: 1 km, 5, 10, mezza, maratona. */
    @Transactional(readOnly = true)
    public List<PersonalRecord> running(UUID userId) {
        return activities.records(userId);
    }

    /** Il carico più alto per esercizio, calcolato dalle serie spuntate. */
    @Transactional(readOnly = true)
    public List<GymRecord> lifts(UUID userId) {
        return lifts.bestLifts(userId);
    }

    /** Quelli scritti a mano, raggruppati per area come li mostra la pagina. */
    @Transactional(readOnly = true)
    public Map<RecordArea, List<AthleteRecord>> declared(UUID userId) {
        return declared.findByUserIdOrderByAreaAscLabelAsc(userId).stream()
                .collect(Collectors.groupingBy(AthleteRecord::getArea,
                        java.util.LinkedHashMap::new, Collectors.toList()));
    }

    /**
     * Ne scrive uno a mano.
     *
     * <p>Il numero arriva come testo e <b>illeggibile vuol dire «non l'ha detto»</b>: un tempo
     * battuto {@code 42:07} e un carico battuto {@code 82,5} sono due formati diversi della stessa
     * casella, e rifiutare il modulo per uno dei due è il modo di non ricevere mai il record.
     *
     * @return vuoto quando non c'è né un nome né un numero leggibile
     */
    @Transactional
    public java.util.Optional<UUID> declare(UUID userId, String area, String label, String value,
            LocalDate achievedOn, String note) {
        if (label == null || label.isBlank()) {
            return java.util.Optional.empty();
        }
        RecordArea where = RecordArea.from(area);
        BigDecimal number = switch (where.measure()) {
            case TIME -> {
                Integer seconds = Durations.secondsFrom(value);
                yield seconds == null ? null : BigDecimal.valueOf(seconds);
            }
            case LOAD -> positive(value, 1000);
            case DISTANCE -> positive(value, 1000000);
        };
        if (number == null) {
            return java.util.Optional.empty();
        }
        AthleteRecord record = new AthleteRecord(userId, where, label.trim(), number, achievedOn,
                note == null || note.isBlank() ? null : note.trim());
        declared.save(record);
        return java.util.Optional.of(record.getId());
    }

    /** Ne toglie uno. Per id e per atleta, come ogni cosa qui dentro. */
    @Transactional
    public void forget(UUID userId, UUID recordId) {
        declared.deleteByIdAndUserId(recordId, userId);
    }

    // ------------------------------------------------------------- gli infortuni

    @Transactional(readOnly = true)
    public List<AthleteInjury> injuries(UUID userId) {
        return injuries.findByUserIdOrderByStartedOnDesc(userId, PageRequest.of(0, A_PAGE));
    }

    /** Quelli ancora aperti: è la domanda che serve al coach, ed è diversa dall'elenco. */
    @Transactional(readOnly = true)
    public List<AthleteInjury> openInjuries(UUID userId) {
        return injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(userId);
    }

    @Transactional
    public java.util.Optional<UUID> hurt(UUID userId, String name, LocalDate startedOn,
            String note) {
        if (name == null || name.isBlank() || startedOn == null) {
            return java.util.Optional.empty();
        }
        AthleteInjury injury = new AthleteInjury(userId, name.trim(), startedOn,
                note == null || note.isBlank() ? null : note.trim());
        injuries.save(injury);
        return java.util.Optional.of(injury.getId());
    }

    /**
     * Lo segna guarito, o lo riapre.
     *
     * <p>Riaprirlo deve essere possibile: una spunta messa con il pollice su un infortunio che non
     * è passato è un errore normale, e un'applicazione che non lo lascia disfare costringe a
     * cancellare e riscrivere tutto.
     */
    @Transactional
    public boolean healed(UUID userId, UUID injuryId, LocalDate when) {
        return injuries.findByIdAndUserId(injuryId, userId).map(injury -> {
            injury.resolvedOn(when);
            return true;
        }).orElse(false);
    }

    @Transactional
    public void forgetInjury(UUID userId, UUID injuryId) {
        injuries.deleteByIdAndUserId(injuryId, userId);
    }

    private static BigDecimal positive(String typed, int most) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(typed.trim().replace(',', '.'));
            return value.signum() > 0 && value.compareTo(BigDecimal.valueOf(most)) <= 0
                    ? value : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
