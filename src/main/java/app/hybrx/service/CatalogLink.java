package app.hybrx.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.WorkoutExerciseLog;

/**
 * Il collegamento di un nome scritto a un esercizio del catalogo: una regola, un posto (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §7.3).
 *
 * <p><b>Perché in un posto solo.</b> Un esercizio si scrive da molte strade - la scheda nuova, il foglio «Modifica
 * scheda», il tracker, la foto di una scheda, Hybrx, «Memorizza per prossime sedute» - e un collegamento deciso in
 * ognuna a modo suo sarebbe una regola per strada, che si allontanano. Le strade chiamano qui.
 *
 * <p><b>La regola.</b> Un id mandato dal modulo (scelto dalla lista) vale solo se è un esercizio del catalogo, non
 * ritirato, e il nome è uno dei suoi due: «Panca piana stretta» dopo aver scelto «Panca piana» è un altro esercizio.
 * Altrimenti l'id si butta e si prova il nome: un nome o un sinonimo univoco del catalogo collega, una parola di
 * ricerca no («panca» sta su più esercizi). Un testo che il catalogo non riconosce resta com'è scritto, un esercizio
 * a sé (Luca, 04/10: <i>«viene trattato come esercizio a sé»</i>); uno che riconosce, nome o sinonimo con qualunque
 * maiuscola, si salva con il <b>nome standard</b> del catalogo nella lingua dell'atleta (Luca, 05/10: <i>«se metto
 * panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>, {@link #standardName}). Il nome che l'atleta
 * collega da sé con «Collega» resta il suo.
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

    private final ExerciseCatalog catalog;
    private final AthleteLanguage languages;

    public CatalogLink(ExerciseCatalog catalog, AthleteLanguage languages) {
        this.catalog = catalog;
        this.languages = languages;
    }

    /**
     * Il nome con cui si salva un nome appena scritto: quello del catalogo, nella lingua dell'atleta, quando il
     * collegamento viene dal catalogo - scelto dalla lista, o un suo nome o sinonimo scritto a mano; quello scritto
     * quando è libero o quando l'ha collegato l'atleta con «Collega», che tiene il nome suo.
     *
     * <p>Luca, 05/10: <i>«se metto panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>. Due modi di
     * scrivere lo stesso esercizio erano due righe che si leggevano diverse nella scheda e nei record.
     */
    public String standardName(String written, Link link, UUID userId) {
        if (link.catalogId() == null || link.by() == CatalogLinkedBy.ATHLETE) {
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

    /**
     * «collegato a: Panca piana con bilanciere» sotto un esercizio della scheda (05/10, lotto 5): il nome dell'esercizio
     * del catalogo nella lingua della pagina, quando l'esercizio ne porta un altro - «Panca personal». Quando porta uno
     * dei suoi due nomi non c'è niente da dire: è lui.
     */
    public java.util.Optional<String> shownAs(String name, String catalogId, String language) {
        return catalog.find(catalogId)
                .filter(exercise -> !isOneOfItsNames(exercise, name))
                .map(exercise -> exercise.name(language));
    }

    /** Gli esercizi a cui un nome libero potrebbe collegarsi, i più vicini prima ({@link ExerciseCatalog#nearest}). */
    public List<CatalogExercise> nearest(String name, int limit) {
        return catalog.nearest(name, limit);
    }

    /** Il collegamento di un nome che nessuno ha scelto da una lista: la foto di una scheda, Hybrx. */
    public Link byName(String name) {
        return catalog.named(name).map(exercise -> new Link(exercise.id(), CatalogLinkedBy.ALIAS)).orElse(Link.NONE);
    }

    /**
     * Il collegamento di un esercizio della scheda dopo un salvataggio, che segue il nome. Con il nome di prima e
     * senza una scelta nuova dalla lista resta com'era: un salvataggio che non tocca il nome non tocca nemmeno il
     * collegamento. Il nome di prima si confronta come lo legge il catalogo ({@link ExerciseCatalog#normalize}): un
     * nome scritto prima del 02/10 («panca personal») il salvataggio lo riscrive con la maiuscola, e non è un nome
     * nuovo - lo era, e cancellava il collegamento dato dall'atleta (scan del ramo, 05/10).
     *
     * <p>Un nome riscritto, anche solo nelle maiuscole, che il catalogo riconosce prende il nome standard
     * ({@link #standardName}); il nome di prima lasciato com'era non si tocca, nemmeno se è nell'altra lingua.
     *
     * @param nameBefore il nome prima del salvataggio
     */
    public void follow(TrainingPlanExercise exercise, String nameBefore, String sentId, UUID userId) {
        Link link = of(exercise.getName(), sentId);
        if (!sameName(exercise.getName(), nameBefore) || link.by() == CatalogLinkedBy.CHOICE) {
            exercise.linkToCatalog(link.catalogId(), link.by());
        }
        if (!exercise.getName().equals(nameBefore)) {
            exercise.standardize(standardName(exercise.getName(),
                    new Link(exercise.getCatalogId(), exercise.getCatalogLinkedBy()), userId));
        }
    }

    /**
     * Lo stesso per un esercizio della seduta, che tiene l'id e non chi l'ha scritto: il collegamento di un esercizio
     * aggiunto in palestra viene sempre dal nome o dalla lista, mai da «Collega», quindi un id vuol dire il catalogo.
     */
    public void follow(WorkoutExerciseLog exercise, String nameBefore, String sentId, UUID userId) {
        Link link = of(exercise.getExerciseName(), sentId);
        if (!sameName(exercise.getExerciseName(), nameBefore) || link.by() == CatalogLinkedBy.CHOICE) {
            exercise.linkToCatalog(link.catalogId());
        }
        if (!exercise.getExerciseName().equals(nameBefore) && exercise.getCatalogId() != null) {
            exercise.rename(standardName(exercise.getExerciseName(),
                    new Link(exercise.getCatalogId(), CatalogLinkedBy.ALIAS), userId));
        }
    }

    private static boolean sameName(String now, String before) {
        return before != null && ExerciseCatalog.normalize(now).equals(ExerciseCatalog.normalize(before));
    }

    private static boolean isOneOfItsNames(CatalogExercise exercise, String name) {
        String written = ExerciseCatalog.normalize(name);
        return written.equals(ExerciseCatalog.normalize(exercise.nameIt()))
                || written.equals(ExerciseCatalog.normalize(exercise.nameEn()));
    }
}
