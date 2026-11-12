package app.myono.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.RaceResultForm;
import app.myono.dto.ResultView;
import app.myono.model.AthleteResult;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.AthleteResultRepository;

/**
 * Registra com'è andata una gara o un test, e rilegge lo storico.
 *
 * <p><b>Un rifiuto non scrive niente</b> (27/09, taglio 8, D7). Fino ad allora qui c'era la regola
 * opposta, «ogni numero arriva come testo e illeggibile vuol dire non l'ha detto»: un ragionamento
 * scritto in questo javadoc per non perdere un risultato la sera di una gara. Perdeva invece quello che
 * c'era, in silenzio: il servizio riscrive ogni colonna, e una frequenza «300» o dei km «21.1.1»
 * diventavano {@code NULL} sopra al valore salvato, «5.0» nelle ore trasformava 1:47 in 0:47:00. Adesso
 * vale la regola del resto dell'applicazione ({@code src/main/resources/CLAUDE.md}): la forma di ogni
 * campo sta in {@link RaceResultForm}, la pagina la chiede con un {@code pattern} - dal telefono il
 * rifiuto del server non arriva quasi mai - e un modulo che non la rispetta torna com'era scritto, con
 * la frase, e niente scritto.
 */
@Service
public class AthleteResultService {

    /** Com'è finito un salvataggio del risultato: tre esiti, e ognuno ha la sua risposta sulla pagina. */
    public enum Outcome {
        /** Scritto. */
        WRITTEN,
        /** Un campo scritto non ha la sua forma: niente scritto, e il modulo torna com'era. */
        UNREADABLE,
        /**
         * La gara non c'è: tolta in un'altra scheda, non dell'atleta, o una data che un risultato non
         * lo chiede. La stessa risposta per tutti e tre, perché «non è tua» e «non esiste» detti in
         * due modi direbbero a chi prova quale dei due (come {@code AthleteEventController.remove}).
         */
        NOT_FOUND
    }

    private final AthleteResultRepository results;
    private final AthleteEventRepository events;
    private final DashboardService dashboard;

    /** Il test del nuoto: i 400 m, poi i 200 (03/11, la velocità critica). */
    static final java.math.BigDecimal SWIM_TEST_METRES = java.math.BigDecimal.valueOf(400);

    public AthleteResultService(AthleteResultRepository results, AthleteEventRepository events,
            DashboardService dashboard) {
        this.results = results;
        this.events = events;
        this.dashboard = dashboard;
    }

    /**
     * Scrive il risultato di una data segnata, o corregge quello che c'è già.
     *
     * <p><b>Prima la forma, poi la gara, poi la riga.</b> Un modulo illeggibile non tocca niente; una
     * gara che non c'è nemmeno.
     *
     * <p><b>Sicuro da premere due volte</b>, anche nello stesso istante: la riga si crea con
     * {@link AthleteResultRepository#claim}, che la seconda richiesta aspetta e salta, e poi si rilegge
     * e si scrive. Era «c'è già? se no la creo», e il secondo di due tocchi urtava il {@code UNIQUE}
     * della colonna: una pagina d'errore sopra al salvataggio riuscito del primo (D10).
     */
    @Transactional
    public Outcome record(UUID userId, UUID eventId, RaceResultForm typed) {
        return record(userId, eventId, typed, app.myono.dto.TestResultForm.NONE);
    }

    /**
     * Con i campi di un test (03/11): il secondo tempo del nuoto e le alzate del test di forza, solo su un test. Il test del
     * nuoto è sui 400 m: senza una distanza scritta, la distanza è quella.
     */
    @Transactional
    public Outcome record(UUID userId, UUID eventId, RaceResultForm typed, app.myono.dto.TestResultForm test) {
        if (!typed.readable() || !test.readable()) {
            return Outcome.UNREADABLE;
        }
        var event = events.findByIdAndUserId(eventId, userId)
                .filter(found -> found.getKind().canHaveAResult());
        if (event.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        results.claim(UUID.randomUUID(), userId, eventId, event.get().getEventOn(),
                event.get().getSport() == null ? null : event.get().getSport().name());
        AthleteResult result = results.findByEventIdAndUserId(eventId, userId).orElseThrow();
        boolean isTest = event.get().getKind() == app.myono.model.EventKind.TEST;
        boolean swimTest = isTest && event.get().getSport() == app.myono.model.SportType.SWIMMING;
        result.record(typed.durationSeconds(),
                swimTest && typed.distanceMetres() == null ? SWIM_TEST_METRES : typed.distanceMetres(),
                typed.averageHeartRate(), typed.elevationMetres(), typed.cleanNote());
        if (isTest) {
            result.recordTest(test.secondTime(), test.squat(), test.squatTimes(), test.bench(), test.benchTimes(),
                    test.deadlift(), test.deadliftTimes());
        }
        results.save(result);
        // Il coach legge lo storico: una gara appena registrata cambia quello che ha da dire, quindi
        // la sua lettura va rifatta.
        dashboard.invalidate(userId);
        return Outcome.WRITTEN;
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
}
