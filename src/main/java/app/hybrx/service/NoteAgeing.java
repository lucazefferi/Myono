package app.hybrx.service;

/**
 * Quando una nota ha abbastanza anni da meritare una domanda invece di un'altra deviazione.
 *
 * <p>Riportato guardando la home: <i>"non ha più chiesto se sono guarito dalla lussazione. Non può
 * rimanere mesi bloccato su un infortunio ma deve valutare tempistiche e indagare autonomamente se
 * l'infortunio è guarito"</i>. E aveva ragione due volte: la spalla non veniva più nominata come
 * domanda, solo come vincolo, e il vincolo continuava a togliere allenamento mesi dopo.
 *
 * <p><b>Le soglie non sono nuove.</b> La chat le ha già, nella regola 2c del prompt del coach: da 56
 * giorni si chiede se una nota su un infortunio vale ancora, a 84 la si deve chiedere prima di
 * lasciarle limitare l'allenamento. Quello che mancava era che le schede della dashboard - dove
 * l'atleta legge il coach ogni giorno, senza aprire la chat - non sapevano niente di tutto questo:
 * il loro blocco delle note diceva che una nota non ha una data di fine e che <em>"solo l'atleta
 * può saperlo"</em>, che è vero e non porta da nessuna parte. Constatare di non sapere e non
 * chiedere è il modo in cui un vincolo diventa perpetuo.
 *
 * <p>Il conto sta qui, in Java, e non nel prompt, per la ragione di sempre in questo progetto: un
 * numero che il modello deve ricavare è un numero che sbaglia. Al modello arriva un contrassegno,
 * non due date da sottrarre.
 *
 * <p><b>L'età non è una diagnosi.</b> Non autorizza a dire che qualcosa è guarito, non toglie una
 * nota e non concede il permesso di allenarsi: apre una domanda, e la risposta la dà solo l'atleta.
 */
final class NoteAgeing {

    /**
     * Da qui in poi vale la pena chiedere se una nota vale ancora.
     *
     * <p>Otto settimane: abbastanza perché la maggior parte dei fastidi da carico si sia risolta o
     * abbia cambiato natura, poco abbastanza da non aver ancora fatto danni. Lo stesso numero che la
     * regola 2c dice alla chat, e {@code CoachAsksAboutOldNotesTest} tiene i due in accordo.
     */
    static final int WORTH_ASKING_DAYS = 56;

    /**
     * Da qui in poi la domanda viene prima di qualunque uso della nota.
     *
     * <p>Dodici settimane. Oltre questo limite una nota che toglie allenamento senza che nessuno
     * abbia più chiesto niente non sta proteggendo l'atleta: lo sta allenando meno sulla base di una
     * cosa che potrebbe non esistere da mesi.
     */
    static final int MUST_ASK_DAYS = 84;

    private NoteAgeing() {
    }

    /**
     * Il contrassegno da scrivere accanto a una nota, o una stringa vuota quando è ancora fresca.
     *
     * @param sinceWritten giorni da quando è stata scritta
     * @param sinceTouched giorni da quando è stata modificata l'ultima volta - una nota corretta di
     *     recente è stata riguardata di recente, e non va rimessa in discussione per l'età della
     *     prima stesura
     */
    static String marker(long sinceWritten, long sinceTouched) {
        long unverified = Math.min(sinceWritten, sinceTouched);
        if (unverified >= MUST_ASK_DAYS) {
            return " [NOT CHECKED FOR " + unverified + " DAYS - ASK WHETHER IT STILL HOLDS BEFORE"
                    + " LETTING IT LIMIT ANYTHING]";
        }
        if (unverified >= WORTH_ASKING_DAYS) {
            return " [NOT CHECKED FOR " + unverified + " DAYS - WORTH ASKING WHETHER IT STILL HOLDS]";
        }
        return "";
    }

    /** Se questa nota va rimessa in discussione, a una delle due soglie. */
    static boolean needsChecking(long sinceWritten, long sinceTouched) {
        return Math.min(sinceWritten, sinceTouched) >= WORTH_ASKING_DAYS;
    }
}
