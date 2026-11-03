package app.hybrx.dto;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import app.hybrx.model.Sex;

/**
 * Quale foto prende una carta, fra quelle della sua disciplina, in una pagina.
 *
 * <p><b>Perche'</b> (Luca, 03/10, con due foto nuove della corsa: <i>«rendi randomica la foto nella card, così che non
 * appaia sempre la stessa»</i>). La corsa, il nuoto e il trekking hanno tre foto, Hyrox quattro, l'OCR cinque, CrossFit
 * sette, il trail due, la palestra due (dal 03/11: <i>«Nel caso in cui in programma ci siano due palestre consecutive,
 * sostituisci l'immagine della seconda»</i>); le altre discipline una. Le carte della stessa disciplina nella stessa pagina - la gara di domani
 * e la corsa di lunedi' - prendono le successive, quindi non la stessa due volte finche' ce ne sono. Scelta sul server,
 * e non nello script: la foto e' giusta dal primo istante, senza un cambio sotto gli occhi.
 *
 * <p><b>Cambia ogni giorno, non a ogni apertura</b> (Luca, stesso giorno: <i>«La rotazione casuale delle card va a ogni
 * giorno non a ogni apertura della home»</i>). Il punto di partenza e' il giorno dell'atleta piu' uno scarto suo per
 * disciplina: per tutta la giornata la home mostra le stesse foto, il giorno dopo passa alla successiva, e due atleti non
 * vedono la stessa nello stesso giorno. Una rotazione e non un sorteggio, cosi' la stessa foto non torna due giorni di
 * fila.
 *
 * <p><b>E guarda il sesso dell'atleta</b> (Luca, 03/10): un'atleta vede le foto con una donna quando la disciplina ne ha,
 * un atleta quelle con un uomo ({@link #WITH_A_WOMAN}). Senza il sesso nel profilo, tutte.
 *
 * <p>Il numero va sulla carta come {@code data-variant}; il foglio di stile ha un file per numero. La prima foto e' quella
 * senza numero, cosi' una disciplina con una foto sola non cambia niente.
 */
public final class PhotoDeck {

    /** Quante foto ha ogni disciplina, dal foglio di stile: la prima senza numero, le altre {@code data-variant} 2, 3... */
    private static final Map<String, Integer> HOW_MANY =
            Map.of("run", 3, "ocr", 5, "hyrox", 4, "trek", 3, "trail", 2, "swim", 3, "crossfit", 7, "gym", 2);

    /**
     * Le foto con una donna, per disciplina, con il loro numero (1 la prima). Luca, 03/10: <i>«in base al sesso dell'utente
     * deve mostrare foto di donne anziché di uomo quando disponibile»</i>. Chi aggiunge una foto con una donna la scrive qui.
     */
    private static final Map<String, Set<Integer>> WITH_A_WOMAN = Map.of("crossfit", Set.of(6), "hyrox", Set.of(3));

    private final Map<String, Integer> next = new HashMap<>();
    private final UUID athlete;
    private final long day;
    private final Sex sex;

    /** Il mazzo di un atleta per un giorno: il giorno e' quello dell'atleta ({@code AthleteNow}), non quello del server. */
    public PhotoDeck(UUID athlete, LocalDate day) {
        this(athlete, day, null);
    }

    /**
     * Lo stesso, per il sesso dell'atleta: un'atleta vede le foto con una donna della disciplina quando ce ne sono, un
     * atleta quelle con un uomo; senza un sesso nel profilo, o senza foto del suo, tutte.
     */
    public PhotoDeck(UUID athlete, LocalDate day, Sex sex) {
        this.athlete = athlete;
        this.day = day.toEpochDay();
        this.sex = sex;
    }

    /**
     * La foto del giorno per la disciplina, senza toccare l'ordine del mazzo: per le carte dei giorni che non si vedono
     * all'apertura (la pagina disegna tutti i ventuno giorni della finestra). Avanzando il mazzo anche su quelle, la carta
     * della gara e la corsa del giorno aperto finivano sulla stessa foto (provato sulla home, 03/10).
     */
    public String any(String photo) {
        List<Integer> pool = poolOf(photo);
        return pool == null ? null : variant(pool.get(start(photo, pool.size())));
    }

    /**
     * Il numero della foto per la prossima carta di questa disciplina, o null per la prima foto (o una disciplina con una
     * foto sola, o nessuna foto).
     */
    public String next(String photo) {
        List<Integer> pool = poolOf(photo);
        if (pool == null) {
            return null;
        }
        int at = next.computeIfAbsent(photo, key -> start(key, pool.size()));
        next.put(photo, (at + 1) % pool.size());
        return variant(pool.get(at));
    }

    /** Le foto fra cui scegliere, per numero; null quando non c'e' niente da scegliere. */
    private List<Integer> poolOf(String photo) {
        Integer count = photo == null ? null : HOW_MANY.get(photo);
        if (count == null) {
            return null;
        }
        Set<Integer> women = WITH_A_WOMAN.getOrDefault(photo, Set.of());
        List<Integer> all = IntStream.rangeClosed(1, count).boxed().toList();
        List<Integer> pool = all;
        if (sex == Sex.FEMALE && !women.isEmpty()) {
            pool = all.stream().filter(women::contains).toList();
        } else if (sex == Sex.MALE) {
            List<Integer> men = all.stream().filter(n -> !women.contains(n)).toList();
            pool = men.isEmpty() ? all : men;
        }
        return pool.size() < 2 && pool.get(0) == 1 ? null : pool;
    }

    private int start(String photo, int count) {
        return (int) Math.floorMod(day + Objects.hash(athlete, photo), (long) count);
    }

    private static String variant(int number) {
        return number == 1 ? null : String.valueOf(number);
    }
}
