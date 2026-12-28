package app.myono.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.ExerciseKey;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.repository.TrainingPlanExerciseRepository;

/**
 * Il collegamento di un nome scritto a un esercizio del catalogo: una regola, un posto (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §7.3).
 *
 * <p><b>Perché in un posto solo.</b> Un esercizio si scrive da molte strade - la scheda nuova, le carte della scheda,
 * il tracker, la foto di una scheda, Myono, «Memorizza per prossime sedute» - e un collegamento deciso in
 * ognuna a modo suo sarebbe una regola per strada, che si allontanano. Le strade chiamano qui.
 *
 * <p><b>La regola.</b> Un id mandato dal modulo (scelto dalla lista) vale solo se è un esercizio del catalogo, non
 * ritirato, e il nome è uno dei suoi due: «Panca piana stretta» dopo aver scelto «Panca piana» è un altro esercizio.
 * Altrimenti l'id si butta e si prova il nome: un nome o un sinonimo univoco del catalogo collega, una parola di
 * ricerca no («panca» sta su più esercizi). Un testo che il catalogo non riconosce resta com'è scritto, un esercizio
 * a sé (Luca, 04/10: <i>«viene trattato come esercizio a sé»</i>); uno che riconosce, nome o sinonimo con qualunque
 * maiuscola, si salva con il <b>nome standard</b> del catalogo nella lingua dell'atleta (Luca, 05/10: <i>«se metto
 * panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>, {@link #standardName}). Non c'è un
 * collegamento a mano: lo decide il nome, e l'atleta non lo vede (Luca, 05/10).
 *
 * <p><b>Un id sbagliato non rifiuta mai il salvataggio</b> e non si scrive nel registro: lo manda anche una pagina
 * aperta prima di un rilascio, ed è un valore che arriva dal browser, come tutti gli altri.
 */
@Component
public class CatalogLink {

    /** Un collegamento: l'esercizio del catalogo e chi l'ha fatto, o {@link #NONE}. */
    public record Link(String catalogId, CatalogLinkedBy by) {

        /** Un nome libero, un esercizio a sé. */
        public static final Link NONE = new Link(null, null);
    }

    /** Un nome suo, fuori dal catalogo, con la chiave del catalogo ({@link ExerciseCatalog#normalize}). */
    public record OwnName(String name, String key) {
    }

    /**
     * Quanti nomi suoi il menu riceve al piu': una difesa contro una storia enorme, non la finestra. I piu' recenti,
     * che sono quelli che si riscrivono.
     */
    static final int MOST_OWN = 300;

    private final ExerciseCatalog catalog;
    private final AthleteLanguage languages;
    private final TrainingPlanExerciseRepository exercises;

    public CatalogLink(ExerciseCatalog catalog, AthleteLanguage languages,
            TrainingPlanExerciseRepository exercises) {
        this.catalog = catalog;
        this.languages = languages;
        this.exercises = exercises;
    }

    /**
     * L'id dell'esercizio che questo nome indica senza dubbi - uno dei suoi due nomi o un sinonimo, nelle due lingue - o
     * vuoto: il blocco di una scheda che nomina un movimento (V251). Un esercizio ritirato ha lasciato i suoi nomi a chi
     * ne ha preso il posto ({@link ExerciseCatalog#named}): un blocco che lo nominava, risalvato, passa a quello.
     */
    public java.util.Optional<String> idNamed(String name) {
        return catalog.named(name).map(app.myono.dto.CatalogExercise::id);
    }

    /** Il nome inglese dell'esercizio con questo id, o null: come il coach legge il movimento di un blocco (V251). */
    public String englishName(String catalogId) {
        return catalog.nameOf(catalogId, "en");
    }

    /**
     * I nomi degli esercizi dell'atleta che il catalogo non ha, per il menu a tendina dopo quelli del catalogo (09/10,
     * Luca: «se scrivo Pip anche se nel catalogo standard non c'è nessun esercizio deve comparire il nome pescato dal
     * catalogo custom dello user»): dalle sue schede e dai suoi allenamenti, anche quelli mai tenuti in una scheda. Suoi
     * soltanto, nella query; una volta per esercizio come lo conta il trend («Pippo» e «pippo » sono uno), il piu'
     * recente per primo.
     */
    public List<OwnName> ownNames(UUID userId) {
        // Uno per esercizio come lo ritrova il trend (ExerciseKey: senza maiuscole e spazi ai bordi), non per chiave di
        // ricerca: «Pippo-bulgaro» e «Pippo bulgaro» sono due storici, e il menu li mostra tutti e due.
        Map<String, String> byExercise = new LinkedHashMap<>();
        for (String name : exercises.ownNames(userId, TrainingPlanService.NEW_EXERCISE_NAME, MOST_OWN)) {
            if (!ExerciseCatalog.normalize(name).isEmpty()) {
                byExercise.putIfAbsent(ExerciseKey.nameKey(name), name);
            }
        }
        return byExercise.values().stream().map(name -> new OwnName(name, ExerciseCatalog.normalize(name))).toList();
    }

    /**
     * Il nome con cui si salva un nome appena scritto: quello del catalogo, nella lingua dell'atleta, quando il
     * collegamento viene dal catalogo - scelto dalla lista, o un suo nome o sinonimo scritto a mano; quello scritto
     * quando è libero, un esercizio a sé.
     *
     * <p>Luca, 05/10: <i>«se metto panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>. Due modi di
     * scrivere lo stesso esercizio erano due righe che si leggevano diverse nella scheda e nei record.
     */
    public String standardName(String written, Link link, UUID userId) {
        if (link.catalogId() == null) {
            return written;
        }
        return catalog.find(link.catalogId()).map(exercise -> exercise.name(languages.of(userId).tag()))
                .orElse(written);
    }

    /**
     * Il collegamento di un nome appena scritto, con l'id che il modulo ha mandato, o null.
     *
     * @param name   il nome com'è stato salvato
     * @param sentId l'id scelto dalla lista, o null quando non c'è (senza script, o una strada che non ha la lista)
     */
    public Link of(String name, String sentId) {
        CatalogExercise chosen = valid(sentId).orElse(null);
        if (chosen != null && isOneOfItsNames(chosen, name)) {
            return new Link(chosen.id(), CatalogLinkedBy.CHOICE);
        }
        return byName(name);
    }

    /**
     * L'esercizio di un id arrivato da un modulo, se è uno che si può scegliere: la forma giusta, nel catalogo, non
     * ritirato. Un id che non lo è non vale, e non è un errore: una pagina aperta prima di un rilascio lo manda.
     */
    public java.util.Optional<CatalogExercise> valid(String id) {
        return id == null || !ExerciseCatalog.ID.matcher(id).matches() ? java.util.Optional.empty()
                : catalog.find(id).filter(exercise -> !exercise.retired());
    }

    /** Il collegamento di un nome che nessuno ha scelto da una lista: la foto di una scheda, Myono. */
    public Link byName(String name) {
        return catalog.named(name).map(exercise -> new Link(exercise.id(), CatalogLinkedBy.ALIAS)).orElse(Link.NONE);
    }

    /**
     * Il collegamento di un esercizio della scheda dopo un salvataggio: lo decide il nome, e solo lui (Luca, 05/10:
     * <i>«se lo user seleziona un nome dal menu a tendina o scrive un nome identico deve essere collegato
     * automaticamente, se invece scrive un nome che non esiste deve essere trattato come un esercizio a sé»</i>). Un
     * nome riscritto, anche solo nelle maiuscole, che il catalogo riconosce prende il nome standard
     * ({@link #standardName}): <i>«in modifica deve poter cambiare nome con le stesse regole del menù a tendina
     * ovviamente allineando tutto al nome selezionato»</i>. Il nome lasciato com'era non si tocca, nemmeno se è
     * nell'altra lingua: i nomi restano nella lingua in cui nascono.
     *
     * @param nameBefore il nome prima del salvataggio
     */
    public void follow(TrainingPlanExercise exercise, String nameBefore, String sentId, UUID userId) {
        Link link = of(exercise.getName(), sentId);
        exercise.linkToCatalog(link.catalogId(), link.by());
        if (!exercise.getName().equals(nameBefore)) {
            exercise.standardize(standardName(exercise.getName(), link, userId));
        }
    }

    /** Lo stesso per un esercizio aggiunto in palestra, che tiene l'id e non chi l'ha scritto. */
    public void follow(WorkoutExerciseLog exercise, String nameBefore, String sentId, UUID userId) {
        Link link = of(exercise.getExerciseName(), sentId);
        exercise.linkToCatalog(link.catalogId());
        if (!exercise.getExerciseName().equals(nameBefore)) {
            exercise.rename(standardName(exercise.getExerciseName(), link, userId));
        }
    }

    /**
     * What a freshly written exercise loads, when Java knows it without asking anyone: the catalogue's entry for a linked one,
     * the table of common names for a free one. Empty leaves it to {@link ExerciseReader}, after the save.
     */
    java.util.Optional<ExerciseTable.Reading> readingOf(String name, Link link) {
        return link.catalogId() == null ? ExerciseTable.read(name) : catalog.find(link.catalogId()).map(ExerciseTable::read);
    }

    private static boolean isOneOfItsNames(CatalogExercise exercise, String name) {
        String written = ExerciseCatalog.normalize(name);
        return written.equals(ExerciseCatalog.normalize(exercise.nameIt()))
                || written.equals(ExerciseCatalog.normalize(exercise.nameEn()));
    }
}
