package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.service.AppUsageReport;

/**
 * La pagina «App», solo per gli admin (DECISIONI 2026-11-21 (8), regola 10; lotto 7 di DA-FARE §97), come nella cattura
 * approvata: le funzioni con la loro percentuale, iniziate e finite, il dispositivo, i limiti toccati, chi torna, temi e
 * palette, contati senza sapere chi. Il periodo si sceglie in alto, 7, 30 o 90 giorni ({@code ?giorni=}); un altro valore
 * è il periodo di partenza, 30.
 *
 * <p>Chi arriva qui è admin: lo controlla {@code AdminGate}, prima di questo controller.
 */
@Controller
public class AdminAppController {

    private final AppUsageReport report;

    public AdminAppController(AppUsageReport report) {
        this.report = report;
    }

    @GetMapping("/admin/app")
    public String page(@RequestParam(name = "giorni", required = false) String days, Model model) {
        Integer asked = null;
        if (days != null && days.matches("\\d{1,3}")) {
            asked = Integer.valueOf(days);
        }
        model.addAttribute("usage", report.of(AppUsageReport.periodOf(asked)));
        model.addAttribute("periods", AppUsageReport.PERIODS);
        // Niente barra in basso sulle pagine degli admin (Luca, 22/11): si torna con «Indietro» in cima (layout.html).
        model.addAttribute("barHidden", true);
        return "admin/app";
    }
}
