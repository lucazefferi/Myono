package app.myono.dto;

import app.myono.model.CyclePhase;

import java.time.LocalDate;

/**
 * Una settimana del blocco di preparazione, con il numero che la colloca nel viaggio.
 *
 * <p><i>"Il riquadro «Programma settimanale» deve mostrare in che punto del viaggio si trova
 * l'atleta. Aggiungi un'etichetta sopra i giorni della settimana (es. «Settimana 4 di 12: Accumulo
 * Volume»)."</i>
 *
 * <p>Porta con se' il totale e non solo il numero, e il lunedi' e la domenica e non solo il numero:
 * sono i quattro dati che viaggiano sempre insieme, e quasi ogni difetto in quest'area e' stato una
 * settimana contata in un punto e un intervallo di date calcolato in un altro.
 *
 * <p>{@code deload} e' un aggettivo e non una quinta fase, ed e' una scelta: una settimana di
 * scarico dentro l'accumulo <em>e'</em> accumulo — e' il modo in cui l'accumulo si digerisce, non
 * una pausa dal blocco. Trattarla come una fase a se' renderebbe impossibile dire "sei nella terza
 * delle sei settimane di costruzione", che e' la frase che l'atleta vuole leggere.
 */
public record CycleWeek(
        int number,
        int total,
        CyclePhase phase,
        boolean deload,
        LocalDate monday,
        LocalDate sunday) {

    /**
     * La parola da stampare per questa settimana, come suffisso di chiave nel bundle.
     *
     * <p>Lo scarico vince sulla fase. "Settimana 6 di 12 · Scarico" dice all'atleta la cosa che gli
     * cambia la giornata; "Settimana 6 di 12 · Accumulo volume" nella settimana in cui il volume
     * <em>scende</em> e' un'etichetta che mente, ed e' peggio di nessuna etichetta.
     *
     * <p>Una chiave e non una frase: la parola sta nel bundle, in due lingue, e il template la
     * risolve. Comporla qui vorrebbe dire scrivere italiano dentro un record.
     */
    public String phaseKey() {
        return deload ? "deload" : phase.messageSuffix();
    }

    /** Quante settimane mancano al traguardo, questa compresa: 1 e' la settimana della gara. */
    public int weeksToGo() {
        return total - number + 1;
    }

    /** La settimana in cui si corre. */
    public boolean isRaceWeek() {
        return number == total;
    }

    public boolean contains(LocalDate day) {
        return !day.isBefore(monday) && !day.isAfter(sunday);
    }
}
