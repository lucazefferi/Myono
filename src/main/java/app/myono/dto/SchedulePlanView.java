package app.myono.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Un piano fatto di schede come lo mostra la sua pagina (DA-FARE §37 L2, mock 4 dell'08/10, «Il piano, in corso»): la
 * settimana di oggi su quelle del piano, quanto manca alla gara, e le sedute di questa settimana come sono davvero nel
 * calendario - fatte, saltate, spostate - con i posti rimasti fuori.
 *
 * <p>Una vista e non l'entita' ({@code LayeredArchitectureTest}); date e nomi gia' composti in Java.
 *
 * @param daysToRace i giorni che mancano alla gara, o null senza una gara (o a gara passata)
 * @param rows       le sedute della settimana mostrata, in ordine di giorno
 * @param missing    i posti della settimana tipo che in questa settimana non hanno la loro seduta
 * @param growth     di quanto e' cresciuto il carico questa settimana, o null se il piano non cresce o non e' cominciato
 * @param weeks      quante settimane ha, senza quelle in pausa; 0 per «Sempre», che non ha fine
 * @param week       la settimana del piano, da 1, senza quelle in pausa; 0 prima che cominci
 * @param openEnded  «Sempre» (L4): niente fine, niente barra
 * @param paused     in pausa (L4): «Riprendi» al posto di «Metti in pausa»
 */
public record SchedulePlanView(UUID id, String title, int weeks, int week, Long daysToRace, String startLabel,
        String endLabel, boolean open, List<Row> rows, List<Missing> missing, Growth growth, boolean openEnded,
        boolean paused) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public SchedulePlanView {
        missing = missing == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(missing));
        rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
    }

    /**
     * Il carico di questa settimana sulla prima (DA-FARE §37 L3), per la riga della carta: «+14% sul carico della prima.
     * La 4ª è di scarico».
     *
     * @param percent    quanto sopra la prima settimana, in percento intero
     * @param deload     se questa e' la settimana di scarico
     * @param nextDeload la prossima settimana di scarico, da 1
     */
    public record Growth(int percent, boolean deload, int nextDeload) {
    }

    /** Che cosa e' successo a una seduta: fatta, saltata, oggi, da fare, o passata senza essere fatta. */
    public enum State {
        DONE, SKIPPED, TODAY, TODO, MISSED;

        /** Il suffisso della chiave {@code schedulePlan.state.*}. */
        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Una seduta della settimana.
     *
     * @param day       il giorno corto, «lun»
     * @param name      il nome della scheda letto oggi, o il titolo della nota se la scheda non c'e' piu'
     * @param sportKey  il suffisso della chiave {@code sport.*}
     * @param exercises gli esercizi di una scheda di palestra, o null
     * @param delta     quanto la seduta e' sopra (o sotto) la sua scheda, nell'unita' della seduta: il «(+1)» del mock
     *                  4; null quando e' la scheda com'e'
     */
    public record Row(UUID id, String day, String icon, String name, String sportKey, BigDecimal km, Short minutes,
            Short stations, Integer exercises, State state, String delta) {
    }

    /**
     * Un posto della settimana tipo che non ha la sua seduta.
     *
     * @param busy se quel giorno aveva gia' una seduta da fare d'altro (il motivo per cui il piano l'ha saltato)
     */
    public record Missing(String day, String name, boolean busy) {
    }

    /** Quanto del piano e' passato, in percentuale intera, per la barra. */
    public int progress() {
        return weeks <= 0 ? 0 : Math.max(0, Math.min(100, Math.round(100f * week / weeks)));
    }

    public boolean started() {
        return week > 0;
    }
}
