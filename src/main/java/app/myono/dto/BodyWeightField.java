package app.myono.dto;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Il peso del corpo come si scrive in un campo: la pesata di {@code /weight} e il peso target degli
 * obiettivi. La forma è una, per la pagina e per il server.
 *
 * <p><b>Il difetto da cui nasce (26/09, taglio 6).</b> I due campi erano {@code type="number"}, e
 * Chromium in italiano perde la virgola scritta con la tastiera: «62,5» diventava 625 (il browser
 * fermava con «Il valore deve essere ≤ 400», senza dire che era la virgola) e «7,5» diventava 75, un peso
 * valido, salvato. Il campo mostrava «62.00». E il server faceva il contrario: la virgola la legge
 * ({@link Decimals#parse}, registrato per ogni modulo), ma «abc» sulla pesata era una pagina «Non
 * trovato» (404), e sugli obiettivi un 400; e accettava «٦٢», «6.25e1» e «+62», che il campo non
 * lascia partire.
 *
 * <p>Ora il campo è di testo, con {@code inputmode="decimal"} e questa forma come {@code pattern}, e il
 * server controlla la stessa forma <b>prima</b> di leggere il numero, come fa il carico di una serie
 * ({@link SetFields#weightKg}): quello che il campo ferma, il server rifiuta con una frase sua. La
 * scala (da 25 a 400 kg per una pesata, la soglia di sicurezza per un obiettivo) resta dove stava, nei
 * servizi: qui c'è solo la forma.
 */
public final class BodyWeightField {

    /**
     * Da una a tre cifre, poi la virgola o il punto e al più due decimali (la colonna è
     * {@code NUMERIC(5,2)}). Senza ancore, perché il browser legge il {@code pattern} come il valore
     * intero; il server lo legge intero anche lui. {@code [0-9]} e non {@code \d}: solo cifre ASCII, e
     * l'attributo si legge uguale nella pagina e qui.
     */
    public static final String PATTERN = "[0-9]{1,3}([.,][0-9]{1,2})?";

    private static final Pattern SHAPE = Pattern.compile(PATTERN);

    private BodyWeightField() {
    }

    /**
     * Il peso scritto, o null quando non ha la forma di un peso: vuoto, una parola, un segno, un
     * esponente, cifre che non sono ASCII, più di due decimali, più lungo del campo.
     */
    public static BigDecimal parse(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        String text = typed.strip();
        if (text.length() > TextLimits.BODY_WEIGHT || !SHAPE.matcher(text).matches()) {
            return null;
        }
        try {
            return Decimals.parse(text);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** Qualcosa è stato scritto, e non è un peso che questo server legge. Il vuoto non lo è. */
    public static boolean unreadable(String typed) {
        return typed != null && !typed.isBlank() && parse(typed) == null;
    }

    /**
     * Il peso come lo si legge, per il {@code value} del campo: «62,5» in italiano e «62.5» in
     * inglese, «62» e non «62,00». La regola del carico ({@code SetDescription.kg}), così chi salva
     * senza toccare niente rimanda lo stesso numero, e il server lo legge.
     */
    public static String forInput(BigDecimal kg, Locale locale) {
        return SetDescription.kg(kg, locale == null ? Locale.ITALIAN : locale);
    }

    /**
     * Quello che è stato scritto, per il flash di un rifiuto: al più un carattere oltre il campo, così
     * un rifiuto resta un rifiuto e la sessione non si porta dietro quello che una richiesta scritta a
     * mano ci ha messo (la regola di S-201, come {@code EffectiveTimeForm.forTheFlash}).
     */
    public static String forTheFlash(String typed) {
        if (typed == null) {
            return null;
        }
        return typed.length() > TextLimits.BODY_WEIGHT + 1
                ? typed.substring(0, TextLimits.BODY_WEIGHT + 1) : typed;
    }
}
