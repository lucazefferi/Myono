package app.hybrx.dto;

import java.util.HashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Quale foto prende una carta, fra quelle della sua disciplina, in una pagina.
 *
 * <p><b>Perche'</b> (Luca, 03/10, con due foto nuove della corsa: <i>«rendi randomica la foto nella card, così che non
 * appaia sempre la stessa»</i>). La corsa, l'OCR e Hyrox hanno tre foto; le altre discipline una. Ogni pagina parte
 * da una foto a caso, e le carte della stessa disciplina nella stessa pagina - la gara di domani e la corsa di lunedi' -
 * prendono le successive, quindi non la stessa due volte finche' ce ne sono. A caso sul server, e non nello script: la foto e' giusta dal primo
 * istante, senza un cambio sotto gli occhi.
 *
 * <p>Il numero va sulla carta come {@code data-variant}; il foglio di stile ha un file per numero. La prima foto e' quella
 * senza numero, cosi' una disciplina con una foto sola non cambia niente.
 */
public final class PhotoDeck {

    /** Quante foto ha ogni disciplina oltre la prima, dal foglio di stile ({@code data-variant} 2, 3...). */
    private static final Map<String, Integer> HOW_MANY = Map.of("run", 3, "ocr", 3, "hyrox", 3);

    private final Map<String, Integer> next = new HashMap<>();
    private final RandomGenerator random;

    public PhotoDeck(RandomGenerator random) {
        this.random = random;
    }

    /**
     * Una foto a caso della disciplina, senza toccare l'ordine del mazzo: per le carte dei giorni che non si vedono
     * all'apertura (la pagina disegna tutti i ventuno giorni della finestra). Avanzando il mazzo anche su quelle, la carta
     * della gara e la corsa del giorno aperto finivano sulla stessa foto (provato sulla home, 03/10).
     */
    public String any(String photo) {
        Integer count = photo == null ? null : HOW_MANY.get(photo);
        if (count == null || count < 2) {
            return null;
        }
        int at = random.nextInt(count);
        return at == 0 ? null : String.valueOf(at + 1);
    }

    /**
     * Il numero della foto per la prossima carta di questa disciplina, o null per la prima foto (o una disciplina con una
     * foto sola, o nessuna foto).
     */
    public String next(String photo) {
        Integer count = photo == null ? null : HOW_MANY.get(photo);
        if (count == null || count < 2) {
            return null;
        }
        int at = next.computeIfAbsent(photo, key -> random.nextInt(count));
        next.put(photo, (at + 1) % count);
        return at == 0 ? null : String.valueOf(at + 1);
    }
}
