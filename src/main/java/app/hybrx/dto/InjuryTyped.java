package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un infortunio respinto, come l'atleta l'aveva scritto, e il foglio da cui era partito.
 *
 * <p>Nasce il 27/09 (taglio 8, D5 e D6). Un infortunio nuovo respinto - un nome di soli spazi, che il
 * campo {@code required} lascia partire - tornava sulla pagina senza una parola; con dieci aperti la
 * frase stava in cima alla pagina, il foglio chiuso e i campi vuoti. E «Segna risolto» con un giorno
 * prima dell'inizio non diceva niente. Adesso il foglio si riapre con la frase dentro e quello che si
 * era scritto, tagliato alla misura dei campi ({@code TextLimits}): il flash sta nella sessione.
 *
 * <p>Serializzabile perché viaggia nel flash.
 *
 * @param injury l'infortunio del foglio, o null per il foglio d'aggiunta
 * @param error  la chiave della frase
 * @param name   il nome scritto (solo il foglio d'aggiunta)
 * @param day    il giorno scritto: l'inizio nel foglio d'aggiunta, la guarigione in quello di una riga
 * @param note   la nota scritta (solo il foglio d'aggiunta)
 */
public record InjuryTyped(UUID injury, String error, String name, LocalDate day, String note)
        implements java.io.Serializable {

    /** Un foglio d'aggiunta respinto, con quello che si era scritto tagliato alla misura dei campi. */
    public static InjuryTyped added(String error, String name, LocalDate startedOn, String note) {
        return new InjuryTyped(null, error, cut(name, TextLimits.INJURY_NAME), startedOn,
                cut(note, TextLimits.INJURY_NOTE));
    }

    /** Il foglio di un infortunio respinto, con il giorno di guarigione scritto. */
    public static InjuryTyped ofRow(UUID injury, String error, LocalDate resolvedOn) {
        return new InjuryTyped(injury, error, null, resolvedOn, null);
    }

    /** Vero per il foglio di questo infortunio. */
    public boolean isFor(UUID row) {
        return injury != null && injury.equals(row);
    }

    /** Vero per il foglio d'aggiunta. */
    public boolean isForTheNewOne() {
        return injury == null;
    }

    private static String cut(String typed, int most) {
        return typed == null || typed.length() <= most ? typed : typed.substring(0, most);
    }
}
