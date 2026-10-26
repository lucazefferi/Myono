package app.hybrx.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.hybrx.service.ExerciseCatalog;

/**
 * Il catalogo nel modello di ogni pagina, per le miniature degli esercizi (26/10).
 *
 * <p>La miniatura sta sulla carta della scheda, su quella dell'allenamento e su ogni alternativa di «Sostituisci», e
 * ognuna di quelle torna anche da sola, in una risposta HTMX di un controller diverso (una serie spuntata, una carta
 * salvata, il foglio dei simili). Un attributo messo a mano da ciascuno è un attributo che il prossimo dimentica, e la
 * carta tornerebbe con l'icona al posto della foto: qui c'è per tutti. Costa un riferimento: il catalogo è in memoria
 * ({@link ExerciseCatalog}).
 *
 * <p>Ristretto ai {@code @Controller}, come {@link ThemeAdvice}: le risposte JSON non rendono niente.
 */
@ControllerAdvice(annotations = Controller.class)
public class ExercisePhotosAdvice {

    private final ExerciseCatalog catalog;

    public ExercisePhotosAdvice(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /** Si legge con {@code ${exercisePhotos?.withPhotos(id)}}: l'esercizio con le foto, o null. */
    @ModelAttribute("exercisePhotos")
    public ExerciseCatalog exercisePhotos() {
        return catalog;
    }
}
