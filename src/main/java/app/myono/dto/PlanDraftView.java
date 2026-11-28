package app.myono.dto;

import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

import java.util.List;

/**
 * Quello che la creazione guidata ha già in mano quando disegna il nome e gli esercizi.
 *
 * <p><b>Perché esiste.</b> Quei due passi si disegnano due volte: vuoti, quando l'atleta ha scelto
 * di scrivere la scheda da sé, e <b>pieni</b>, quando ha chiesto a Myono di proporgliela. Sono lo
 * stesso markup — stesso accordione, stessi comandi, stessi nomi dei campi — e due copie sarebbero
 * due schermate che fra un mese si somigliano soltanto. Con un ripiego vuoto al posto del null il
 * template non ha nessun ramo: cicla su quello che riceve, e quando non c'è niente riceve un
 * esercizio con una serie, che è esattamente come nasceva prima.
 *
 * <p>Le righe sono {@link ScannedExercise} e {@link ScannedSet}, cioè la stessa forma che esce da
 * una scheda fotografata e dal coach che progetta le schede ({@code GymDesigner}). Un terzo tipo per dire le stesse tre cose
 * sarebbe il tipo che il giorno in cui le serie cambiano resta indietro.
 */
public record PlanDraftView(String name, String summary, List<ScannedExercise> exercises) {

    public PlanDraftView {
        name = name == null ? "" : name;
        exercises = exercises == null || exercises.isEmpty()
                ? blankExercises()
                : List.copyOf(exercises);
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
    }

    /** Come nasceva la creazione guidata prima che Myono potesse riempirla: un esercizio, una serie. */
    public static PlanDraftView blank() {
        return new PlanDraftView("", null, blankExercises());
    }

    private static List<ScannedExercise> blankExercises() {
        return List.of(new ScannedExercise("", List.of(new ScannedSet(null, null, null)), null));
    }

    /** Vero quando c'è una proposta dentro, e non il modulo vuoto. */
    public boolean isProposed() {
        return !name.isBlank();
    }

    /** Vero quando Myono ha anche spiegato la scheda: la risposta può non averlo fatto. */
    public boolean hasSummary() {
        return summary != null && !summary.isBlank();
    }
}
