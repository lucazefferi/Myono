package app.myono.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import app.myono.model.Sex;

/**
 * Quale foto prende una carta, fra quelle della sua disciplina, in una pagina.
 *
 * <p><b>Perche'</b> (Luca, 03/10, con due foto nuove della corsa: <i>«rendi randomica la foto nella card, così che non
 * appaia sempre la stessa»</i>). La corsa quattro, il nuoto e il trekking tre, Hyrox quattro, l'OCR cinque, CrossFit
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
 * <p><b>In un ordine mescolato, e ogni carta della pagina pesca</b> (Luca, 03/11: <i>«Randomicamente deve mostrare
 * un'immagine, poi un'altra, mai due volte le stesse immagini consecutivamente»</i>). L'ordine delle foto di una disciplina e'
 * mescolato per atleta, non 1, 2, 3; e anche le carte dei giorni sotto la settimana prendono la successiva - fino al 03/11
 * prendevano tutte la foto del giorno, e due corse in due giorni aperti uno dopo l'altro erano la stessa. Con due foto (la
 * palestra) le carte si alternano.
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
            Map.of("run", 4, "ocr", 5, "hyrox", 4, "trek", 3, "trail", 2, "swim", 3, "crossfit", 7, "gym", 2);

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
        if (pool.size() < 2 && pool.get(0) == 1) {
            return null;
        }
        // Mescolate una volta per atleta e disciplina, sempre nello stesso modo: il giorno sposta il punto di partenza di uno
        // in quest'ordine, quindi la prima carta di domani non e' mai quella di oggi.
        List<Integer> shuffled = new ArrayList<>(pool);
        // Un generatore per mescolare, non per un segreto: lo stesso seme dà lo stesso ordine (13/11, SpotBugs PREDICTABLE_RANDOM
        // segnava java.util.Random come un numero che si indovina, ed è proprio quello che qui si vuole).
        Collections.shuffle(shuffled, new SplittableRandom(Objects.hash(athlete, photo)));
        return shuffled;
    }

    private int start(String photo, int count) {
        return (int) Math.floorMod(day + Objects.hash(athlete, photo), (long) count);
    }

    private static String variant(int number) {
        return number == 1 ? null : String.valueOf(number);
    }
}
