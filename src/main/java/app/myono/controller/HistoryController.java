package app.myono.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteEventView;
import app.myono.dto.InjuryTyped;
import app.myono.dto.Pages;
import app.myono.dto.RecordForm;
import app.myono.dto.RecordRow;
import app.myono.model.RecordArea;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.service.ChatService;
import app.myono.service.HistoryAndRecordsService;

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
 *
 * <p><b>Senza script si scrive come con lo script</b> (27/09, taglio 8, D3). Le righe e i «+» erano
 * bottoni che aprivano un foglio solo con lo script: senza, le tre pagine si leggevano e basta. Adesso
 * sono collegamenti, e il server manda aperto il foglio chiesto dall'indirizzo ({@code openSheet}, uno
 * per volta) - {@code ?risultato=}, {@code ?infortunio=}, {@code ?aperta=&riga=}, {@code ?aggiungi} -
 * come {@code /sessions?inserisci} e i fogli del taglio 6. Un valore che non è su questa pagina, o non si
 * legge, non apre niente e non rompe niente: letti come testo, niente 400.
 *
 * <p><b>E ogni invio torna dove è partito</b>: alla stessa pagina dell'elenco (i moduli rimandano
 * {@code p}), e un rifiuto nel suo foglio con la frase e quello che si era scritto. Tornavano alla prima
 * pagina, o in silenzio (D4, D5, D6, E5).
 */
@Controller
public class HistoryController {

    private final HistoryAndRecordsService history;
    private final AthleteEventService events;
    private final AthleteResultService results;
    private final app.myono.service.RaceRuns raceRuns;
    private final CurrentUserProvider currentUser;
    /** Il giorno dell'atleta, non quello del server: vedi {@link #healed}. */
    private final CurrentAthlete athlete;
    /** I dolori aperti della pagina «Dolori e infortuni» (06/10). */
    private final app.myono.service.PainFollowUp pains;
    /** La X di un dolore, che dal 03/11 rimette le sedute che aveva cambiato. */
    private final ChatService chat;

    /** I referti medici (20/11): quelli collegati a un infortunio si elencano nel suo foglio; null nelle prove, e allora non ci sono. */
    private app.myono.service.MedicalReportService medicalReports;


    public HistoryController(HistoryAndRecordsService history, AthleteEventService events,
            AthleteResultService results, app.myono.service.RaceRuns raceRuns, CurrentUserProvider currentUser,
            CurrentAthlete athlete, app.myono.service.PainFollowUp pains, ChatService chat) {
        this(history, events, results, raceRuns, currentUser, athlete, pains, chat, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public HistoryController(HistoryAndRecordsService history, AthleteEventService events,
            AthleteResultService results, app.myono.service.RaceRuns raceRuns, CurrentUserProvider currentUser,
            CurrentAthlete athlete, app.myono.service.PainFollowUp pains, ChatService chat, app.myono.service.MedicalReportService medicalReports) {
        this.medicalReports = medicalReports;
        this.pains = pains;
        this.chat = chat;
        this.history = history;
        this.events = events;
        this.results = results;
        this.raceRuns = raceRuns;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** Nessun foglio aperto: una parola sola, perché il foglio delle date guarda se il server ha deciso. */
    private static final String NO_SHEET = "";

    /**
     * Le gare e i test conclusi, con il loro risultato quando c'è.
     *
     * <p>Solo quelli <b>passati</b>: le date che devono ancora arrivare stanno sul calendario e
     * sulla pagina del programma, che è dove si guarda cosa c'è davanti. Uno storico che mostra
     * anche il futuro non è uno storico.
     *
     * @param risultato {@code ?risultato=<id>}: il foglio di quella gara arriva aperto, se è su questa
     *     pagina - il tocco sulla riga senza script, e un risultato o una correzione respinti
     * @param aggiungi {@code ?aggiungi}: il foglio «Fissa una gara o un evento» arriva aperto, dal «+»
     *     senza script e dopo un rifiuto
     */
    @GetMapping("/storico/gare")
    public String races(@RequestParam(required = false) String risultato,
            @RequestParam(required = false) String aggiungi,
            @RequestParam(required = false, name = "p") String page, Model model) {
        UUID userId = currentUser.get().id();
        int wanted = Pages.read(page);
        var past = events.pastRaces(userId, wanted, HistoryAndRecordsService.A_PAGE);
        // Una pagina oltre la fine e' un indirizzo vecchio, non un errore: si torna alla prima.
        if (past.isEmpty() && wanted > 0) {
            wanted = 0;
            past = events.pastRaces(userId, 0, HistoryAndRecordsService.A_PAGE);
        }
        model.addAttribute("races", past);
        // Una query per la pagina, non una per riga - e adesso per le dieci righe della pagina,
        // non per tutto lo storico.
        model.addAttribute("results", results.byEvent(userId,
                past.stream().map(AthleteEventView::id).toList()));
        // La corsa dell'orologio di ogni gara della pagina, per il suo foglio (04/10): una query sola.
        model.addAttribute("raceRuns", raceRuns.forRaces(userId, past));
        pager(model, wanted, events.pastRaceCount(userId));
        // Il foglio delle date sa da dove parte: il salvataggio torna qui (D2), e la sua X senza
        // script e' un collegamento a questa pagina.
        model.addAttribute("eventFrom", "storico");
        model.addAttribute("eventSheetClose", "/storico/gare");
        String opened = past.stream().map(race -> race.id().toString())
                .filter(id -> id.equals(risultato)).findFirst()
                .map(id -> "race-" + id)
                .orElse(aggiungi != null ? "event-sheet" : NO_SHEET);
        model.addAttribute("openSheet", opened);
        return "history/races";
    }

    /**
     * I tre numeri che un pager ha bisogno di sapere, in un posto solo.
     *
     * <p>Gli elenchi sono tre e il pager è uno: scriverlo tre volte è il modo in cui il terzo,
     * fra sei mesi, conta le pagine in un altro modo.
     */
    private static void pager(Model model, int page, long total) {
        model.addAttribute("page", page);
        model.addAttribute("total", total);
        model.addAttribute("pageSize", HistoryAndRecordsService.A_PAGE);
    }

    /**
     * I record: calcolati dove si può, dichiarati dove l'applicazione non ha visto niente.
     *
     * @param riga {@code ?aperta=<area>&riga=<n>}: il foglio della riga n di quella carta arriva aperto
     * @param aggiungi {@code ?aggiungi}: il foglio «Aggiungi un record a mano» arriva aperto
     */
    @GetMapping("/storico/record")
    public String records(@RequestParam(required = false) String aperta,
            @RequestParam(required = false, name = "p") String page,
            @RequestParam(required = false) String riga,
            @RequestParam(required = false) String aggiungi, Model model) {
        var onScreen = history.recordsPage(currentUser.get().id(), athlete.now().zone(),
                aperta, Pages.read(page));
        model.addAttribute("records", onScreen.rows());
        model.addAttribute("recordTotal", onScreen.total());
        model.addAttribute("page", onScreen.page());
        model.addAttribute("pageSize", HistoryAndRecordsService.A_PAGE);
        model.addAttribute("areas", RecordArea.values());
        // Le voci della tendina del «+»: ogni area, e la distanza piu' lunga dove c'e' (05/10).
        model.addAttribute("recordChoices", app.myono.model.RecordChoice.all());
        // Quale carta si riapre: quella su cui si è appena salvato, e nessun'altra. Senza, si torna
        // qui con tutte le aree chiuse e la correzione appena fatta è sotto a una piega — cioè, per
        // chi guarda, un salvataggio che non è successo. È il difetto riferito come «se tocco la
        // penna non succede nulla», che non era la penna: era la pagina che si richiudeva.
        //
        // Un valore che non è un'area non apre niente e non rompe niente: passa da RecordArea.from,
        // che risponde OTHER a tutto quello che non riconosce, e solo ciò che torna identico a sé
        // stesso arriva alla pagina.
        String open = RecordArea.from(aperta).id().equals(aperta) ? aperta : null;
        model.addAttribute("open", open);
        model.addAttribute("openSheet", aggiungi != null ? "rec-add"
                : recordSheet(onScreen.rows(), open, riga, model.getAttribute("recordTyped")));
        return "history/records";
    }

    /**
     * Il foglio di una riga dei record da aprire, o nessuno.
     *
     * <p>Dopo un rifiuto <b>per nome</b>, quello che il modulo ha mandato: la palestra è ordinata per
     * carico, e un massimale rilevato fra la resa e l'invio sposta le righe - riaperto per posizione, il
     * foglio sarebbe quello di un altro esercizio (critica al piano, E9). Senza un rifiuto, la riga
     * chiesta dall'indirizzo, se c'è.
     */
    private static String recordSheet(java.util.Map<RecordArea, List<RecordRow>> rows, String area,
            String riga, Object typed) {
        if (area == null) {
            return typed instanceof RecordForm.Refused refused && refused.isForTheNewOne() ? "rec-add" : NO_SHEET;
        }
        List<RecordRow> shown = rows.getOrDefault(RecordArea.from(area), List.of());
        if (typed instanceof RecordForm.Refused refused) {
            if (refused.isForTheNewOne()) {
                return "rec-add";
            }
            for (int i = 0; i < shown.size(); i++) {
                if (refused.isFor(area, shown.get(i).name())) {
                    return "rec-" + area + "-" + i;
                }
            }
            return NO_SHEET;
        }
        int at = Pages.read(riga);
        return riga != null && at < shown.size() ? "rec-" + area + "-" + at : NO_SHEET;
    }

    /**
     * Ne corregge uno scritto a mano.
     *
     * <p>Chiesto così: <i>«pennina per modificarlo, se faccio un nuovo record devo poterlo
     * scrivere»</i>. Un campo che non ha la sua forma, o il numero che manca, rifiutano il modulo e non
     * scrivono niente: il foglio torna com'era scritto, con la frase (taglio 8, E6). Era «illeggibile
     * vuol dire non l'ha detto», e «1.0» nelle ore scriveva 0:30:00.
     */
    @PostMapping("/storico/record/{recordId}")
    public String rewrite(@PathVariable UUID recordId,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String label,
            @RequestParam(required = false) String distance,
            @RequestParam(required = false) String load,
            @RequestParam(required = false) String metres,
            @RequestParam(required = false) String km,
            @RequestParam(required = false) String hundreds,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate achievedOn,
            @RequestParam(required = false) String riga,
            @RequestParam(required = false) String p,
            RedirectAttributes redirect) {
        RecordForm typed = new RecordForm(area, label, distance, load, RecordForm.metresFrom(metres, km, hundreds), hours, minutes,
                seconds,
                achievedOn);
        var outcome = history.rewrite(currentUser.get().id(), recordId, typed);
        return answer(outcome, typed, riga, p, redirect);
    }

    /**
     * Ne scrive uno a mano, dal foglio «+» o dal foglio di un record calcolato.
     *
     * <p>Il carico e la distanza hanno due nomi, {@code load} e {@code metres}: si chiamavano tutti e due
     * {@code value}, e dal «+» partivano tutti e due - Spring li univa con la virgola, e un nuoto da
     * 1500 m si salvava 0,15 m (critica al piano, E1). Un rifiuto torna nel foglio da cui si è partiti -
     * quello della riga ({@code riga}) o quello d'aggiunta - con la frase e i valori (D4).
     */
    @PostMapping("/storico/record")
    public String declare(@RequestParam(required = false) String area,
            @RequestParam(required = false) String label,
            @RequestParam(required = false) String distance,
            @RequestParam(required = false) String load,
            @RequestParam(required = false) String metres,
            @RequestParam(required = false) String km,
            @RequestParam(required = false) String hundreds,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate achievedOn,
            @RequestParam(required = false) String riga,
            @RequestParam(required = false) String p,
            RedirectAttributes redirect) {
        RecordForm typed = new RecordForm(area, label, distance, load, RecordForm.metresFrom(metres, km, hundreds), hours, minutes,
                seconds,
                achievedOn);
        var outcome = history.declare(currentUser.get().id(), typed);
        return answer(outcome, typed, riga, p, redirect);
    }

    /**
     * La risposta a un salvataggio di un record, in un posto solo per i due indirizzi: salvato, si torna
     * alla carta e alla pagina; respinto, al foglio da cui si è partiti, con la frase e i valori.
     */
    private static String answer(HistoryAndRecordsService.RecordOutcome outcome, RecordForm typed,
            String riga, String p, RedirectAttributes redirect) {
        // La voce della tendina («run-longest») torna alla sua area («run»), e la frase del numero mancante dice la
        // misura giusta: metri per la distanza piu' lunga, anche correggendola dalla sua riga (05/10).
        app.myono.model.RecordChoice choice = app.myono.model.RecordChoice.from(typed.area());
        String area = choice.area().id();
        int page = Pages.read(p);
        String sentence = outcome.sentence(app.myono.model.RecordChoice.LONGEST.equals(typed.label())
                ? app.myono.model.RecordMeasure.DISTANCE : choice.measure());
        if (sentence == null) {
            return backToTheArea(area, page);
        }
        boolean fromARow = riga != null && knownArea(area);
        // La chiave è il nome della riga, e arriva dal modulo come i valori: tagliata con loro, o una
        // richiesta scritta a mano con due megabyte di nome li metteva nella sessione (S-201; verifica del
        // codice del taglio 8, 27/09). Il nome di una riga vera sta nei 120, e ritrova il suo foglio.
        RecordForm kept = typed.forTheFlash();
        redirect.addFlashAttribute("recordTyped",
                new RecordForm.Refused(fromARow ? kept.label() : null, sentence, kept));
        if (!fromARow) {
            return "redirect:/storico/record?aggiungi=true#rec-add";
        }
        int row = Pages.read(riga);
        return "redirect:/storico/record?aperta=" + area + (page > 0 ? "&p=" + page : "")
                + "&riga=" + row + "#rec-" + area + "-" + row;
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
            @RequestParam(required = false) String label,
            @RequestParam(required = false) String p) {
        history.forget(currentUser.get().id(), recordId, area, label);
        return backToTheArea(area, Pages.read(p));
    }

    /**
     * Torna ai record con aperta la carta su cui si è appena lavorato, alla pagina da cui si è partiti.
     *
     * <p>L'area arriva da un campo nascosto del modulo, cioè da fuori: non viene interpolata in
     * niente, si confronta con le aree vere e quello che non è una di loro non torna. Un solo
     * posto, perché le tre strade che finiscono qui — scriverne uno, correggerne uno, toglierne
     * uno — devono riaprire la stessa carta o la pagina si comporta in tre modi diversi. La pagina
     * perché dalla seconda si tornava alla prima, dove la riga appena scritta non c'è (taglio 8, E5).
     */
    private static String backToTheArea(String area, int page) {
        return knownArea(area)
                ? "redirect:/storico/record?aperta=" + area + (page > 0 ? "&p=" + page : "")
                        + "#rec-card-" + area
                : "redirect:/storico/record";
    }

    private static boolean knownArea(String area) {
        return RecordArea.from(area).id().equals(area);
    }

    // ------------------------------------------------------------- gli infortuni

    /**
     * Gli infortuni, dal più recente, e sopra i dolori aperti, dal più forte (06/10: la pagina è «Dolori e
     * infortuni»).
     *
     * @param infortunio {@code ?infortunio=<id>}: il foglio di quell'infortunio arriva aperto, se è su
     *     questa pagina
     * @param dolore {@code ?dolore=KNEE-RIGHT}: il foglio di quel dolore arriva aperto, se è aperto
     * @param aggiungi {@code ?aggiungi}: il foglio «Aggiungi un infortunio» arriva aperto
     * @param newPain {@code ?nuovo-dolore}: il foglio «Aggiungi un dolore» arriva aperto (06/10)
     * @param choose {@code ?scegli}: «Cosa vuoi segnare?», la scelta fra dolore e infortunio, arriva aperto (26/10)
     */
    @GetMapping("/storico/infortuni")
    public String injuries(@RequestParam(required = false, name = "p") String page,
            @RequestParam(required = false) String infortunio,
            @RequestParam(required = false) String dolore,
            @RequestParam(required = false) String aggiungi,
            @RequestParam(required = false, name = "nuovo-dolore") String newPain,
            @RequestParam(required = false, name = "scegli") String choose, Model model) {
        UUID userId = currentUser.get().id();
        var open = pains.listed(userId, athlete.now(), org.springframework.context.i18n.LocaleContextHolder.getLocale());
        model.addAttribute("pains", open);
        int wanted = Pages.read(page);
        var rows = history.injuries(userId, wanted);
        if (rows.isEmpty() && wanted > 0) {
            wanted = 0;
            rows = history.injuries(userId, 0);
        }
        model.addAttribute("injuries", rows);
        model.addAttribute("injuryReports", medicalReports == null ? java.util.Map.of()
                : medicalReports.linkedTo(userId, HistoryAndRecordsService.idsOf(rows)));
        pager(model, wanted, history.injuryCount(userId));
        // Il giorno dell'atleta, letto una volta: i giorni sulla riga e l'anno delle date (taglio 8).
        model.addAttribute("today", athlete.now().today());
        String opened = HistoryAndRecordsService.onThePage(rows, infortunio)
                .map(id -> "inj-" + id)
                .or(() -> open.stream().filter(pain -> pain.key().equals(dolore)).findFirst()
                        .map(app.myono.service.PainFollowUp.Listed::sheet))
                .orElse(aggiungi != null ? "inj-add" : newPain != null ? "pain-add"
                        : choose != null ? "hurt-add" : NO_SHEET);
        model.addAttribute("openSheet", opened);
        return "history/injuries";
    }

    /**
     * Ne scrive uno nuovo.
     *
     * <p>Un rifiuto dice perché - {@value HistoryAndRecordsService#MOST_OPEN_INJURIES} già aperti, o il
     * nome e il giorno che mancano - <b>dentro al foglio</b>, che torna aperto con quello che si era
     * scritto (taglio 8, D5): un nome di soli spazi tornava sulla pagina senza una parola, e con dieci
     * aperti la frase stava in cima alla pagina con il foglio chiuso e i campi vuoti.
     */
    @PostMapping("/storico/infortuni")
    public String hurt(@RequestParam(required = false) String name,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startedOn,
            @RequestParam(required = false) String note,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        boolean room = history.hasRoomForAnOpenInjury(userId);
        if (room && history.hurt(userId, name, startedOn, note).isPresent()) {
            return "redirect:/storico/infortuni#elenco";
        }
        // Senza posto, o il nome e il giorno che mancano. Il tetto si guarda anche dopo: un decimo
        // scritto in un'altra scheda fra le due letture e' «pieno», non «manca il nome».
        String why = room && history.hasRoomForAnOpenInjury(userId)
                ? "injuries.error.incomplete" : "injuries.error.full";
        redirect.addFlashAttribute("injuryTyped", InjuryTyped.added(why, name, startedOn, note));
        return "redirect:/storico/infortuni?aggiungi=true#inj-add";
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
     *
     * <p>Un rifiuto - riaprirlo passerebbe i dieci aperti, o il giorno viene prima dell'inizio - riapre
     * il foglio di quell'infortunio con la frase e il giorno scritto (taglio 8, D5 e D6): il giorno
     * prima dell'inizio non diceva niente, e su un infortunio guarito lo riapriva in silenzio.
     */
    @PostMapping("/storico/infortuni/{injuryId}/resolved")
    public String healed(@PathVariable UUID injuryId,
            @RequestParam(required = false) String resolved,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate resolvedOn,
            @RequestParam(required = false) String p,
            RedirectAttributes redirect) {
        boolean ticked = resolved != null;
        int page = Pages.read(p);
        var outcome = history.healed(currentUser.get().id(), injuryId,
                ticked ? (resolvedOn == null ? athlete.now().today() : resolvedOn) : null);
        String why = switch (outcome) {
            case FULL -> "injuries.error.full";
            case BEFORE_START -> "injuries.error.beforeStart";
            case DONE, NOT_FOUND -> null;
        };
        if (why == null) {
            return backToTheInjuries(page);
        }
        redirect.addFlashAttribute("injuryTyped", InjuryTyped.ofRow(injuryId, why, resolvedOn));
        return "redirect:/storico/infortuni?infortunio=" + injuryId + (page > 0 ? "&p=" + page : "")
                + "#inj-" + injuryId;
    }

    @PostMapping("/storico/infortuni/{injuryId}/delete")
    public String forgetInjury(@PathVariable UUID injuryId,
            @RequestParam(required = false) String p) {
        history.forgetInjury(currentUser.get().id(), injuryId);
        return backToTheInjuries(Pages.read(p));
    }

    /**
     * La X di un dolore (Luca, 06/10: «dai la possibilità di cancellare dolori allo user»): via senza passare dalla
     * chat. Zona e lato sono elenchi chiusi; un valore scritto a mano non toglie niente, e il dolore è dell'atleta della
     * sessione, mai di un id che arriva dal modulo.
     *
     * <p>Dal 03/11 (Luca: <i>«La X di un dolore rimette le sedute»</i>) la X rimette anche le sedute che il dolore aveva
     * cambiato, come «È passato» ({@link ChatService#forgetPain}), e la pagina lo dice sopra all'elenco ({@code painBack}).
     */
    @PostMapping("/storico/dolori/delete")
    public String forgetPain(@RequestParam(required = false) String area,
            @RequestParam(required = false) String side, RedirectAttributes redirect) {
        var where = app.myono.model.BodyArea.from(area);
        var which = app.myono.model.BodyArea.Side.from(side);
        if (where.isPresent() && which.isPresent()) {
            chat.forgetPain(currentUser.get().id(), where.get(), which.get())
                    .ifPresent(back -> redirect.addFlashAttribute("painBack", back));
        }
        return "redirect:/storico/infortuni#dolori";
    }

    /**
     * Agli infortuni, alla pagina da cui si è premuto e all'elenco: tornava alla prima, in cima - <i>«quando
     * elimino qualcosa non deve riportarmi in cima alla schermata»</i> (taglio 8, E5).
     */
    private static String backToTheInjuries(int page) {
        return "redirect:/storico/infortuni" + (page > 0 ? "?p=" + page : "") + "#elenco";
    }
}
