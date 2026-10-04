package app.hybrx.service;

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
 * ricerca no («panca» sta su più esercizi). Il nome resta sempre quello scritto (Luca, 04/10: un testo fuori dalla
 * lista <i>«viene trattato come esercizio a sé»</i>).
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

    public CatalogLink(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Il collegamento di un nome appena scritto, con l'id che il modulo ha mandato, o null.
     *
     * @param name   il nome com'è stato salvato
     * @param sentId l'id scelto dalla lista, o null quando non c'è (senza script, o una strada che non ha la lista)
     */
    public Link of(String name, String sentId) {
        CatalogExercise chosen = sentId == null || !ExerciseCatalog.ID.matcher(sentId).matches() ? null
                : catalog.find(sentId).filter(exercise -> !exercise.retired()).orElse(null);
        if (chosen != null && isOneOfItsNames(chosen, name)) {
            return new Link(chosen.id(), CatalogLinkedBy.CHOICE);
        }
        return byName(name);
    }

    /** Il collegamento di un nome che nessuno ha scelto da una lista: la foto di una scheda, Hybrx. */
    public Link byName(String name) {
        return catalog.named(name).map(exercise -> new Link(exercise.id(), CatalogLinkedBy.ALIAS)).orElse(Link.NONE);
    }

    /**
     * Il collegamento di un esercizio della scheda dopo un salvataggio, che segue il nome. Con il nome di prima e
     * senza una scelta nuova dalla lista resta com'era: un salvataggio che non tocca il nome non tocca nemmeno il
     * collegamento.
     *
     * @param nameBefore il nome prima del salvataggio
     */
    public void follow(TrainingPlanExercise exercise, String nameBefore, String sentId) {
        Link link = of(exercise.getName(), sentId);
        if (exercise.getName().equals(nameBefore) && link.by() != CatalogLinkedBy.CHOICE) {
            return;
        }
        exercise.linkToCatalog(link.catalogId(), link.by());
    }

    /** Lo stesso per un esercizio della seduta, che tiene l'id e non chi l'ha scritto. */
    public void follow(WorkoutExerciseLog exercise, String nameBefore, String sentId) {
        Link link = of(exercise.getExerciseName(), sentId);
        if (exercise.getExerciseName().equals(nameBefore) && link.by() != CatalogLinkedBy.CHOICE) {
            return;
        }
        exercise.linkToCatalog(link.catalogId());
    }

    private static boolean isOneOfItsNames(CatalogExercise exercise, String name) {
        String written = ExerciseCatalog.normalize(name);
        return written.equals(ExerciseCatalog.normalize(exercise.nameIt()))
                || written.equals(ExerciseCatalog.normalize(exercise.nameEn()));
    }
}
