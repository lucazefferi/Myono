package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.security.CurrentUserProvider;
import app.myono.service.CatalogSheet;

/**
 * Il foglio del catalogo con i filtri (25/11), che arriva in {@code #trend-slot} quando si apre: «+ Aggiungi esercizio»
 * della scheda e i cursori accanto al nome di un esercizio. Le righe le scrive il server, nella lingua dell'atleta e con i
 * suoi più usati in cima; scegliere, filtrare e contare li fa {@code catalogo.js}, senza un'altra richiesta. Non scrive
 * niente: la scelta torna a chi ha aperto il foglio, che la manda con il suo modulo. Autenticato come ogni pagina.
 */
@Controller
public class CatalogSheetController {

    /** La vista: il foglio, senza parametri (un frammento con parametri da un controller è un 500). */
    static final String SHEET = "fragments/catalog-sheet :: sheet";

    /** Il valore di {@code modo} per un nome solo: i pallini e «Scegli». Ogni altro valore è l'aggiunta, con le caselle. */
    static final String ONE = "uno";

    private final CatalogSheet sheets;
    private final CurrentUserProvider currentUser;

    public CatalogSheetController(CatalogSheet sheets, CurrentUserProvider currentUser) {
        this.sheets = sheets;
        this.currentUser = currentUser;
    }

    @GetMapping("/esercizi/scegli")
    public String sheet(@RequestParam(name = "modo", required = false) String mode, Model model) {
        model.addAttribute("catalogSheet", sheets.of(currentUser.get().id(), !ONE.equals(mode)));
        return SHEET;
    }
}
