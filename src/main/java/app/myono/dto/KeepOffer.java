package app.myono.dto;

import java.util.List;
import java.util.UUID;

import app.myono.model.WorkoutExerciseLog.SetFigures;

/**
 * Il foglio «Fine allenamento» (14/11): quello che una seduta di palestra può diventare, chiesto a «Termina» (Luca: <i>«metto
 * una funzione per salvare la scheda con un nome diverso in modo che l'originale rimanga e ne crei una copia con gli esercizi
 * che hai aggiunto»</i>). C'è per due sedute: una «Palestra libera», senza scheda ({@link #free}), e una seduta di una scheda
 * in cui oggi si sono aggiunti o sostituiti esercizi ({@link #added}, {@link #replaced}). Una seduta di una scheda non
 * cambiata non ne ha, e «Termina» la chiude come sempre.
 *
 * @param free         la seduta non ha una scheda: «Vuoi tenerla come scheda?»
 * @param planName     il nome della seduta: «Palestra libera», o quello della scheda («Hai cambiato «Giorno 1»»)
 * @param exercises    gli esercizi di oggi come entrerebbero in una scheda nuova, nell'ordine della seduta
 * @param added        i nomi degli esercizi aggiunti oggi a una scheda; vuoto su una seduta libera
 * @param replaced     gli esercizi fatti al posto di quelli della scheda; vuoto su una seduta libera
 * @param proposedName il nome proposto nel campo, e quello che vale se l'atleta lo svuota
 */
public record KeepOffer(boolean free, String planName, List<Kept> exercises, List<String> added,
        List<Replaced> replaced, String proposedName) {

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public KeepOffer {
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        added = added == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(added));
        replaced = replaced == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(replaced));
    }

    /**
     * Un esercizio di oggi come entra in una scheda: il nome, il collegamento al catalogo, e le serie - le spuntate, o tutte
     * quelle scritte se non se n'è spuntata nessuna (con il coach accanto si scrive e non sempre si spunta).
     *
     * @param exerciseLogId la riga della seduta: una seduta libera che diventa la scheda la collega alla sua voce
     */
    public record Kept(UUID exerciseLogId, String name, String catalogId, List<SetFigures> sets) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Kept {
            sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
        }
    }

    /** Un esercizio fatto oggi ({@code now}) al posto di quello della scheda ({@code was}). */
    public record Replaced(String now, String was) {
    }

    /** Quante serie entrerebbero nella scheda nuova: le «6 serie» della frase. */
    public int sets() {
        return exercises.stream().mapToInt(kept -> kept.sets().size()).sum();
    }

    /** Gli esercizi di oggi in una frase, «Panca piana e Crunch»: {@code and} è la congiunzione della pagina, «e». */
    public String exerciseNames(String and) {
        return listed(exercises.stream().map(Kept::name).toList(), and);
    }

    /** Gli esercizi aggiunti in una frase, «Crunch e Plank». */
    public String addedNames(String and) {
        return listed(added, and);
    }

    /**
     * Le sostituzioni in una frase, «Panca inclinata al posto di Panca piana»: {@code pattern} è la frase della pagina con
     * {@code {0}} per l'esercizio di oggi e {@code {1}} per quello della scheda, letta senza argomenti.
     */
    public String replacedNames(String pattern, String and) {
        return listed(replaced.stream().map(one -> pattern.replace("{0}", one.now()).replace("{1}", one.was())).toList(),
                and);
    }

    /** «A», «A e B», «A, B e C». */
    static String listed(List<String> items, String and) {
        if (items.isEmpty()) {
            return "";
        }
        if (items.size() == 1) {
            return items.get(0);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " " + and.strip() + " " + items.get(items.size() - 1);
    }
}
