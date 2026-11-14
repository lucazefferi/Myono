package app.myono.repository;

import java.time.Instant;

/**
 * Una chiamata al modello come la legge il secchio dell'atleta ({@code AllowanceBucket}): quando, di che corsia, e quanti
 * token. Le righe delle ultime ventiquattro ore in una lettura sola, per tutte le corsie e per la barra «Uso di oggi».
 *
 * @param tokens entrata più uscita, o null quando la chiamata non li ha ancora scritti (in volo, o fallita): il tetto la
 *               conta alla stima della sua corsia ({@code AiBudgetGuard.estimateOf}, 14/11)
 */
public record AiCallMoment(Instant at, String feature, Long tokens) {

    /**
     * Una delle domande dell'atleta: la riga senza corsia. Ogni corsia - embedding, consigli, foto, letture delle note,
     * lavoro notturno, controlli - è un prefisso che finisce con i due punti, e {@code AiBudgetGuard.recordCall} rifiuta i
     * due punti altrove: «senza due punti» è esattamente «una delle domande», e una corsia nuova non finisce fra loro per
     * una dimenticanza (scan S-113).
     */
    public boolean isQuestion() {
        return feature != null && feature.indexOf(':') < 0;
    }

    /** Di una corsia, dal suo prefisso ({@code advice:}, {@code photo:}…) o dal nome intero. */
    public boolean isOf(String laneOrFeature) {
        return feature != null && feature.startsWith(laneOrFeature);
    }

}
