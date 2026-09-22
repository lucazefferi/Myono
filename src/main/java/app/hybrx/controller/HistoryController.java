package app.hybrx.controller;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.HistoryAndRecordsService;

/**
 * «Storico e record»: le quattro schermate che raccontano quello che è già successo.
 *
 * <p>Chiesto così: <i>«Storico allenamento deve uscire, crea una voce a parte nel menu laterale
 * "storico e record"»</i>, sotto «Il tuo coach».
 *
 * <p><b>Lo storico allenamenti non è qui, ed è voluto.</b> È la pagina che c'era già,
 * {@code /sessions}, e si è solo spostata nel menu: un secondo elenco delle stesse sedute sotto un
 * indirizzo nuovo sarebbe il difetto già riferito una volta come <i>«questa schermata è un casino,
 * ripete le stesse cose»</i>. Ciò che cambia è dove la si trova, non cosa mostra.
 */
@Controller
public class HistoryController {

    private final HistoryAndRecordsService history;
    private final AthleteEventService events;
    private final AthleteResultService results;
    private final CurrentUserProvider currentUser;
    /** Il giorno dell'atleta, non quello del server: vedi {@link #healed}. */
    private final CurrentAthlete athlete;

    public HistoryController(HistoryAndRecordsService history, AthleteEventService events,
            AthleteResultService results, CurrentUserProvider currentUser,
            CurrentAthlete athlete) {
        this.history = history;
        this.events = events;
        this.results = results;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /**
     * Le gare e i test conclusi, con il loro risultato quando c'è.
     *
     * <p>Solo quelli <b>passati</b>: le date che devono ancora arrivare stanno sul calendario e
     * sulla pagina del programma, che è dove si guarda cosa c'è davanti. Uno storico che mostra
     * anche il futuro non è uno storico.
     */
    @GetMapping("/storico/gare")
    public String races(@RequestParam(required = false) UUID risultato, Model model) {
        UUID userId = currentUser.get().id();
        var past = events.forTheDashboard(userId).stream()
                .filter(event -> event.isPast() && event.kind() != null
                        && event.kind().canHaveAResult())
                .toList();
        model.addAttribute("races", past);
        // Una query per la pagina, non una per riga.
        model.addAttribute("results", results.byEvent(userId,
                past.stream().map(app.hybrx.dto.AthleteEventView::id).toList()));
        model.addAttribute("resultOpen", risultato);
        return "history/races";
    }

    /** I record: calcolati dove si può, dichiarati dove l'applicazione non ha visto niente. */
    @GetMapping("/storico/record")
    public String records(@RequestParam(required = false) String aperta, Model model) {
        model.addAttribute("records", history.records(currentUser.get().id(),
                athlete.now().zone()));
        model.addAttribute("areas", app.hybrx.model.RecordArea.values());
        // Quale carta si riapre: quella su cui si è appena salvato, e nessun'altra. Senza, si torna
        // qui con tutte le aree chiuse e la correzione appena fatta è sotto a una piega — cioè, per
        // chi guarda, un salvataggio che non è successo. È il difetto riferito come «se tocco la
        // penna non succede nulla», che non era la penna: era la pagina che si richiudeva.
        //
        // Un valore che non è un'area non apre niente e non rompe niente: passa da RecordArea.from,
        // che risponde OTHER a tutto quello che non riconosce, e solo ciò che torna identico a sé
        // stesso arriva alla pagina.
        model.addAttribute("open", app.hybrx.model.RecordArea.from(aperta).id().equals(aperta)
                ? aperta : null);
        return "history/records";
    }

    /**
     * Ne corregge uno scritto a mano.
     *
     * <p>Chiesto così: <i>«pennina per modificarlo, se faccio un nuovo record devo poterlo
     * scrivere»</i>. Nessun campo può rifiutare il modulo: ogni numero arriva come testo e
     * «illeggibile» vuol dire «non l'ha detto», esattamente come nel modulo che lo crea.
     */
    @PostMapping("/storico/record/{recordId}")
    public String rewrite(@PathVariable UUID recordId,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String label,
            @RequestParam(required = false) String distance,
            @RequestParam(required = false) String value,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate achievedOn,
            @RequestParam(required = false) String note) {
        history.rewrite(currentUser.get().id(), recordId, label, distance, value,
                hours, minutes, seconds, achievedOn, note);
        return backToTheArea(area);
    }

    @PostMapping("/storico/record")
    public String declare(@RequestParam(required = false) String area,
            @RequestParam(required = false) String label,
            @RequestParam(required = false) String distance,
            @RequestParam(required = false) String value,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate achievedOn,
            @RequestParam(required = false) String note) {
        history.declare(currentUser.get().id(), area, label, distance, value,
                hours, minutes, seconds, achievedOn, note);
        return backToTheArea(area);
    }

    /**
     * Toglie un record, scritto a mano o calcolato.
     *
     * <p>Un indirizzo solo per tutti e due, perché il gesto è uno solo: chi preme vuole che quella
     * riga non ci sia più. L'id c'è dove c'è una riga da cancellare; l'area e il nome ci sono
     * sempre, e sono quello con cui si riconosce un record che nessuna tabella contiene.
     */
    @PostMapping("/storico/record/elimina")
    public String forget(@RequestParam(required = false) UUID recordId,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String label) {
        history.forget(currentUser.get().id(), recordId, area, label);
        return backToTheArea(area);
    }

    /**
     * Torna ai record con aperta la carta su cui si è appena lavorato.
     *
     * <p>L'area arriva da un campo nascosto del modulo, cioè da fuori: non viene interpolata in
     * niente, si confronta con le aree vere e quello che non è una di loro non torna. Un solo
     * posto, perché le tre strade che finiscono qui — scriverne uno, correggerne uno, toglierne
     * uno — devono riaprire la stessa carta o la pagina si comporta in tre modi diversi.
     */
    private static String backToTheArea(String area) {
        return app.hybrx.model.RecordArea.from(area).id().equals(area)
                ? "redirect:/storico/record?aperta=" + area
                : "redirect:/storico/record";
    }

    // ------------------------------------------------------------- gli infortuni

    @GetMapping("/storico/infortuni")
    public String injuries(@RequestParam(required = false) UUID correggi, Model model) {
        model.addAttribute("injuries", history.injuries(currentUser.get().id()));
        // Quale riga apre il proprio modulo: e' la penna che l'ha detto. Un id che non e' di
        // questo atleta non apre niente, perche' nessuna riga porta quell'id.
        model.addAttribute("editing", correggi);
        return "history/injuries";
    }

    @PostMapping("/storico/infortuni")
    public String hurt(@RequestParam(required = false) String name,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startedOn,
            @RequestParam(required = false) String note) {
        history.hurt(currentUser.get().id(), name, startedOn, note);
        return "redirect:/storico/infortuni";
    }

    /**
     * Spunta «risolto», o la toglie.
     *
     * <p>Una data e non un flag: la spunta perderebbe <i>quando</i> è guarito, che è il numero che
     * serve per sapere quanto è durato. Senza una data l'applicazione mette oggi, che è quasi
     * sempre giusto e sempre correggibile.
     *
     * <p>E «oggi» è il giorno <b>dell'atleta</b>, da {@code CurrentAthlete.now()}, non
     * {@code LocalDate.now()}: il server sta in un fuso che non è il suo, e alle 23:30 di Roma per
     * chi è a New York è ancora il giorno prima. È la regola dell'orologio letto una volta sola per
     * richiesta, e questo metodo l'aveva già violata una volta prima di essere riletto.
     */
    @PostMapping("/storico/infortuni/{injuryId}/resolved")
    public String healed(@PathVariable UUID injuryId,
            @RequestParam(required = false) String resolved,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate resolvedOn) {
        boolean ticked = resolved != null;
        history.healed(currentUser.get().id(), injuryId,
                ticked ? (resolvedOn == null ? athlete.now().today() : resolvedOn) : null);
        return "redirect:/storico/infortuni";
    }

    @PostMapping("/storico/infortuni/{injuryId}/delete")
    public String forgetInjury(@PathVariable UUID injuryId) {
        history.forgetInjury(currentUser.get().id(), injuryId);
        return "redirect:/storico/infortuni";
    }
}
