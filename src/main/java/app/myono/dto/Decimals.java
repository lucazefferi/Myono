package app.myono.dto;

import java.math.BigDecimal;

/**
 * L'unico modo in cui un numero decimale scritto da qualcuno - un atleta, un modulo, il modello -
 * diventa un {@link BigDecimal}.
 *
 * <p><b>S-022.</b> {@code "1e-64000000"} sono dodici caratteri, e {@code new BigDecimal} li legge in
 * un attimo: il costo arriva dopo, al primo {@code setScale} o confronto, che deve spostare la virgola
 * di sessantaquattro milioni di posti. Misurati 46 secondi e 418 MB per una richiesta sola, e con un
 * esponente più lungo il processo finisce la memoria. Il controllo quindi sta <b>prima</b> di
 * qualunque conto, e guarda la forma del numero, non il suo valore: più di dodici cifre significative,
 * o la virgola spostata di più di sei posti, non è un peso, una distanza o un carico di nessuno.
 *
 * <p>Sei posti bastano a tutto quello che l'applicazione conta (chili al grammo, chilometri al
 * metro); dodici cifre a qualunque valore vero. {@code AHugeExponentCostsNothingTest.everyDecimalGoesThroughOneDoor} rifiuta un
 * {@code new BigDecimal(testo)} scritto altrove.
 */
public final class Decimals {

    /** Cifre significative, al massimo. */
    static final int MOST_DIGITS = 12;
    /** Di quanti posti si può spostare la virgola, in un senso o nell'altro. */
    static final int MOST_SCALE = 6;
    /** Caratteri, al massimo: un numero più lungo non si legge nemmeno. */
    static final int MOST_CHARACTERS = 32;

    private Decimals() {
    }

    /** Se questo numero ha una forma su cui fare conti costa poco. Null è ragionevole. */
    public static boolean reasonable(BigDecimal value) {
        return value == null || (value.precision() <= MOST_DIGITS
                && Math.abs(value.scale()) <= MOST_SCALE);
    }

    /**
     * Il numero scritto, con la virgola italiana o il punto.
     *
     * @throws NumberFormatException quando non è un numero, o non ha una forma ragionevole: lo stesso
     *     errore di {@code new BigDecimal}, così chi lo chiamava non cambia
     */
    public static BigDecimal parse(String typed) {
        if (typed == null) {
            throw new NumberFormatException("empty");
        }
        String text = typed.strip().replace(',', '.');
        if (text.isEmpty() || text.length() > MOST_CHARACTERS) {
            throw new NumberFormatException("not a number");
        }
        BigDecimal value = new BigDecimal(text);
        if (!reasonable(value)) {
            throw new NumberFormatException("not a reasonable number");
        }
        return value;
    }
}
