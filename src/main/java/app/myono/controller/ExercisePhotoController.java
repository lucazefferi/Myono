package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.service.ExerciseCatalog;

/**
 * La miniatura di un esercizio del catalogo, da sola (26/10): per la creazione guidata di una scheda, dove la carta
 * di un esercizio non torna dal server finché non si preme «Crea scheda». Luca: «Le miniature devono stare anche in
 * creazione scheda». Le carte di una proposta arrivano con la loro; quando l'atleta sceglie un nome dal menu, o ne
 * scrive uno suo, app.js chiede qui quella del nome nuovo e la mette al posto della vecchia - la stessa cosa che sulla
 * scheda fa il salvataggio fuori banda.
 *
 * <p>Niente di personale e niente da scrivere: l'id lo legge il catalogo in memoria, e uno che non c'è, o che non ha
 * foto, dà il manubrio. Autenticato come ogni pagina.
 */
@Controller
public class ExercisePhotoController {

    /** La vista: la miniatura sola, senza parametri (un frammento con parametri da un controller è un 500). */
    static final String THUMB = "fragments/exercise-photo :: thumbAnswer";

    private final ExerciseCatalog catalog;

    public ExercisePhotoController(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/esercizi/miniatura")
    public String thumb(@RequestParam(name = "id", required = false) String id, Model model) {
        boolean wellFormed = id != null && ExerciseCatalog.ID.matcher(id).matches();
        model.addAttribute("photo", wellFormed ? catalog.withPhotos(id) : null);
        return THUMB;
    }
}
