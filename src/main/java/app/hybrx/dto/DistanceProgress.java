package app.hybrx.dto;

import java.time.LocalDate;

/**
 * Come l'atleta è migliorato su una distanza classica: la prima volta, la migliore, l'ultima.
 *
 * <p><b>Perché esiste.</b> Il coach diceva all'atleta cose che l'atleta poteva leggere da solo sullo
 * schermo, e quando provava a valutare un risultato non aveva niente contro cui valutarlo. Riferito
 * affiancando una risposta di Gemini: <i>"correre a 4:47/km dopo soli tre mesi di allenamento a 36
 * anni dimostra che hai una predisposizione eccellente... scendere sotto i 24 minuti sui 5 km è un
 * traguardo che molti impiegano un anno o più a raggiungere"</i>.
 *
 * <p>Quella frase ha bisogno di due cose che il nostro prompt non conteneva: <b>da quanto tempo</b>
 * questa persona corre, e <b>dov'era prima</b>. Il record c'era già — {@code personalBests} accende
 * una coccarda nello storico — ma era un fatto isolato: la coccarda dice "questo è il tuo migliore" e
 * non dice di quanto è migliorato né in quanto tempo.
 *
 * <p>I secondi sono tempo totale, non in movimento, come la coccarda dello storico: due cifre sulla
 * stessa distanza devono essere confrontabili fra loro, e il passo misurato in movimento arriva da
 * un'altra colonna e non si può mescolare con queste.
 *
 * @param bucket   {@code "5k"}, {@code "10k"}, {@code "half"} o {@code "marathon"}
 * @param sport    la disciplina, perché il miglior 10 km in bici non è un record di corsa
 * @param attempts quante volte l'ha percorsa: una volta sola non è una progressione
 * @param firstOn  quando l'ha percorsa la prima volta, e in quanto
 * @param bestOn   quando ha fatto il tempo migliore, e quale
 * @param latestOn l'ultima volta, e in quanto — che può non essere la migliore
 */
public record DistanceProgress(
        String bucket, String sport, int attempts,
        LocalDate firstOn, int firstSeconds,
        LocalDate bestOn, int bestSeconds,
        LocalDate latestOn, int latestSeconds) {

    /** "24:05" — il tempo come si scrive, o "1:52:40" quando supera l'ora. */
    public static String clock(int seconds) {
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        return h > 0
                ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.ROOT, "%d:%02d", m, s);
    }

    /** Quanto è migliorato dalla prima volta, in secondi; negativo se è peggiorato. */
    public int gainSeconds() {
        return firstSeconds - bestSeconds;
    }

    /** Vero quando c'è una progressione da raccontare e non un solo tentativo. */
    public boolean isProgression() {
        return attempts >= 2 && !firstOn.equals(bestOn);
    }
}
