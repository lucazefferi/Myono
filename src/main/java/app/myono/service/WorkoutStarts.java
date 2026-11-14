package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import app.myono.repository.WorkoutSessionRepository;

/**
 * Quante sedute un atleta può avviare in un giorno, e quante righe possono copiare (14/11): il controllo unico per ogni
 * strada che crea una seduta - «Esegui» ({@code WorkoutSessionService.start}) e il salvataggio di una corsa o delle
 * ripetute dal vivo ({@code LiveWorkoutService}).
 *
 * <p>Perché serve: «una seduta aperta alla volta» non ferma un giro Esegui → Termina, perché «Termina» la libera. Con una
 * scheda a blocchi ogni avvio copia fino a {@code TrainingPlan.MOST_BLOCKS} × {@code TrainingPlanBlock.MOST_SETS} =
 * mille righe, e uno script con la sessione riempiva il volume del database (500 MB, S-008) in un pomeriggio. Contato
 * dal database e non in memoria, perché un contatore in memoria riparte da zero a ogni rilascio (S-244).
 *
 * <p>I due numeri, sull'uso vero: una seduta di palestra copia 30-150 righe (sei-dieci esercizi da tre-cinque serie),
 * una di ripetute 20-60, e chi si allena due volte al giorno ne avvia due o tre, con le riprove. {@value #MOST_PER_DAY}
 * sedute e {@value #MOST_ROWS_PER_DAY} righe in 24 ore stanno lontane da tutti e due, e fermano il giro al ventesimo
 * avvio, o al terzo della scheda più grande che si può scrivere.
 */
@Component
public class WorkoutStarts {

    private static final Logger log = LoggerFactory.getLogger(WorkoutStarts.class);

    /** Sedute avviate in 24 ore scorrevoli, per atleta. */
    public static final int MOST_PER_DAY = 20;

    /** Righe copiate (esercizi e serie, blocchi e ripetute) in 24 ore scorrevoli, per atleta. */
    public static final int MOST_ROWS_PER_DAY = 3_000;

    /** La frase del rifiuto, sulla scheda da cui si è premuto «Esegui». */
    public static final String TOO_MANY = "plan.run.tooMany";

    static final Duration WINDOW = Duration.ofDays(1);

    private final WorkoutSessionRepository sessions;
    private final DiskSpace disk;

    public WorkoutStarts(WorkoutSessionRepository sessions, DiskSpace disk) {
        this.sessions = sessions;
        this.disk = disk;
    }

    /**
     * Perché questa seduta non si può avviare, o null quando si può.
     *
     * <p>Si chiama dopo il controllo «una alla volta» e con la seduta già costruita, appena prima di salvarla: un doppio
     * tocco fermato dal primo non conta, e le righe sono quelle che la seduta porta davvero.
     *
     * @param rows le righe che la seduta porta ({@code WorkoutSession.rowsCopied})
     * @return {@link #TOO_MANY}, {@link DiskSpace#FULL}, o null
     */
    public String refusal(UUID userId, int rows) {
        if (disk.almostFull()) {
            return DiskSpace.FULL;
        }
        List<Object[]> found = sessions.startedSince(userId, Instant.now().minus(WINDOW));
        Object[] today = found.isEmpty() ? new Object[] {0L, 0L} : found.getFirst();
        long started = ((Number) today[0]).longValue();
        long copied = ((Number) today[1]).longValue();
        if (started >= MOST_PER_DAY || copied + rows > MOST_ROWS_PER_DAY) {
            log.info("Workout start refused for user {}: {} started and {} rows in a day", userId, started, copied);
            return TOO_MANY;
        }
        return null;
    }
}
