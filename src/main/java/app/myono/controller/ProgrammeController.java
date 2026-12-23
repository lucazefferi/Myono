package app.myono.controller;

import app.myono.dto.TextLimits;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.model.ProgrammeAdjustment;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.ProgrammeService;

/**
 * Il programma di preparazione: chiederlo, sfogliarlo, correggerlo.
 *
 * <p><b>Chiesto così:</b> <i>"Aggiungi collegamenti qua nominati «chiedi un programma di
 * allenamento» e deve generare un programma di 12 settimane, visionabili una ad una e chiedere
 * feedback all'utente per poter fare modifiche."</i>
 *
 * <p>UNA PAGINA SOLA PER TUTTE E TRE, e l'indirizzo non cambia mai. La pagina mostra - le gare
 * segnate, i piani, e il blocco aperto una settimana alla volta - e il foglio «Fissa una gara o un
 * evento», sotto il comando in cima, modifica: segna una data, e dove un programma si può aprire lo
 * costruisce ai passi 2 e 3. Chi manda un feedback torna sulla settimana che stava guardando. Tre
 * pagine separate vorrebbero dire tre posti in cui ricordarsi di passare il numero della settimana,
 * e il numero della settimana è l'unica cosa che l'atleta non deve mai perdere mentre sfoglia.
 *
 * <p>NESSUNA INTERAZIONE CON IL MODELLO, in nessuno dei tre casi. Il programma è un conto: si apre e
 * c'è, si corregge e cambia, gratis e all'istante. È anche la ragione per cui il feedback può essere
 * premuto quattro volte di fila senza che nessuno debba pensare a un budget.
 */
@Controller
public class ProgrammeController {

    private final ProgrammeService programme;
    private final CurrentAthlete athlete;
    private final CurrentUserProvider currentUser;
    private final AthleteEventService events;
    private final app.myono.service.AthleteResultService results;
    private final app.myono.service.RaceRuns raceRuns;
    /** I piani aperti, per il foglio «Vuoi collegarlo a un piano?» dopo una data salvata. */
    private final app.myono.service.PlanBookService planBook;
    /** Gli allenamenti del catalogo delle giornate di un blocco di Hyrox (25/11): la pagina li nomina come il calendario. */
    private final app.myono.service.CatalogCards catalogue;

    public ProgrammeController(ProgrammeService programme, CurrentAthlete athlete, CurrentUserProvider currentUser, AthleteEventService events,
            app.myono.service.AthleteResultService results, app.myono.service.RaceRuns raceRuns,
            app.myono.service.PlanBookService planBook, app.myono.service.CatalogCards catalogue) {
        this.catalogue = catalogue;
        this.programme = programme;
        this.athlete = athlete;
        this.currentUser = currentUser;
        this.events = events;
        this.results = results;
        this.raceRuns = raceRuns;
        this.planBook = planBook;
    }

    /**
     * La pagina.
     *
     * <p>Si apre sulla settimana di oggi e non sulla prima: chi arriva alla settima settimana vuole
     * vedere la settima, e farlo ripartire dalla prima ogni volta è il modo più rapido di rendere
     * inutile un programma di dodici.
     */
    @GetMapping("/programma")
    public String page(@RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String aggiungi,
            @RequestParam(required = false) java.util.UUID risultato,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        var user = currentUser.get();
        model.addAttribute("generatorOn", programme.isAvailable());

        var locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        var open = programme.view(user.id(), locale);
        model.addAttribute("cycle", open.orElse(null));
        /*
          «VUOI COLLEGARLO A UN PIANO?», dopo una data salvata (POST /events la manda qui con linkEvent nel
          flash). I piani aperti si leggono solo allora: senza la domanda nessuno li guarda, e la pagina
          non paga una query per un foglio che non si apre.
        */
        if (model.getAttribute("linkEvent") != null) {
            model.addAttribute("linkPlans", planBook.openPlans(user.id(), locale));
        }
        /*
          LE GARE SEGNATE, come recap in cima.

          "«Prepara una gara» deve diventare «Preparazione gare», e se aperto deve mostrare un recap
          delle gare fissate e dei piani attualmente in essere."

          La pagina era un modulo e basta: si arrivava qui per aprire un piano, e per sapere quali
          gare si avevano in calendario bisognava tornare in home o aprire il mese. Con due nomi al
          plurale - preparazione GARE - la domanda che la pagina si prende in carico e' "a che punto
          sono", e la risposta sono due elenchi: cosa ho segnato, e cosa sto seguendo.

          SOLO QUELLE DAVANTI. La finestra delle date segnate guarda anche indietro di due mesi -
          serve al coach, che di una gara corsa la settimana scorsa ha molto da dire - ma un recap
          di preparazione parla di quello che c'e' da preparare. Una gara passata qui sarebbe una
          riga su cui non si puo' fare niente.
        */
        /*
          ARRIVATO PER AGGIUNGERE UNA DATA, e non per guardare.

          "Aggiungi una gara, evento o obiettivo deve aprirmi la schermata «gare e obiettivi»." Il
          comando sta sulla home e porta qui con ?aggiungi: senza questa riga si atterrerebbe sulla
          pagina con il foglio chiuso, cioe' a dover ripremere il comando appena premuto. E' anche
          l'indirizzo del comando in cima a questa pagina, per chi non ha lo script: li' il foglio
          arriva aperto dal server, come un pannello sotto il comando.

          Un booleano e non il valore: quello che arriva dal browser decide solo se il foglio nasce
          aperto, e non c'e' niente da leggere dentro.
        */
        model.addAttribute("eventAdding", aggiungi != null ? Boolean.TRUE : null);
        /*
          ANCHE QUELLE GIA' PASSATE, e prima no.

          Il filtro c'era per una ragione scritta qui sopra: un recap di preparazione parla di quello
          che c'e' da preparare, e una gara passata sarebbe stata una riga su cui non si puo' fare
          niente. Era vero finche' questa carta era solo un riepilogo.

          Da quando e' anche il posto in cui le date si scrivono e si correggono, una gara passata e'
          esattamente una riga su cui c'e' da fare: correggerla o toglierla. Senza, una gara di ieri
          non si vedeva e non si correggeva da nessuna parte - e "Modifica" da una casella del
          calendario atterrava qui su una pagina che quella riga non ce l'aveva, cioe' su niente.

          La finestra resta quella di forTheDashboard: indietro non all'infinito, perche' una lista
          che cresce per sempre e' una lista che nessuno guarda piu'.
        */
        // Quale modulo del risultato si apre: l'avviso in home ci arriva con ?risultato=<id>.
        // Un id che non e' di questo atleta non apre niente - il confronto e' contro le gare che
        // sono gia' state lette per lui - e non dice niente in particolare.
        model.addAttribute("resultOpen", risultato);
        var races = events.forTheDashboard(user.id());
        // LA DATA DA CORREGGERE C'E' SEMPRE (04/11, Luca: «verifica che ogni cosa sia effettivamente modificabile»): la
        // finestra e' di 180 giorni per parte, e una gara fra otto mesi - scritta a mano o dal coach - non era nell'elenco,
        // quindi «Modifica» (/events?edit=) e il bottone «Correggi la data» della chat arrivavano su una pagina senza la sua
        // riga: non si correggeva ne' si toglieva da nessuna parte. Quella aperta si aggiunge, al suo posto per data.
        if (model.getAttribute("eventEditing") instanceof java.util.UUID editing
                && races.stream().noneMatch(race -> race.id().equals(editing))) {
            var outside = events.view(user.id(), editing, athlete.now().today());
            if (outside.isPresent()) {
                var all = new java.util.ArrayList<>(races);
                all.add(outside.get());
                all.sort(java.util.Comparator.comparing(app.myono.dto.AthleteEventView::eventOn));
                races = java.util.List.copyOf(all);
            }
        }
        model.addAttribute("races", races);
        // I risultati gia' registrati, in una query sola per tutta la pagina: il modulo di ogni
        // gara passata si riapre con dentro quello che c'era, e una query per riga qui sarebbe la
        // forma che arriva in produzione sembrando a posto.
        model.addAttribute("results", results.byEvent(user.id(),
                races.stream().map(app.myono.dto.AthleteEventView::id).toList()));
        /*
          LE GARE DI OGGI GIA' FINITE, che la riga tratta come passate: il tempo o «senza tempo» e il
          modulo del risultato al tocco. Fino al 26/09 decideva il giorno, e la sera della gara la
          riga diceva «Modifica», il tempo appena scritto non si vedeva, e ?risultato= apriva il
          modulo anche alle nove del mattino, prima della partenza (verifiche del 26/09). Il momento
          e' quello di tutta la richiesta, e la fine la conta AthleteEvent.endOf - lo stesso conto
          con cui la home comincia a chiedere «Com'e' andata?».
        */
        java.time.LocalDateTime moment = athlete.now().moment().toLocalDateTime();
        // E i test di oggi con l'allenamento già arrivato (03/11): si chiedono come finiti, come sulla home.
        java.util.Set<java.util.UUID> alreadyRun = raceRuns.testsAlreadyRun(user.id(), races, moment);
        java.util.Set<java.util.UUID> ended = races.stream()
                .filter(race -> race.isToday() && (race.hasEndedBy(moment) || alreadyRun.contains(race.id())))
                .map(app.myono.dto.AthleteEventView::id)
                .collect(java.util.stream.Collectors.toSet());
        model.addAttribute("endedToday", ended);
        // E la corsa dell'orologio di ogni gara finita, per il suo foglio (04/10, «bisogna che siano
        // collegate»): quale e' collegata, le altre del giorno fra cui sceglierla, e il risultato
        // precompilato. Una query per la pagina.
        model.addAttribute("raceRuns", raceRuns.forRaces(user.id(), races.stream()
                .filter(race -> race.kind() != null && race.kind().canHaveAResult()
                        && (race.hasEndedBy(moment) || ended.contains(race.id())))
                .toList()));

        if (open.isEmpty()) {
            return "training/programme";
        }

        List<app.myono.dto.WeekProgramme> weeks = programme.programme(user.id());
        int today = programme.weekNumberOn(user.id(), athlete.now().today());
        int wanted = settimana == null ? today : settimana;
        // "Visionabili una ad una." Il numero arriva dall'indirizzo, quindi fuori intervallo non e'
        // un errore da segnalare: e' una freccia premuta una volta di troppo, e la risposta giusta
        // e' la prima o l'ultima (AWeekTooFarGivesTheFirstOrTheLastTest).
        int shown = Math.max(1, Math.min(weeks.size(), wanted));

        // La corsa sotto fatica e il circuito di un blocco di Hyrox sono allenamenti del catalogo (25/11): la pagina dice
        // il nome che l'atleta trova sul calendario, con i minuti e i chilometri del volume di adesso - «Meno volume» e
        // «Più volume» li spostano come quelli delle altre giornate. Prima diceva il nome solo, e i bottoni sembravano
        // spariti (Luca, 25/11: «Perche sparisce meno volume e più volume?»).
        java.util.Map<java.time.LocalDate, String> catalogueDays = new java.util.HashMap<>();
        boolean english = "en".equals(locale.getLanguage());
        java.text.NumberFormat oneDecimal = java.text.NumberFormat.getNumberInstance(locale);
        oneDecimal.setMaximumFractionDigits(1);
        catalogue.ofTheBlock(user.id(), open.get().goal(), weeks, programme.volumeOf(user.id()))
                .forEach((day, chosen) -> catalogueDays.put(day,
                        (english ? chosen.workout().nameEn() : chosen.workout().nameIt()) + " · " + chosen.minutes() + "'"
                                + (chosen.km() == null ? "" : " · " + oneDecimal.format(chosen.km()) + " km")));
        model.addAttribute("catalogueDays", catalogueDays);
        model.addAttribute("weeks", weeks);
        model.addAttribute("week", weeks.isEmpty() ? null : weeks.get(shown - 1));
        model.addAttribute("shown", shown);
        model.addAttribute("todayWeek", today);
        model.addAttribute("adjustments", ProgrammeAdjustment.values());
        /*
          SFOGLIANDO NON SI TORNA IN CIMA. "Passando da una settimana all'altra ricarica la pagina
          dall'inizio: no, deve mantenere la stessa posizione della schermata."

          Ogni settimana e' un link con il suo ?settimana=N - e' cosi' che ognuna ha un indirizzo che
          si puo' mandare a qualcuno, e che sfogliare funziona senza script - ma un link e' un
          caricamento di pagina, che riparte dalla cima. Chi controlla il piano prima di confermarlo
          sfoglia dodici settimane di fila, e a ogni passo si ritrovava in testa alla pagina con la
          settimana tre schermate piu' giu'.

          Quando la richiesta viene da HTMX torna il solo blocco che cambia con la settimana, e la
          pagina non si muove. Stesso indirizzo, stesso metodo, stesso modello: cambia solo quanto se
          ne rimanda indietro - come ovunque qui dentro.
        */
        return htmx != null ? "training/programme :: week" : "training/programme";
    }

    /**
     * Il feedback.
     *
     * <p>Torna sulla settimana da cui è partito, non in cima: l'atleta ha appena chiesto "meno
     * volume" guardando la settimana sette, e la cosa che vuole vedere è la settimana sette con meno
     * volume. Riportarlo alla prima renderebbe invisibile proprio l'effetto che ha chiesto.
     */
    @PostMapping("/programma/feedback")
    public String feedback(
            @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String adjustment,
            @RequestParam(required = false) String note,
            RedirectAttributes redirect) {

        int week = settimana == null ? 1 : settimana;
        var what = ProgrammeAdjustment.fromId(adjustment).orElse(ProgrammeAdjustment.NOTE_ONLY);
        boolean moved = programme.applyFeedback(currentUser.get().id(), week, what, note);

        redirect.addFlashAttribute("successKey",
                moved ? "programme.feedback.applied" : "programme.feedback.noted");
        redirect.addAttribute("settimana", week);
        return "redirect:/programma";
    }

    /**
     * Scrive il programma nell'agenda.
     *
     * <p><i>"Manca un comando per salvare e caricare il piano di allenamento."</i> Si puo' premere
     * quante volte si vuole: ogni riga scritta porta l'id del blocco, quindi risalvare sostituisce
     * invece di aggiungere. Dal 03/10 il blocco si scrive da solo quando nasce ({@code PlanCalendar}); questo
     * comando lo riscrive dopo un feedback che ha cambiato i numeri.
     *
     * <p>Torna sulla settimana da cui e' partito, non in cima: chi ha appena salvato guardando la
     * settimana sette vuole restare li' e vedere che e' andata.
     */
    @PostMapping("/programma/salva")
    public String saveToCalendar(@RequestParam(required = false) Integer settimana,
            java.util.Locale locale, RedirectAttributes redirect) {
        int written = planBook.writeTheBlock(currentUser.get().id(), locale);

        redirect.addFlashAttribute("successKey",
                written > 0 ? "programme.saved" : "programme.saved.nothing");
        if (settimana != null) {
            redirect.addAttribute("settimana", settimana);
        }
        return "redirect:/programma";
    }

    /**
     * Chiude il blocco: resta uno storico, e le sedute che doveva ancora fare escono dal calendario
     * ({@link app.myono.service.PlanBookService#close}).
     */
    @PostMapping("/programma/chiudi")
    public String close(RedirectAttributes redirect) {
        planBook.closeTheBlock(currentUser.get().id());
        redirect.addFlashAttribute("successKey", "programme.closed");
        return "redirect:/programma";
    }

    /**
     * I chilometri, da quello che l'atleta ha battuto.
     *
     * <p>La virgola vale come il punto: su un telefono italiano la tastiera numerica offre la virgola,
     * e rifiutare "28,5" vorrebbe dire rifiutare il modo in cui metà delle persone scrive un numero.
     */
    static BigDecimal number(String typed) {
        // Piu' lungo di quanto la pagina lascia scrivere non e' un numero da leggere (TextLimits).
        if (typed == null || typed.isBlank() || !TextLimits.fits(typed, TextLimits.BASELINE_KM)) {
            return null;
        }
        try {
            BigDecimal km = app.myono.dto.Decimals.parse(typed);
            // Una settimana che qualcuno corre, e che la colonna tiene: «12500» sono i metri al posto
            // dei km, e arrivava al database come un 500 con la gara gia' segnata (scan, giro 3,
            // S-187). Fuori scala e' «non detto», come il passo.
            return km.signum() >= 0 && km.compareTo(MOST_KM_A_WEEK) <= 0 ? km : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** Oltre ogni settimana di corsa possibile, e dentro {@code NUMERIC(5,1)}. */
    private static final BigDecimal MOST_KM_A_WEEK = BigDecimal.valueOf(400);

    /**
     * Il passo sul chilometro secco, da due campi a dei secondi.
     *
     * <p>DUE CAMPI E NON UNO, ed è la correzione di un difetto vero. Il campo unico aveva
     * {@code inputmode="numeric"} e il segnaposto {@code 4:45}: il tastierino che il telefono apre
     * <b>non ha i due punti</b>, quindi l'atleta ha scritto {@code 430} intendendo 4:30 e questo
     * metodo leggeva 430 secondi, cioè 7:10 al chilometro. Non un errore visibile — un programma
     * intero scritto su un passo sbagliato di due minuti e mezzo, e nessuna riga che lo dicesse.
     *
     * <p>Con due campi la forma ambigua non esiste più: non c'è niente da interpretare, quindi non
     * c'è niente da sbagliare. È il passo successivo rispetto ai chilometri con la virgola, dove si
     * accetta una seconda forma perché tutte e due si scrivono con lo stesso tastierino.
     *
     * <p>Fuori scala vale come non detto: un passo di venti minuti al chilometro o di trenta secondi
     * non è un atleta che si prepara a una gara, è un dito scivolato, e il ripiego del generatore è
     * più onesto di un programma costruito su quel numero.
     *
     * <p>Sixty seconds and more are off the scale too (23/12, a tester's «5:90»): it was read as 6:30 and the plan was
     * written on it without a word. The page stops «Avanti» on it; here it is not a pace.
     */
    static Short pace(Integer minutes, Integer seconds) {
        if (minutes == null && seconds == null) {
            return null;
        }
        if (seconds != null && (seconds < 0 || seconds > 59)) {
            return null;
        }
        int total = (minutes == null ? 0 : minutes) * 60 + (seconds == null ? 0 : seconds);
        return total >= SHORTEST_PACE && total <= LONGEST_PACE ? (short) total : null;
    }

    /** Due minuti al chilometro è il record del mondo sui 1500. Sotto, è un dito scivolato. */
    private static final int SHORTEST_PACE = 120;

    /** E oltre i dodici minuti si cammina, il che è legittimo ma non è un passo di gara. */
    private static final int LONGEST_PACE = 720;
}
