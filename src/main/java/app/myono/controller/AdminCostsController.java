package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.dto.AdminCostsPage;
import app.myono.service.AiCostDays;

/**
 * La pagina «Costi», solo per gli admin (01/12, Davide: «Nella sezione dei costi in alto della barra laterale voglio che entri
 * in collegamento a una pagina che vediamo solo noi admin che mostra i costi registrati nei mesi passati»; DECISIONI
 * 2026-12-01 (15)): la spesa del modello giorno per giorno, settimana per settimana e mese per mese, accanto agli utenti Pro.
 * Il periodo del grafico si sceglie in alto ({@code ?vista=g|s|m|tutto}); un altro valore è il primo, «G».
 *
 * <p>Chi arriva qui è admin: lo controlla {@code AdminGate}, prima di questo controller.
 */
@Controller
public class AdminCostsController {

    private final AiCostDays costs;

    public AdminCostsController(AiCostDays costs) {
        this.costs = costs;
    }

    @GetMapping("/admin/costi")
    public String page(@RequestParam(name = "vista", required = false) String range, Model model) {
        model.addAttribute("costs", costs.page(AdminCostsPage.Range.ofCode(range)));
        model.addAttribute("ranges", AdminCostsPage.Range.values());
        // Niente barra in basso sulle pagine degli admin (Luca, 22/11): si torna con «Indietro» in cima (layout.html).
        model.addAttribute("barHidden", true);
        return "admin/costs";
    }
}
