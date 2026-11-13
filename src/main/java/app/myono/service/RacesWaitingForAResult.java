package app.myono.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteNow;
import app.myono.dto.DayPlan;
import app.myono.dto.ResultPrompt;
import app.myono.model.EventKind;
import app.myono.repository.AthleteResultRepository;

/**
 * Le gare e i test che sono finiti e aspettano che l'atleta dica com'è andata.
 *
 * <p>Chiesto così: <i>«Dopo fine durata avviso in homepage che chiede di registrare risultato»</i>.
 *
 * <p><b>Una classe sua e non un metodo privato della home.</b> È la regola scritta in
 * {@code CLAUDE.md} dopo che le date segnate sono vissute dentro a {@code DashboardCommentService}
 * per mesi: le cinque caselle della dashboard le avevano e la chat no, ed è così che la chat si è
 * messa a offrire di aggiungere una gara che era già in calendario. Questa risposta servirà al
 * coach quanto alla home — <i>«hai corso la mezza domenica, non mi hai detto come è andata»</i> — e
 * quel giorno deve essere una chiamata, non un copia-incolla.
 */
@Service
public class RacesWaitingForAResult {

    /**
     * Per quanti giorni si chiede, dopo che è finita.
     *
     * <p><b>La finestra si chiude, ed è il punto.</b> Un avviso che resta lì per sempre diventa
     * arredamento: dopo il terzo invito nessuno lo legge più, e la home ha perso una riga per
     * sempre. Tre giorni sono il tempo in cui uno si ricorda ancora il proprio tempo senza andare a
     * cercarlo; dopo, la gara resta nello storico senza un tempo, che è la verità.
     */
    public static final int DAYS_TO_ASK = 3;

    private final AthleteResultRepository results;
    private final RaceRuns runs;
    private final app.myono.repository.PlannedSessionRepository sessions;

    public RacesWaitingForAResult(AthleteResultRepository results, RaceRuns runs,
            app.myono.repository.PlannedSessionRepository sessions) {
        this.results = results;
        this.runs = runs;
        this.sessions = sessions;
    }

    /**
     * Quelle finite e ancora senza risposta, la più recente per prima.
     *
     * <p>Prende il momento e non la data, ed è la trappola che questo progetto ha già pagato: un
     * blocco che riceve una data non sa l'ora, e qui l'ora è tutto. La stessa gara, alle nove del
     * mattino del giorno in cui si corre, non va chiesta; alle nove di sera sì.
     *
     * <p>Il giorno lo filtra il database — è quello che l'indice sa fare — e l'orario lo decide
     * qui, su al massimo quattro righe. Nessuna query per riga.
     *
     * <p>Senza i test annullati con la loro seduta (13/11): detto «non fatto», non c'è un risultato da chiedere. Le sedute si
     * leggono una volta, e solo se fra quelli da chiedere c'è un test.
     */
    @Transactional(readOnly = true)
    public List<ResultPrompt> waitingFor(UUID userId, AthleteNow now) {
        LocalDateTime moment = now.moment().toLocalDateTime();
        List<app.myono.model.AthleteEvent> found = results.finishedWithoutAResult(userId,
                now.today().minusDays(DAYS_TO_ASK), now.today());
        // Un test si chiede anche prima della sua fine, quando è arrivato il suo allenamento (03/11).
        java.util.Set<UUID> alreadyRun = runs.testsAlreadyRun(userId, found.stream()
                .map(event -> app.myono.dto.AthleteEventView.of(event, now.today())).toList(), moment);
        List<ResultPrompt> waiting = found.stream()
                .filter(event -> {
                    LocalDateTime ended = event.endsAt();
                    return alreadyRun.contains(event.getId()) || (ended != null && !ended.isAfter(moment));
                })
                .map(event -> ResultPrompt.of(event, now.today()))
                .toList();
        // Un test annullato con la sua seduta non ha un risultato da chiedere (13/11, Luca: «se utente inserisce di non
        // averlo fatto sparisce la card dei risultati»). Annullato con la regola della Home e del coach (DayPlan.calledOff),
        // e solo senza il suo allenamento: arrivato quello, il test c'è stato. Una lettura delle sedute, e solo con un test.
        List<ResultPrompt> tests = waiting.stream()
                .filter(one -> one.isTest() && one.eventOn() != null && !alreadyRun.contains(one.eventId())).toList();
        if (tests.isEmpty()) {
            return waiting;
        }
        LocalDate from = tests.stream().map(ResultPrompt::eventOn).min(java.util.Comparator.naturalOrder()).orElseThrow();
        LocalDate to = tests.stream().map(ResultPrompt::eventOn).max(java.util.Comparator.naturalOrder()).orElseThrow();
        List<app.myono.model.PlannedSession> ofTheDays = sessions.between(userId, from, to);
        java.util.Set<UUID> off = tests.stream().filter(test -> calledOff(test, ofTheDays)).map(ResultPrompt::eventId)
                .collect(java.util.stream.Collectors.toSet());
        return off.isEmpty() ? waiting : waiting.stream().filter(one -> !off.contains(one.eventId())).toList();
    }

    /** Se il test è annullato con la sua seduta: la regola di {@link DayPlan#calledOff}, sulle sedute del suo giorno. */
    static boolean calledOff(ResultPrompt test, List<app.myono.model.PlannedSession> sessions) {
        List<app.myono.model.PlannedSession> ofTheDay = sessions.stream()
                .filter(one -> test.eventOn().equals(one.getPlannedOn())).toList();
        return DayPlan.calledOff(test.sport(), ofTheDay, app.myono.model.PlannedSession::getSport,
                one -> one.getStatus() == app.myono.model.PlannedStatus.SKIPPED,
                one -> one.getStatus() == app.myono.model.PlannedStatus.PLANNED);
    }

    /**
     * I test di oggi ancora senza risultato, finiti o no (06/11): la sera il coach chiede di quelli senza la loro attività,
     * prima che il giorno finisca (Davide: «oggi era previsto un test, registra o importa l'attività se l'hai fatta»). Una
     * query, e solo la sera.
     */
    @Transactional(readOnly = true)
    public List<ResultPrompt> todaysTests(UUID userId, AthleteNow now) {
        return results.finishedWithoutAResult(userId, now.today(), now.today()).stream()
                .filter(event -> event.getKind() == EventKind.TEST && now.today().equals(event.getEventOn()))
                .map(event -> ResultPrompt.of(event, now.today())).toList();
    }

    /**
     * I test senza risultato da {@code from} ai prossimi sei giorni (10/11): fra loro il coach cerca quelli annullati con la
     * loro seduta, per chiedere perché ({@code CoachNudges.calledOff}). Una query.
     */
    @Transactional(readOnly = true)
    public List<ResultPrompt> testsAround(UUID userId, AthleteNow now, LocalDate from) {
        return results.finishedWithoutAResult(userId, from, now.today().plusDays(6)).stream()
                .filter(event -> event.getKind() == EventKind.TEST)
                .map(event -> ResultPrompt.of(event, now.today())).toList();
    }

    /**
     * Dei test finiti e senza risultato, quelli con l'allenamento della loro disciplina nel loro giorno (06/11, Davide: «i
     * test vanno trattati come allenamenti, se non entra nessun allenamento di stessa disciplina deve contare come non
     * fatto»): con la stessa regola che apre il foglio del risultato ({@link RaceRuns#forRaces}). Il coach chiede il
     * risultato di quelli, e di un test senza chiede perché è saltato ({@code CoachNudges}). Due query, e solo con un test.
     */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> testsWithTheirWorkout(UUID userId, AthleteNow now) {
        List<app.myono.dto.AthleteEventView> tests = results.finishedWithoutAResult(userId,
                now.today().minusDays(DAYS_TO_ASK), now.today()).stream()
                .filter(event -> event.getKind() == EventKind.TEST)
                .map(event -> app.myono.dto.AthleteEventView.of(event, now.today())).toList();
        if (tests.isEmpty()) {
            return java.util.Set.of();
        }
        return runs.forRaces(userId, tests).entrySet().stream().filter(run -> run.getValue().linked() != null)
                .map(java.util.Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
    }
}
