package app.myono.service;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;

/**
 * Il catalogo degli esercizi, in memoria (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §4).
 *
 * <p><b>Perché esiste.</b> Fino al 04/10 il nome di un esercizio era testo libero, e lo stesso esercizio si chiamava
 * «Panca piana» in una scheda e «Bench press» in un'altra. Luca: <i>«caricare in memoria db gli esercizi»</i> da
 * free-exercise-db, importati una volta e mai più interrogati; nomi in italiano e in inglese, e una ricerca che
 * funziona <i>«a prescindere dalla lingua»</i>.
 *
 * <p><b>Da dove.</b> {@code src/main/resources/catalogo/esercizi.json}, l'unica sorgente, letta all'avvio. Il database
 * ne tiene solo gli id e i nomi ({@link ExerciseCatalogLoader}), per le chiavi esterne delle schede.
 *
 * <p><b>Non è una cache</b> nel senso di {@code CacheConfig} (un risultato ricalcolabile, con un tetto e una scadenza):
 * sono poche centinaia di righe fisse (282 dal 24/11), meno di un megabyte, che cambiano solo con un rilascio, cioè con
 * un riavvio. Nessuna query per cercare, collegare o proporre.
 *
 * <p><b>Il file si controlla qui</b>, e se è sbagliato l'applicazione non parte, come con una migrazione sbagliata: per
 * questo {@code TheExerciseCatalogTest} lo legge prima di ogni push.
 */
@Component
public final class ExerciseCatalog {

    /** Dove sta il catalogo, nel jar. */
    static final String RESOURCE = "/catalogo/esercizi.json";

    /** La forma di un id: è una chiave del database e un valore che arriva dai moduli. */
    public static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,80}");

    /**
     * La forma di un id di RepDB, la sorgente delle illustrazioni: lo strumento ne fa un indirizzo. Parole di lettere minuscole
     * e cifre unite da un trattino, senza trattini in testa, in coda o doppi. Scritta senza un gruppo ripetuto dentro una
     * ripetizione ({@code [a-z0-9]+(?:-[a-z0-9]+)*}, la forma di prima): SpotBugs la rifiutava come espressione che si può
     * far girare a lungo (REDOS), e la lunghezza ha un tetto.
     */
    static final Pattern REPDB_ID = Pattern.compile("(?!-)(?!.*--)[a-z0-9-]{1,80}(?<!-)");

    /** La lunghezza delle colonne dei nomi ({@code V138}). */
    static final int NAME_LENGTH = 120;

    /** Quanto è lunga al più una spiegazione di come si esegue: una o due frasi, la casella delle note. */
    static final int CUE_LENGTH = 300;

    /** Da quante lettere si cerca: una lettera sola trova mezzo catalogo. */
    public static final int SEARCH_FROM = 2;

    /** Il file: da dove vengono gli esercizi (sorgente, commit, licenza), e gli esercizi. */
    private record Source(Map<String, String> source, List<CatalogExercise> exercises) {
    }

    /**
     * Un esercizio con le sue chiavi già normalizzate: i nomi e i sinonimi, le parole di ricerca, e il suo posto nel
     * file, dove dentro ogni schema viene prima l'esercizio più comune.
     */
    private record Entry(CatalogExercise exercise, List<String> names, List<String> words, int order) {
    }

    /** A name or alias split into the words that carry meaning, for {@link #recognised}. */
    private record Key(CatalogExercise exercise, List<String> words, int length) {
    }

    /** The joining words of a name, Italian and English: «Curl al cavo» and «Curl cavo» are the same name. */
    private static final java.util.Set<String> JOINERS = java.util.Set.of("a", "ad", "al", "alla", "allo", "ai", "agli",
            "alle", "con", "su", "sul", "sulla", "sui", "di", "del", "della", "dei", "da", "in", "il", "lo", "la", "i",
            "gli", "le", "e", "the", "with", "on", "of", "to", "an", "at", "per");

    private final List<CatalogExercise> all;
    private final Map<String, CatalogExercise> byId;
    private final Map<String, CatalogExercise> byName;
    private final List<Entry> entries;
    private final Map<String, Entry> entryById;
    private final List<Key> keys;

    /** Il catalogo dell'applicazione, dal file nel jar. */
    @Autowired
    public ExerciseCatalog(ObjectMapper json) {
        this(read(json));
    }

    private ExerciseCatalog(List<CatalogExercise> exercises) {
        this.all = List.copyOf(exercises);
        Map<String, CatalogExercise> ids = new LinkedHashMap<>();
        Map<String, CatalogExercise> names = new HashMap<>();
        List<Entry> keys = new ArrayList<>();
        for (CatalogExercise exercise : all) {
            check(exercise);
            if (ids.put(exercise.id(), exercise) != null) {
                throw new IllegalStateException("catalogo: id doppio " + exercise.id());
            }
            List<String> own = new ArrayList<>();
            own.add(normalize(exercise.nameIt()));
            own.add(normalize(exercise.nameEn()));
            List<String> aliases = exercise.aliases().stream().map(ExerciseCatalog::normalize).toList();
            // Un esercizio ritirato non tiene per se' i suoi nomi: non si propone e non si collega piu' (named), e
            // dal 12/11 il ritirato e chi ne ha preso il posto hanno gli stessi - i 35 di casa, che hanno cambiato id.
            for (String key : exercise.retired() ? List.<String>of() : concat(own, aliases)) {
                CatalogExercise other = names.putIfAbsent(key, exercise);
                if (other != null && other != exercise) {
                    throw new IllegalStateException("catalogo: «" + key + "» porta a " + other.id() + " e a "
                            + exercise.id());
                }
            }
            keys.add(new Entry(exercise, concat(own, aliases),
                    exercise.searchWords().stream().map(ExerciseCatalog::normalize).toList(), keys.size()));
        }
        this.byId = Map.copyOf(ids);
        this.byName = Map.copyOf(names);
        this.entries = List.copyOf(keys);
        Map<String, Entry> entryOf = new HashMap<>();
        keys.forEach(entry -> entryOf.put(entry.exercise().id(), entry));
        this.entryById = Map.copyOf(entryOf);
        List<Key> meaning = new ArrayList<>();
        for (Entry entry : keys) {
            if (!entry.exercise().retired()) {
                entry.names().forEach(name -> meaning.add(new Key(entry.exercise(), meaningful(name), name.length())));
            }
        }
        this.keys = List.copyOf(meaning);
    }

    private static List<String> meaningful(String name) {
        return java.util.Arrays.stream(normalize(name).split(" "))
                .filter(word -> !word.isEmpty() && !JOINERS.contains(word))
                .toList();
    }

    /** Un catalogo da queste righe: per le prove, senza file e senza database. */
    public static ExerciseCatalog of(List<CatalogExercise> exercises) {
        return new ExerciseCatalog(exercises);
    }

    private static List<CatalogExercise> read(ObjectMapper json) {
        try (InputStream in = ExerciseCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("catalogo: manca " + RESOURCE);
            }
            // Un campo che il record non conosce è un errore, anche dove l'ObjectMapper di Spring lo ignorerebbe: un
            // nome di campo sbagliato nel file non deve diventare un valore che manca senza che niente lo dica.
            Source file = json.readerFor(Source.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(in);
            return file.exercises() == null ? List.of() : file.exercises();
        } catch (IOException unreadable) {
            throw new IllegalStateException("catalogo: " + RESOURCE + " non si legge", unreadable);
        }
    }

    /** Le regole di una riga: un id con la sua forma, due nomi, niente markup, schema e attrezzo detti. */
    private static void check(CatalogExercise exercise) {
        String id = exercise.id();
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalStateException("catalogo: id senza la forma giusta «" + id + "»");
        }
        for (String name : List.of(text(exercise.nameIt(), id), text(exercise.nameEn(), id))) {
            if (name.length() > NAME_LENGTH) {
                throw new IllegalStateException("catalogo: nome troppo lungo in " + id);
            }
        }
        for (String other : concat(exercise.aliases(), exercise.searchWords())) {
            text(other, id);
        }
        if (exercise.limb() == null) {
            throw new IllegalStateException("catalogo: gambe, braccia o neutro mancante in " + id);
        }
        if (exercise.pattern() == null || exercise.equipment() == null || exercise.level() == null) {
            throw new IllegalStateException("catalogo: schema, attrezzo o livello mancante in " + id);
        }
        // Le discipline no: il record le copia con List.copyOf, che rifiuta un null, e un nome sconosciuto lo rifiuta
        // gia' Jackson. E List.of(...).contains(null) lancia (src/main/java/CLAUDE.md).
        if (exercise.role() == null || exercise.load() == null || exercise.minPlace() == null
                || exercise.dose() == null || exercise.technique() < 1 || exercise.technique() > 3) {
            throw new IllegalStateException("catalogo: ruolo, carico, luogo, misura o tecnica sbagliati in " + id);
        }
        // I muscoli (10/10): almeno un principale, e nessuno due volte, né nella stessa lista né nelle due.
        List<CatalogExercise.Muscle> muscles = concat(exercise.primaryMuscles(), exercise.secondaryMuscles());
        if (exercise.primaryMuscles().isEmpty() || muscles.size() != java.util.Set.copyOf(muscles).size()) {
            throw new IllegalStateException("catalogo: muscoli mancanti o ripetuti in " + id);
        }
        for (String cue : List.of(text(exercise.cueIt(), id), text(exercise.cueEn(), id))) {
            if (cue.length() > CUE_LENGTH) {
                throw new IllegalStateException("catalogo: istruzioni troppo lunghe in " + id);
            }
        }
        // Il disegno (24/11): un id di RepDB e una o due pose. Sta anche sugli esercizi di free-exercise-db, e vince sulla
        // loro foto (CatalogExercise.picture).
        CatalogExercise.Illustration drawing = exercise.illustration();
        if (drawing != null && (drawing.repdb() == null || !REPDB_ID.matcher(drawing.repdb()).matches()
                || drawing.poses() < 1 || drawing.poses() > 2)) {
            throw new IllegalStateException("catalogo: illustrazione sbagliata in " + id);
        }
    }

    private static String text(String value, String id) {
        if (value == null || value.isBlank() || value.indexOf('<') >= 0 || value.indexOf('>') >= 0) {
            throw new IllegalStateException("catalogo: testo vuoto o con markup in " + id);
        }
        return value;
    }

    private static <T> List<T> concat(List<T> first, List<T> second) {
        List<T> both = new ArrayList<>(first);
        both.addAll(second);
        return both;
    }

    /**
     * Un nome come si confronta: senza accenti, in minuscolo, con gli spazi al posto di tutto quello che non è una
     * lettera o una cifra. «Panca piana  - con Bilanciere» e «panca piana con bilanciere» sono lo stesso nome. La
     * stessa funzione serve la chat e il menu a tendina, così le due ricerche non si allontanano.
     */
    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    /** Tutti gli esercizi, ritirati compresi, nell'ordine del file. */
    public List<CatalogExercise> all() {
        return all;
    }

    /** L'esercizio con questo id, anche ritirato: una scheda vecchia lo cita ancora. */
    public Optional<CatalogExercise> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    /**
     * Il nome dell'esercizio con questo id nella lingua di chi legge, o null se l'id è nullo o non c'è: il titolo di un
     * blocco che nomina un movimento (V251). Null e non un {@code Optional}, perché lo chiede una pagina, e il vuoto lì
     * è il nome di prima - il tipo del blocco.
     */
    public String nameOf(String id, String language) {
        CatalogExercise exercise = id == null ? null : byId.get(id);
        return exercise == null ? null : exercise.name(language);
    }

    /**
     * L'esercizio con questo id se ha le sue due foto, altrimenti null (26/10): la miniatura delle carte e di
     * «Sostituisci». Null e non un {@code Optional}, perché lo chiede una pagina, e il vuoto lì è l'icona del manubrio.
     */
    public CatalogExercise withPhotos(String id) {
        CatalogExercise exercise = id == null ? null : byId.get(id);
        return exercise != null && exercise.hasPhotos() ? exercise : null;
    }

    /**
     * Gambe, braccia o neutro di un esercizio della seduta (10/12): dal suo esercizio del catalogo, o dal nome quando non è
     * collegato (un esercizio scritto a mano). {@link #UNKNOWN_LIMB} quando il nome non si riconosce (Davide: «se non capiamo,
     * piuttosto che lasciarlo neutro, ci mettiamo il lato singolo selezionabile dall'utente»): la seduta offre «Lato
     * singolo». Una stringa, perché lo chiede una pagina ({@code ${exercisePhotos.limbOf(...)}}).
     */
    public String limbOf(String id, String name) {
        Optional<CatalogExercise> exercise = find(id).or(() -> recognised(name));
        return exercise.map(found -> found.limb().name()).orElse(UNKNOWN_LIMB);
    }

    /** An exercise whose name the catalogue does not recognise: neither arm nor leg is known, and the box says «Lato singolo». */
    public static final String UNKNOWN_LIMB = "UNKNOWN";

    /**
     * L'esercizio che questo nome indica senza dubbi: uno dei suoi due nomi o un suo sinonimo, nelle due lingue. Mai
     * una parola di ricerca, e mai un esercizio ritirato. «Bench press» e «panca piana» danno la panca piana con il
     * bilanciere; «panca» da solo niente, perché sta su più esercizi.
     */
    public Optional<CatalogExercise> named(String name) {
        CatalogExercise found = byName.get(normalize(name));
        return found == null || found.retired() ? Optional.empty() : Optional.of(found);
    }

    /**
     * The exercise a hand-written name most likely is, with no model (10/12, Davide: «togliamo del tutto il richiamo al
     * modello [...] se riesci a interpretarlo già va bene»). A name or alias of the catalogue whose every word starts like a
     * word of the name, the one with most words winning: «Leg extension BFR» is the leg extension, «Crunch con peso» the
     * weighted crunch. A one-word key must be the first word, but for its ending, or «Distensioni presa stretta» would be the
     * leg press and «Spinte strane» the spinning bike.
     * For the picture, the cue and the muscles; the exercise stays hand-written, and the athlete still says its group.
     */
    public Optional<CatalogExercise> recognised(String name) {
        Optional<CatalogExercise> exact = named(name);
        if (exact.isPresent()) {
            return exact;
        }
        List<String> words = meaningful(name);
        if (words.isEmpty()) {
            return Optional.empty();
        }
        Key best = null;
        for (Key key : keys) {
            if (key.words().isEmpty() || (key.words().size() == 1 && !sameWord(key.words().get(0), words.get(0)))) {
                continue;
            }
            boolean all = key.words().stream().allMatch(part -> words.stream().anyMatch(word -> alike(part, word)));
            if (all && (best == null || key.words().size() > best.words().size()
                    || (key.words().size() == best.words().size() && key.length() < best.length()))) {
                best = key;
            }
        }
        return best == null ? Optional.empty() : Optional.of(best.exercise());
    }

    /** Words that turn a clause of the athlete into a refusal: nothing in it is an exercise they want. */
    private static final java.util.Set<String> REFUSALS = java.util.Set.of("no", "non", "niente", "senza", "evita",
            "evitare", "evito", "tranne", "togli", "togliere", "odio", "mai", "not", "without", "avoid", "except", "never",
            "dont", "don");

    /** How many words a list item may have for one word alone to name an exercise: «affondi», not a sentence. */
    private static final int SHORT_ITEM = 3;

    /** The longest name looked for in the athlete's words, in words. */
    private static final int LONGEST_NAME = 4;

    /**
     * The exercises the athlete names in their own words, read by the server and not by the model (21/12: a tester wrote
     * «leg curl, adduzioni e abduzioni», and the coach left them out of {@code wanted} because of a knee report). One list
     * of ids per exercise named, in catalogue order: «leg curl» is every leg curl, and the cards have one of them. A
     * name of two words or more counts anywhere; one word alone only as an exact name in a short list item. A clause
     * with a refusal («niente squat e affondi») names nothing, and the conditioning exercises are never read: «corsa»
     * is a run on the plan, not a treadmill in the card.
     */
    public List<List<String>> namedIn(String words) {
        return namedIn(words, false);
    }

    /** The exercises in the clauses with a refusal, «niente leg extension»: what a correction must not bring back (28/12). */
    public List<List<String>> refusedIn(String words) {
        return namedIn(words, true);
    }

    private List<List<String>> namedIn(String words, boolean refused) {
        if (words == null || words.isBlank()) {
            return List.of();
        }
        List<List<String>> named = new ArrayList<>();
        for (String clause : words.split("[,;:.!?()\\n]+")) {
            List<String> plain = java.util.Arrays.asList(normalize(clause).split(" "));
            if (plain.stream().anyMatch(REFUSALS::contains) != refused) {
                continue;
            }
            for (String item : normalize(clause).split(" (?:e|ed|and|poi|oppure|o|or|piu|plus) ")) {
                named.addAll(namedInItem(meaningful(item)));
            }
        }
        return named;
    }

    private List<List<String>> namedInItem(List<String> words) {
        List<List<String>> named = new ArrayList<>();
        int at = 0;
        while (at < words.size()) {
            int matched = 0;
            for (int size = Math.min(LONGEST_NAME, words.size() - at); size >= 1 && matched == 0; size--) {
                if (size == 1 && words.size() > SHORT_ITEM) {
                    break;
                }
                List<String> phrase = words.subList(at, at + size);
                List<String> family = startingWith(phrase);
                if (!family.isEmpty()) {
                    named.add(family);
                    matched = size;
                }
            }
            at += Math.max(1, matched);
        }
        return named;
    }

    /** The ids whose name or alias starts with these words; for one word, only when it is also a whole name. */
    private List<String> startingWith(List<String> phrase) {
        boolean wholeName = phrase.size() > 1 || keys.stream().anyMatch(key -> key.words().size() == 1
                && sameWord(key.words().get(0), phrase.get(0)));
        if (!wholeName) {
            return List.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Key key : keys) {
            if (key.exercise().pattern() == CatalogExercise.Pattern.CONDITIONING || key.words().size() < phrase.size()) {
                continue;
            }
            boolean starts = true;
            for (int word = 0; word < phrase.size() && starts; word++) {
                starts = sameWord(key.words().get(word), phrase.get(word));
            }
            if (starts) {
                ids.add(key.exercise().id());
            }
        }
        return all.stream().map(CatalogExercise::id).filter(ids::contains).toList();
    }

    /**
     * The main muscle group of the exercise a hand-written name is, for its list to start on (10/12); null when the name
     * is not recognised. A string, because a page asks for it.
     */
    public String groupOf(String name) {
        return recognised(name).flatMap(found -> found.primaryMuscles().stream().findFirst()).map(Enum::name).orElse(null);
    }

    /**
     * A row neither linked nor recognised by its name (10/12, Davide, circling the list on «Crunch su panca»: a name the
     * catalogue reads is not asked about). The one that asks for its muscle group and how it is done.
     */
    public boolean isHandWritten(String id, String name) {
        return id == null && recognised(name).isEmpty();
    }

    /**
     * How the exercise of a row is done, from the catalogue: its link, or else the exercise its name is (10/12); null when
     * neither. What «Come si esegue» shows while nobody has written their own.
     */
    public String cueOf(String id, String name, String language) {
        return find(id).or(() -> recognised(name)).map(found -> found.cue(language)).orElse(null);
    }

    /**
     * The same word but for its ending: «crunch» and «crunches», «abduzioni» and «abduzione». Stricter than {@link #alike},
     * for a key of one word alone: «spinte» is not «spinning».
     */
    static boolean sameWord(String one, String other) {
        int shorter = Math.min(one.length(), other.length());
        int common = 0;
        while (common < shorter && one.charAt(common) == other.charAt(common)) {
            common++;
        }
        return shorter >= 3 && common >= shorter - 1 && Math.abs(one.length() - other.length()) <= 2;
    }

    /** {@link #withPhotos(String)} for a row that may be hand-written: its link, or else the exercise its name is. */
    public CatalogExercise withPhotos(String id, String name) {
        CatalogExercise linked = withPhotos(id);
        if (linked != null || id != null) {
            return linked;
        }
        return recognised(name).filter(CatalogExercise::hasPhotos).orElse(null);
    }

    /**
     * Gli esercizi che queste parole vogliono dire, per intero: quello che nominano, se sono un nome o un sinonimo;
     * altrimenti quelli che le portano fra le parole di ricerca («panca»: le panche, «squat»: gli squat). Mai un
     * ritirato. È la domanda della chat - «il record di panca» - e non quella del menu a tendina, che cerca anche per
     * inizio di parola ({@link #search}).
     */
    public List<CatalogExercise> meaning(String words) {
        Optional<CatalogExercise> one = named(words);
        if (one.isPresent()) {
            return List.of(one.get());
        }
        String wanted = normalize(words);
        if (wanted.isEmpty()) {
            return List.of();
        }
        return entries.stream()
                .filter(entry -> !entry.exercise().retired() && entry.words().contains(wanted))
                .map(Entry::exercise)
                .toList();
    }

    /** I nomi e i sinonimi di un esercizio, nelle due lingue, normalizzati: quelli che lo collegano. */
    public List<String> namesOf(CatalogExercise exercise) {
        Entry entry = entryById.get(exercise.id());
        return entry == null ? List.of() : entry.names();
    }

    /** Le parole di ricerca di un esercizio, normalizzate: suggeriscono, non collegano. */
    public List<String> wordsOf(CatalogExercise exercise) {
        Entry entry = entryById.get(exercise.id());
        return entry == null ? List.of() : entry.words();
    }

    /**
     * Gli esercizi che questa domanda può voler dire, i più probabili prima, in tutte e due le lingue qualunque sia
     * quella dell'atleta (Luca, 04/10: <i>«la ricerca deve funzionare a prescindere dalla lingua»</i>): «bench» trova la
     * panca piana, «pan» anche. Prima un nome uguale, poi un nome che comincia così, poi ogni parola della domanda
     * all'inizio di una parola del nome; i nomi e i sinonimi contano più delle parole di ricerca, e a pari merito viene
     * prima l'esercizio che il file mette prima, cioè il più comune del suo schema («bench» è la panca, non i dip alla
     * panca).
     *
     * <p>Il menu a tendina esegue la stessa regola nel browser ({@code app.js}), sulle chiavi che gli dà
     * {@code ExerciseCatalogController}: questa è la regola di riferimento, che lo script copia
     * ({@code ANameFieldOffersTheCatalogueTest}), e la prova che ogni esercizio si trova con i suoi due nomi.
     */
    public List<CatalogExercise> search(String query, int limit) {
        String wanted = normalize(query);
        if (wanted.length() < SEARCH_FROM || limit <= 0) {
            return List.of();
        }
        String[] words = wanted.split(" ");
        Map<Entry, Integer> scores = new HashMap<>();
        for (Entry entry : entries) {
            if (entry.exercise().retired()) {
                continue;
            }
            int best = Math.max(score(entry.names(), wanted, words, 2), score(entry.words(), wanted, words, 1));
            if (best > 0) {
                scores.put(entry, best);
            }
        }
        return scores.entrySet().stream()
                .sorted(Comparator.<Map.Entry<Entry, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparingInt(found -> found.getKey().order()))
                .limit(limit)
                .map(found -> found.getKey().exercise())
                .toList();
    }

    /**
     * Due parole che cominciano allo stesso modo: «pan» e «panca», «panche» e «panca», «trazioni» e «trazione». Le
     * prime quattro lettere, o tre quando la più corta ne ha tre. La regola dei simili della chat
     * ({@code ExerciseLookup}).
     */
    static boolean alike(String one, String other) {
        int shorter = Math.min(one.length(), other.length());
        if (shorter < 3) {
            return false;
        }
        int common = 0;
        while (common < shorter && one.charAt(common) == other.charAt(common)) {
            common++;
        }
        return common >= Math.min(4, shorter);
    }

    /** Quanto una lista di chiavi risponde alla domanda: 0 niente, di più se è uguale o comincia così. */
    private static int score(List<String> keys, String wanted, String[] words, int weight) {
        int best = 0;
        for (String key : keys) {
            if (key.equals(wanted)) {
                best = Math.max(best, 100 + weight);
            } else if (key.startsWith(wanted)) {
                best = Math.max(best, 50 + weight);
            } else if (everyWordStartsAWord(key, words)) {
                best = Math.max(best, 20 + weight);
            }
        }
        return best;
    }

    private static boolean everyWordStartsAWord(String key, String[] words) {
        String[] keyWords = key.split(" ");
        for (String word : words) {
            boolean found = false;
            for (String keyWord : keyWords) {
                if (keyWord.startsWith(word)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }
}
