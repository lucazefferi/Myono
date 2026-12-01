package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * Cosa un piano fa nei giorni che hanno già altri allenamenti (30/11, V264), con il valore che lo dice in un modulo:
 * sotto la proposta e sull'interruttore della pagina del piano.
 */
public enum BesideChoice {
    /** Li salta, come fino al 30/11 («Saltale»). */
    OFF("false", false, false),
    /** Accanto, e due dure insieme dove non c'è un altro modo («Mettile lo stesso», «Mettile»): le dice la pagina. */
    ON("true", true, true),
    /** Accanto, ma una dura accanto a una dura d'altri salta («Non metterle»). */
    WITHOUT_HARD("senza-dure", true, false);

    private final String value;
    private final boolean beside;
    private final boolean hardOk;

    BesideChoice(String value, boolean beside, boolean hardOk) {
        this.value = value;
        this.beside = beside;
        this.hardOk = hardOk;
    }

    /**
     * La scelta che dice una richiesta già fatta (01/12): per riportarla nel modulo quando l'atleta torna indietro dalla
     * proposta con «No, cambio qualcosa», o la proposta rifatta la perderebbe.
     */
    public static BesideChoice of(boolean beside, boolean hardOk) {
        return !beside ? OFF : hardOk ? ON : WITHOUT_HARD;
    }

    /** Il valore del modulo: un altro non è una scelta. */
    public static Optional<BesideChoice> of(String value) {
        return Arrays.stream(values()).filter(one -> one.value.equals(value)).findFirst();
    }

    public String value() {
        return value;
    }

    public boolean beside() {
        return beside;
    }

    public boolean hardOk() {
        return hardOk;
    }
}
