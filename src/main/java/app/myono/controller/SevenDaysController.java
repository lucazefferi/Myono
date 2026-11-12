package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.security.CurrentUserProvider;
import app.myono.service.DashboardService;

/**
 * «I tuoi ultimi sette giorni», una pagina sua (02/11). Il grafico stava nella home, sotto «Attività recenti»; Luca: «toglilo
 * dalla home e metti solo una voce in storico allenamento che apre il grafico». La voce è una riga di /sessions, e il
 * grafico è lo stesso frammento ({@code fragments/seven-days :: chart}), sullo stesso riassunto della home.
 */
@Controller
public class SevenDaysController {

    private final DashboardService dashboard;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public SevenDaysController(DashboardService dashboard, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.dashboard = dashboard;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** Il grafico dei sette giorni, con «Indietro» allo storico. */
    @GetMapping("/sessions/settimana")
    public String sevenDays(Model model) {
        model.addAttribute("summary", dashboard.summaryFor(currentUser.get().id()));
        model.addAttribute("today", athlete.now().today());
        return "session/seven-days";
    }
}
