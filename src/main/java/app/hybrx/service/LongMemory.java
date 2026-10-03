package app.hybrx.service;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Quanto indietro guarda il coach quando guarda lontano: sei mesi, in un posto solo.
 *
 * <p>Deciso da Luca il 03/10, dopo la domanda <i>«la memoria deve includere tutto quello che c'è a
 * +180 giorni e -180 giorni, è troppo?»</i>: riga per riga solo le due settimane intorno a oggi, e sei
 * mesi come <b>riassunto</b> - fatti che Java ricava dalle righe, non le righe. Il futuro lungo non ha
 * bisogno di un riassunto: sono le date segnate e il programma, già corti da soli.
 *
 * <p>Una costante sola perché le finestre lunghe erano scritte in quattro posti con quattro numeri -
 * le date segnate indietro (30), le correlazioni delle abitudini (84), gli infortuni guariti nel
 * ritratto (84), il peso (30) - e un numero scritto in quattro posti è un numero che un giorno
 * diverge. {@code TheLongMemoryIsSixMonthsTest} chiede che ogni finestra lunga venga da qui.
 */
public final class LongMemory {

    /** Sei mesi in giorni: le date segnate avanti e indietro, gli infortuni guariti, il peso. */
    public static final int DAYS = 180;

    /** Sei mesi in settimane intere: il volume settimanale e le correlazioni delle abitudini. */
    public static final int WEEKS = 26;

    private LongMemory() {
    }

    /**
     * Sei mesi di chilometri in una riga: ventisei numeri, dalla settimana più vecchia a quella
     * in corso. Circa cento token per dire al coach com'è andato il volume da marzo, al posto di
     * centocinquanta righe di sedute.
     *
     * @param weeklyKm i chilometri di ogni settimana, dalla più vecchia; vuoto quando non c'è niente
     */
    public static String volumeLine(List<Double> weeklyKm) {
        if (weeklyKm == null || weeklyKm.isEmpty() || weeklyKm.stream().allMatch(km -> km == 0)) {
            return "- Weekly km over the last " + WEEKS + " weeks: nothing recorded.\n";
        }
        return "- Weekly km over the last " + WEEKS + " weeks, oldest week first, this week last: "
                + weeklyKm.stream().map(km -> String.format(Locale.ROOT, "%.0f", km))
                        .collect(Collectors.joining(", "))
                + "\n";
    }
}
