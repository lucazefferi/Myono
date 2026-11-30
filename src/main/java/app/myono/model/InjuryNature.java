package app.myono.model;

/**
 * Che cosa è un infortunio, per quanto limita gli allenamenti (30/11, DA-FARE §115 C). Luca: <i>«gli infortuni avevamo già
 * stabilito che era nel merito della natura: un'operazione al crociato anteriore almeno 90 giorni, fratture semplici 30,
 * strappi muscolari 15, questioni neurologiche o altro dobbiamo essere molto prudenti»</i>, poi <i>«tendinopatia 20, menisco
 * operato 60»</i> e il neurologico a 90. Gli altri numeri li ha proposti Claude e Luca li ha accettati; Davide li rilegge.
 *
 * <p>Dopo i giorni della sua natura, contati dal giorno dell'infortunio (o dall'ultimo dolore nuovo nella sua zona), un
 * infortunio smette di limitare la scheda e diventa «da allenare con attenzione», e il coach chiede se è guarito. La natura la
 * legge il modello una volta dal nome e dalla nota ({@code InjuryCadenceReader}), da questo elenco chiuso; finché non è letta,
 * vale la più prudente. Il nome di ogni voce è anche il valore del CHECK di V266.
 */
public enum InjuryNature {
    CONTRACTURE(7),
    MILD_SPRAIN(14),
    MUSCLE_TEAR(15),
    TENDINOPATHY(20),
    SEVERE_SPRAIN(30),
    SIMPLE_FRACTURE(30),
    DISLOCATION(45),
    MENISCUS_SURGERY(60),
    COMPLEX_FRACTURE(60),
    OTHER_SURGERY(60),
    ACL_SURGERY(90),
    NEUROLOGICAL_OR_OTHER(90);

    private final int days;

    InjuryNature(int days) {
        this.days = days;
    }

    /** Per quanti giorni dal suo inizio limita la scheda e le sedute. */
    public int days() {
        return days;
    }

    /** La natura dal nome che scrive il modello, o null per uno che non c'è. */
    public static InjuryNature of(String name) {
        if (name == null) {
            return null;
        }
        try {
            return valueOf(name.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
