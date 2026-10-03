package app.hybrx.dto;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Quale foto prende una carta, fra quelle della sua disciplina, in una pagina.
 *
 * <p><b>Perche'</b> (Luca, 03/10, con due foto nuove della corsa: <i>«rendi randomica la foto nella card, così che non
 * appaia sempre la stessa»</i>). La corsa, il nuoto e CrossFit hanno tre foto, Hyrox quattro, l'OCR sei, il trail due; le
 * altre discipline una. Le carte della stessa disciplina nella stessa pagina - la gara di domani e la corsa di lunedi' -
 * prendono le successive, quindi non la stessa due volte finche' ce ne sono. Scelta sul server, e non nello script: la foto e' giusta dal primo istante, senza un
 * cambio sotto gli occhi.
 *
 * <p><b>Cambia ogni giorno, non a ogni apertura</b> (Luca, stesso giorno: <i>«La rotazione casuale delle card va a ogni
 * giorno non a ogni apertura della home»</i>). Il punto di partenza e' il giorno dell'atleta piu' uno scarto suo per
 * disciplina: per tutta la giornata la home mostra le stesse foto, il giorno dopo passa alla successiva, e due atleti non
 * vedono la stessa nello stesso giorno. Una rotazione e non un sorteggio, cosi' la stessa foto non torna due giorni di
 * fila.
 *
 * <p>Il numero va sulla carta come {@code data-variant}; il foglio di stile ha un file per numero. La prima foto e' quella
 * senza numero, cosi' una disciplina con una foto sola non cambia niente.
 */
public final class PhotoDeck {

    /** Quante foto ha ogni disciplina oltre la prima, dal foglio di stile ({@code data-variant} 2, 3...). */
    private static final Map<String, Integer> HOW_MANY = Map.of("run", 3, "ocr", 6, "hyrox", 4, "trek", 3, "trail", 2, "swim", 3, "crossfit", 3);

    private final Map<String, Integer> next = new HashMap<>();
    private final UUID athlete;
    private final long day;

    /** Il mazzo di un atleta per un giorno: il giorno e' quello dell'atleta ({@code AthleteNow}), non quello del server. */
    public PhotoDeck(UUID athlete, LocalDate day) {
        this.athlete = athlete;
        this.day = day.toEpochDay();
    }

    /**
     * La foto del giorno per la disciplina, senza toccare l'ordine del mazzo: per le carte dei giorni che non si vedono
     * all'apertura (la pagina disegna tutti i ventuno giorni della finestra). Avanzando il mazzo anche su quelle, la carta
     * della gara e la corsa del giorno aperto finivano sulla stessa foto (provato sulla home, 03/10).
     */
    public String any(String photo) {
        Integer count = countOf(photo);
        return count == null ? null : variant(start(photo, count));
    }

    /**
     * Il numero della foto per la prossima carta di questa disciplina, o null per la prima foto (o una disciplina con una
     * foto sola, o nessuna foto).
     */
    public String next(String photo) {
        Integer count = countOf(photo);
        if (count == null) {
            return null;
        }
        int at = next.computeIfAbsent(photo, key -> start(key, count));
        next.put(photo, (at + 1) % count);
        return variant(at);
    }

    private static Integer countOf(String photo) {
        Integer count = photo == null ? null : HOW_MANY.get(photo);
        return count == null || count < 2 ? null : count;
    }

    private int start(String photo, int count) {
        return (int) Math.floorMod(day + Objects.hash(athlete, photo), (long) count);
    }

    private static String variant(int at) {
        return at == 0 ? null : String.valueOf(at + 1);
    }
}
