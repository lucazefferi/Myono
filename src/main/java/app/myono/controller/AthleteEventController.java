package app.myono.controller;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.EventDuration;
import app.myono.dto.Pages;
import app.myono.dto.RaceCourse;
import app.myono.dto.RaceResultForm;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;

/**
 * Le date che l'atleta segna: una gara, un test, un rientro, un intervento.
 *
 * <p>Nessuna pagina sua: il modulo è il foglio «Fissa una gara o un evento»
 * ({@code fragments/athlete-events :: eventSheet}), che sta su «Gare, eventi e obiettivi» sotto il
 * comando in cima e sullo storico delle gare. La risposta a "salvato" è la pagina da cui si è
 * partiti: «Gare, eventi e obiettivi», con la data nella carta delle gare - e, per una data che deve
 * ancora arrivare, il foglio «Vuoi collegarlo a un piano?» (dal 03/10: un evento si salva da solo, e
 * il piano si collega dopo, o non si collega); lo storico, per una gara già corsa segnata da lì
 * (taglio 8, D2). {@link #discipline(String)} lo legge anche il modulo «Nuovo piano».
 *
 * <p>La data arriva legata da Spring e non parsata a mano: viene da {@code <input type="date">}, che
 * manda sempre ISO. Una data storta - che si ottiene solo scrivendola a mano nella richiesta -
 * arriva qui come {@code null} e il servizio non salva niente.
 */
@Controller
public class AthleteEventController {

    private final AthleteEventService events;
    private final app.myono.service.AthleteResultService results;
    private final app.myono.service.RaceRuns raceRuns;
    private final CurrentUserProvider currentUser;
    /** Il giorno dell'atleta, non quello del server: vedi l'offerta dopo il salvataggio. */
    private final CurrentAthlete athlete;
    private final app.myono.util.RateLimiter rateLimiter;
    private final long eventsPerHour;

    public AthleteEventController(AthleteEventService events,
            app.myono.service.AthleteResultService results, app.myono.service.RaceRuns raceRuns,
            CurrentUserProvider currentUser, CurrentAthlete athlete, app.myono.util.RateLimiter rateLimiter,
            @org.springframework.beans.factory.annotation.Value("${app.ratelimit.events-per-hour:30}")
                    long eventsPerHour) {
        this.events = events;
        this.results = results;
        this.raceRuns = raceRuns;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.rateLimiter = rateLimiter;
        this.eventsPerHour = eventsPerHour;
    }

    /**
     * Ne registra una.
     *
     * <p>Se manca la data o il titolo, o la durata non si legge, la pagina torna con il foglio aperto e
     * la frase dentro, che dice cosa manca, invece di una pagina d'errore (più il limite di frequenza).
     *
     * <p><b>Si torna da dove si è partiti</b> (taglio 8, D2). Dallo storico delle gare ({@code from=storico})
     * una gara già corsa si salva e si resta sullo storico, con la frase che lo dice - la riga può
     * stare a pagina tre; un rifiuto riapre il foglio sullo storico. Tornava sempre su «Gare, eventi e
     * obiettivi», dove una gara di un anno fa non c'è: <i>«se inserisco una gara passata… serve solo per
     * metterla a storico»</i>. Una data che sullo storico non si vedrebbe - futura, di oggi, un intervento -
     * va su «Gare, eventi e obiettivi» come prima, con la domanda «Vuoi collegarlo a un piano?».
     *
     * <p><b>Dal piano</b> ({@code from=piano}, o {@code piano:<id>} da «Modifica il piano»; 24/10) si torna al piano, con la
     * gara appena segnata già scelta come obiettivo ({@code ?gara=}) e la bozza ripresa: la domanda «Vuoi collegarlo a un
     * piano?» lì è già risposta. Un rifiuto riapre il foglio sul piano ({@code ?bozza}), con la frase dentro.
     */
    @PostMapping("/events")
    public String add(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate eventOn,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) java.time.LocalTime startsAt,
            @RequestParam(required = false) String expectedMinutes,
            @RequestParam(required = false) String expectedHours,
            @RequestParam(required = false) String raceKm,
            @RequestParam(required = false) String raceClimb,
            @RequestParam(required = false) String place,
            @RequestParam(required = false) String from,
            RedirectAttributes redirect) {

        java.util.UUID userId = currentUser.get().id();
        boolean fromHistory = "storico".equals(from);
        java.util.Optional<String> plan = SchedulePlanController.returnFrom(from);
        // Prima del salvataggio, perche' e' il salvataggio a scrivere la riga e a mandare la nota al
        // modello per l'embedding - che qui non sta dentro a nessuna domanda gia' contata. Senza, uno
        // script con la sessione chiamava il fornitore senza limite e faceva crescere la tabella
        // senza tetto (scan S-097). Per atleta, come il check-up. Anche lui torna da dove si e'
        // partiti: dallo storico finiva su /programma (critica al piano, R4).
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, java.time.Duration.ofHours(1))) {
            return addRefused("event.error.tooFast", fromHistory, plan, redirect);
        }
        EventDuration duration = new EventDuration(expectedHours, expectedMinutes);
        if (!duration.readable()) {
            return addRefused("event.error.duration", fromHistory, plan, redirect);
        }
        RaceCourse course = RaceCourse.typed(raceKm, raceClimb, place);
        if (course == null) {
            return addRefused("event.error.course", fromHistory, plan, redirect);
        }
        EventKind what = EventKind.from(kind);
        // Una gara dice il suo sport (M6, 01/11): senza, valeva come una corsa per tutti - la vigilia, il giorno dopo, la
        // corsa all'ora della gara - e una gara di nuoto spostava le corse. Il campo lo chiede lo script; questo e' il confine.
        if (what == EventKind.RACE && discipline(sport) == null) {
            return addRefused("event.error.sport", fromHistory, plan, redirect);
        }
        var saved = events.add(userId, eventOn, what, title, note,
                discipline(sport), startsAt, duration.inMinutes(), course);

        if (saved.isEmpty()) {
            return addRefused("event.error.incomplete", fromHistory, plan, redirect);
        }

        if (plan.isPresent()) {
            return "redirect:" + plan.get() + "?gara=" + saved.get();
        }

        if (fromHistory && events.belongsToTheHistory(userId, eventOn, what)) {
            redirect.addFlashAttribute("successKey", "races.added");
            return "redirect:/storico/gare";
        }

        /*
          «VUOI COLLEGARLO A UN PIANO?» (Luca, 03/10): «ogni volta che l'utente crea un nuovo evento o un nuovo piano,
          gli deve venire chiesto se vuole collegarli tra di loro o no». Era un'offerta in una riga, «Vuoi un
          programma per questa gara?», solo dopo una gara o un test; adesso e' il foglio di «Gare, eventi e obiettivi»
          (fragments/athlete-events :: eventLinkSheet), dopo ogni data che deve ancora arrivare, di qualunque tipo:
          un piano di rientro si collega a un rientro come un piano verso una gara alla sua gara.

          UNA DOMANDA E NON UN DIROTTAMENTO: si torna dove si era, e «No» e' una delle tre risposte. Chi ha appena
          segnato una data puo' aver voluto solo segnarla.

          E SOLO SE DEVE ANCORA ARRIVARE, oggi compreso, nel giorno DELL'ATLETA: una data passata «serve solo per
          metterla a storico», e chiedere di prepararla direbbe che l'applicazione non ha capito cosa e' appena
          stato scritto. Il nome nel flash e' quello che la riga tiene: il flash sta nella sessione (giro 5).
        */
        if (eventOn != null && !eventOn.isBefore(athlete.now().today())) {
            redirect.addFlashAttribute("linkEvent", saved.get());
            redirect.addFlashAttribute("linkEventKind", what.messageSuffix());
            redirect.addFlashAttribute("linkEventTitle",
                    app.myono.dto.TextLimits.clip(title, app.myono.dto.TextLimits.EVENT_TITLE));
        }
        return "redirect:/programma#gare";
    }

    /**
     * Un foglio d'aggiunta respinto: la frase dentro al foglio, che si riapre da solo, sulla pagina da
     * cui si è partiti. Sullo storico con {@code ?aggiungi}, perché lì il foglio si apre dall'indirizzo; sul piano con
     * {@code ?bozza}, che riprende quello che si stava scrivendo.
     */
    private static String addRefused(String why, boolean fromHistory, java.util.Optional<String> plan,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("eventError", why);
        if (plan.isPresent()) {
            return "redirect:" + plan.get() + "?bozza=1#event-sheet";
        }
        return fromHistory ? "redirect:/storico/gare?aggiungi=true#event-sheet" : "redirect:/programma#gare";
    }

    /**
     * Ne corregge una.
     *
     * <p><b>Chiesto così:</b> <i>"gli eventi pianificati devono essere modificabili e/o
     * eliminabili"</i>. Si poteva solo togliere e riscrivere, che per una data sbagliata di un
     * giorno è battere di nuovo tutto — e per chi la corregge dal calendario del mese, dove si arriva
     * proprio perché la data non torna, è il doppio del lavoro nel momento peggiore.
     *
     * <p>Un id che non è di questo atleta non cambia niente: il servizio cerca per id <em>e</em> per
     * atleta, come ogni cosa qui dentro.
     *
     * <p><b>Un rifiuto dallo storico torna nel foglio di quella gara</b>, con la piega della correzione
     * aperta e la frase dentro ({@code raceError}): apriva il foglio d'aggiunta con una frase che non
     * parlava di lui (taglio 8, D1). Da «Gare, eventi e obiettivi», dal 24/10, nel foglio che corregge
     * quella data. Una gara che non c'è più lo dice sotto la testata ({@link #gone}).
     *
     * <p><b>E nel foglio di una gara già fatta salva anche com'è andata</b> (26/10, Luca, «Fai a»): un salva solo, in
     * fondo. Erano due moduli con due bottoni, e il tempo scritto con il salva in fondo non si salvava. I campi del
     * risultato arrivano con {@code withResult} solo se la loro piega è stata aperta (athlete-events ::
     * resultInTheSheet): precompilati com'erano, cambiare il nome della gara avrebbe scritto come risultato la corsa
     * dell'orologio che l'atleta non ha guardato. La nota del risultato si chiama {@code resultNote}, perché la data
     * ha la sua {@code note}. <b>Un risultato illeggibile non scrive niente</b>, nemmeno la data: si guarda prima, e il
     * foglio torna aperto con la piega, la frase e i valori come scritti. <b>Lo stesso sullo storico</b> (26/10, Luca:
     * «Fallo»): il foglio di una gara corsa manda qui il risultato, sempre ({@code withResult}, perche' li' e' la domanda
     * aperta), e la data dalla sua piega; il rifiuto torna al foglio di quella gara.
     */
    @PostMapping("/events/{eventId}")
    public String edit(@PathVariable UUID eventId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate eventOn,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) java.time.LocalTime startsAt,
            @RequestParam(required = false) String expectedMinutes,
            @RequestParam(required = false) String expectedHours,
            @RequestParam(required = false) String raceKm,
            @RequestParam(required = false) String raceClimb,
            @RequestParam(required = false) String place,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String p,
            @RequestParam(required = false) String withResult,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String heartRate,
            @RequestParam(required = false) String elevation,
            @RequestParam(required = false) String resultNote,
            @RequestParam(required = false) String run,
            @RequestParam(required = false) String splitMinutes,
            @RequestParam(required = false) String splitSeconds,
            @RequestParam(required = false) String squatKg,
            @RequestParam(required = false) String squatReps,
            @RequestParam(required = false) String benchKg,
            @RequestParam(required = false) String benchReps,
            @RequestParam(required = false) String deadliftKg,
            @RequestParam(required = false) String deadliftReps,
            RedirectAttributes redirect) {

        int page = Pages.read(p);
        EventDuration duration = new EventDuration(expectedHours, expectedMinutes);
        if (!duration.readable()) {
            return editRefused(eventId, "event.error.duration", from, page, redirect);
        }
        RaceCourse course = RaceCourse.typed(raceKm, raceClimb, place);
        if (course == null) {
            return editRefused(eventId, "event.error.course", from, page, redirect);
        }
        // The sheet of a race already run sends its result and not these: what it does not say stays.
        boolean said = raceKm != null || raceClimb != null || place != null;
        RaceResultForm result = "1".equals(withResult)
                ? new RaceResultForm(hours, minutes, seconds, distanceKm, heartRate, elevation, resultNote)
                : null;
        // Quello che un test misura in più (03/11): il secondo tempo del nuoto, le alzate del test di forza.
        app.myono.dto.TestResultForm test = new app.myono.dto.TestResultForm(splitMinutes, splitSeconds, squatKg,
                squatReps, benchKg, benchReps, deadliftKg, deadliftReps);
        if (result != null && (!result.readable() || !test.readable())) {
            redirect.addFlashAttribute("resultTyped",
                    new RaceResultForm.Refused(eventId, "result.error.shape", result.forTheFlash()));
            redirect.addFlashAttribute("eventEditing", eventId);
            rememberTheCalendar(from, redirect);
            // Dallo storico il foglio di quella gara, che dal 26/10 manda anche il risultato da qui.
            return "storico".equals(from) ? "redirect:" + raceSheet(eventId, page)
                    : backTo("dashboard".equals(from) || calendarMonth(from) != null ? "programma" : from, page);
        }
        UUID userId = currentUser.get().id();
        var changed = events.change(userId, eventId, eventOn,
                EventKind.from(kind), title, note, discipline(sport), startsAt, duration.inMinutes(), said ? course : null);
        // Il risultato dopo la data, con il tipo appena salvato: una gara diventata «Intervento» non ne chiede uno, e il
        // servizio lo lascia (NOT_FOUND). La corsa dell'orologio scelta, come in recordResult, solo con il risultato scritto.
        // Una data passata non si corregge (04/11), ma com'è andata sì: il foglio di una gara corsa manda solo il risultato,
        // e il servizio risponde PAST alla data. Allora si scrive il risultato e basta.
        boolean pastWithAResult = changed == app.myono.service.AthleteEventService.Change.PAST && result != null;
        if ((changed == app.myono.service.AthleteEventService.Change.CHANGED || pastWithAResult) && result != null
                && results.record(userId, eventId, result, test) == app.myono.service.AthleteResultService.Outcome.WRITTEN
                && run != null) {
            raceRuns.choose(userId, eventId, run);
        }
        if (pastWithAResult) {
            return backTo(from, page);
        }

        return switch (changed) {
            case CHANGED -> backTo(from, page);
            case INCOMPLETE -> editRefused(eventId, "event.error.incomplete", from, page, redirect);
            case NO_SPORT -> editRefused(eventId, "event.error.sport", from, page, redirect);
            case NOT_FOUND -> gone(from, page, redirect);
            case PAST -> editRefused(eventId, "event.error.past", from, page, redirect);
        };
    }

    /**
     * Una correzione respinta. Dallo storico riapre il foglio di quella gara con la piega della
     * correzione e la frase; da «Gare, eventi e obiettivi», dal 24/10, il foglio che corregge quella data
     * (athlete-events :: eventEditSheet), con la frase in cima. Prima la frase andava nel foglio
     * d'aggiunta, che non parlava di quella gara: la piega della riga non aveva un posto per lei.
     */
    private static String editRefused(UUID eventId, String why, String from, int page,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("raceError", why);
        redirect.addFlashAttribute("eventEditing", eventId);
        if ("storico".equals(from)) {
            return "redirect:" + raceSheet(eventId, page);
        }
        // La home e il calendario non hanno il foglio che corregge: il rifiuto torna dove il foglio c'e', con il ritorno.
        if (calendarMonth(from) != null) {
            rememberTheCalendar(from, redirect);
            return backTo("programma", page);
        }
        return backTo("dashboard".equals(from) ? "programma" : from, page);
    }

    /**
     * Una gara che non c'è più - tolta in un'altra scheda, o un id non suo: la stessa frase, sotto la
     * testata della pagina da cui si è partiti, su tutte e due le pagine. Prima un risultato su una gara
     * tolta, da «Gare, eventi e obiettivi», tornava con {@code ?risultato=} di una riga che non c'era: nessuna
     * frase da nessuna parte (critica al piano, E4).
     */
    private static String gone(String from, int page, RedirectAttributes redirect) {
        redirect.addFlashAttribute("raceGone", Boolean.TRUE);
        return "storico".equals(from)
                ? "redirect:/storico/gare" + (page > 0 ? "?p=" + page : "")
                : "redirect:/programma#gare";
    }

    /** Il foglio di una gara sullo storico, alla sua pagina e alla sua ancora. */
    private static String raceSheet(UUID eventId, int page) {
        return "/storico/gare?risultato=" + eventId + (page > 0 ? "&p=" + page : "") + "#race-" + eventId;
    }

    /**
     * Registra com'è andata.
     *
     * <p><b>Un rifiuto non scrive niente, e torna com'era scritto</b> (taglio 8, D7): le tre caselle, i
     * km, la frequenza e il dislivello arrivano al servizio come scritti ({@link RaceResultForm}), e se
     * uno non ha la sua forma niente si scrive e il modulo torna aperto, con la frase e i valori, nel
     * foglio di quella gara sullo storico o nella sua piega su «Gare, eventi e obiettivi» - legati alla
     * gara, e a nessun'altra. Era «nessun campo può rifiutarlo: illeggibile vuol dire non l'ha detto», e
     * un numero illeggibile cancellava quello che c'era, in silenzio. Il {@code pattern} della pagina fa
     * sì che dal telefono il rifiuto non arrivi quasi mai.
     *
     * <p>Una gara che non c'è più - o non è di questo atleta, o non chiede un risultato - lo dice sotto la
     * testata ({@link #gone}): apriva il foglio d'aggiunta con «Servono il giorno e il nome» (D1).
     */
    @PostMapping("/events/{eventId}/result")
    public String recordResult(@PathVariable UUID eventId,
            @RequestParam(required = false) String hours,
            @RequestParam(required = false) String minutes,
            @RequestParam(required = false) String seconds,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String heartRate,
            @RequestParam(required = false) String elevation,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String run,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String p,
            @RequestParam(required = false) String splitMinutes,
            @RequestParam(required = false) String splitSeconds,
            @RequestParam(required = false) String squatKg,
            @RequestParam(required = false) String squatReps,
            @RequestParam(required = false) String benchKg,
            @RequestParam(required = false) String benchReps,
            @RequestParam(required = false) String deadliftKg,
            @RequestParam(required = false) String deadliftReps,
            RedirectAttributes redirect) {

        int page = Pages.read(p);
        RaceResultForm typed = new RaceResultForm(hours, minutes, seconds, distanceKm, heartRate,
                elevation, note);
        UUID userId = currentUser.get().id();
        var outcome = results.record(userId, eventId, typed, new app.myono.dto.TestResultForm(splitMinutes,
                splitSeconds, squatKg, squatReps, benchKg, benchReps, deadliftKg, deadliftReps));
        // La corsa dell'orologio scelta nel foglio (04/10): solo quando il foglio la chiede - un modulo
        // che non manda «run» non tocca la scelta che c'e' - e solo con il risultato scritto, perche' un
        // rifiuto non scrive niente.
        if (outcome == app.myono.service.AthleteResultService.Outcome.WRITTEN && run != null) {
            raceRuns.choose(userId, eventId, run);
        }
        /*
          SALVATO, IL MODULO SI CHIUDE. "Dopo aver salvato, il form deve chiudersi." Si tornava con
          `?risultato=<id>`, che e' il parametro con cui l'avviso in home APRE il modulo: usato anche
          dopo il salvataggio, riapriva sui propri numeri appena scritti quello che era appena stato
          chiuso - e la conferma sembrava una domanda ripetuta.

          E la conferma adesso c'e' gia': il risultato e' scritto sulla riga della gara. Quello che
          si e' appena salvato si vede, ed e' la forma piu' breve di "e' andata bene".

          Riaperto invece quando il salvataggio NON e' passato: li' l'errore sta dentro al modulo, e
          lasciarlo chiuso vorrebbe dire dire "manca qualcosa" senza mostrare dove.

          Si resta sulla pagina da cui si stava scrivendo, e sulla stessa pagina dell'elenco: dalla
          pagina 2 dello storico si tornava alla prima, dove la riga appena scritta non si vede (E5).
        */
        return switch (outcome) {
            case WRITTEN -> backTo(from, page);
            case NOT_FOUND -> gone(from, page, redirect);
            case UNREADABLE -> {
                redirect.addFlashAttribute("resultTyped",
                        new RaceResultForm.Refused(eventId, "result.error.shape", typed.forTheFlash()));
                yield "storico".equals(from)
                        ? "redirect:" + raceSheet(eventId, page)
                        : "redirect:/programma?risultato=" + eventId + "#gare";
            }
        };
    }

    /**
     * La toglie.
     *
     * <p>Un id che non è di questo atleta non cambia niente e non dice niente in particolare: non
     * c'è nessuna risposta da indovinare, e dire "non esiste" direbbe a chi prova che l'altra metà
     * delle volte esisteva.
     */
    @PostMapping("/events/{eventId}/delete")
    public String remove(@PathVariable UUID eventId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String p) {
        events.remove(currentUser.get().id(), eventId);
        /*
          DOVE SI TORNA E' DOVE SI E' PREMUTO. Le gare si eliminano da tre posti - la riga sotto la
          settimana sulla home, il recap di «Gare, eventi e obiettivi» e lo storico - e rimandare sempre alla
          home vuol dire che chi stava facendo pulizia fra i piani si ritrova altrove dopo ogni riga
          tolta.

          UN VALORE NOTO E NON UN INDIRIZZO. Il parametro dice "da quale pagina", e questa funzione
          traduce; accettare un indirizzo e rimandarci sopra sarebbe un redirect aperto - chiunque
          potrebbe far atterrare l'atleta dove vuole con un collegamento che sembra nostro.

          L'ancora e' quella dell'elenco, non la cima: "quando elimino qualcosa non deve riportarmi
          in cima alla schermata". Sulla home sono le date sotto la settimana (#date-segnate), un
          elemento che c'e' anche quando la data tolta era l'ultima: un'ancora che sparisse con lei
          riporterebbe in cima proprio nel caso che la frase descrive. Sullo storico e' #elenco,
          alla pagina da cui si e' premuto: tornava alla prima (taglio 8, E5).
        */
        return backTo(from, Pages.read(p));
    }

    /**
     * Dove si torna dopo aver toccato una data: la pagina da cui si è premuto.
     *
     * <p><b>Un valore noto e non un indirizzo.</b> Il parametro dice «da quale pagina», e questo
     * metodo traduce; accettare un indirizzo e rimandarci sopra sarebbe un redirect aperto.
     *
     * <p>In un posto solo perché lo chiedono in quattro — la X che toglie la data, la correzione, il
     * risultato e «Modifica» che apre il modulo — e due elenchi di pagine conosciute divergono al primo
     * che se ne tocca uno: «storico» aggiunto a una delle due liste vorrebbe dire una X che torna e una
     * matita che porta altrove. Sullo storico con la sua pagina e l'ancora dell'elenco (taglio 8, E5). Dal calendario del
     * mese ({@code calendario:N}, 13/11) al calendario, sul mese da cui si era partiti ({@link #calendarMonth}).
     */
    private static String backTo(String from, int page) {
        Integer month = calendarMonth(from);
        if (month != null) {
            return "redirect:" + calendar(month);
        }
        if ("dashboard".equals(from)) {
            return "redirect:/dashboard#date-segnate";
        }
        if ("storico".equals(from)) {
            return "redirect:/storico/gare" + (page > 0 ? "?p=" + page : "") + "#elenco";
        }
        return "redirect:/programma#gare";
    }

    /** Il valore di {@code from} di una data toccata nel calendario del mese, seguito dal mese: {@code calendario:2}. */
    static final String CALENDAR = "calendario";

    /**
     * Il mese del calendario da cui si è toccata una data, o {@code null} se non si viene dal calendario (13/11, Luca: <i>«cliccando
     * in test dal calendario mensile se torno indietro mi deve riportare al calendario non a quella schermata delle gare»</i>).
     * Il foglio che corregge la data sta su «Gare, eventi e obiettivi», e da lì si tornava sempre alle gare. Un valore noto
     * e non un indirizzo, come gli altri: un numero, e dentro il limite del calendario; uno illeggibile è il mese di oggi.
     */
    static Integer calendarMonth(String from) {
        if (from == null || !(from.equals(CALENDAR) || from.startsWith(CALENDAR + ":"))) {
            return null;
        }
        if (from.length() == CALENDAR.length()) {
            return 0;
        }
        try {
            int month = Integer.parseInt(from.substring(CALENDAR.length() + 1));
            return Math.max(-PlannedSessionController.FURTHEST_MONTH, Math.min(PlannedSessionController.FURTHEST_MONTH, month));
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    /** Il calendario del mese, sul mese da cui si era partiti. */
    static String calendar(int month) {
        return "/planned" + (month == 0 ? "" : "?mese=" + month) + "#mese";
    }

    /**
     * Il foglio della data che si riapre su «Gare, eventi e obiettivi» - aperto dal calendario, o rifiutato - porta con sé
     * il ritorno al calendario: la X e il salvataggio tornano lì (fragments/athlete-events :: eventEditSheet).
     */
    private static void rememberTheCalendar(String from, RedirectAttributes redirect) {
        Integer month = calendarMonth(from);
        if (month != null) {
            redirect.addFlashAttribute("eventReturn", CALENDAR + ":" + month);
            redirect.addFlashAttribute("eventReturnTo", calendar(month));
        }
    }

    /**
     * La disciplina scelta nel menu, o {@code null}.
     *
     * <p>Vuota, assente o non riconosciuta significano "nessuna", non un errore: il menu ha una voce
     * vuota - ci sono tipi che una disciplina non ce l'hanno - e un nome inventato da chi scrive
     * l'indirizzo a mano non deve rifiutare il modulo, deve semplicemente non attaccare niente.
     */
    private static SportType discipline(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return SportType.valueOf(raw.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /**
     * Una data aperta in correzione, sulla pagina da cui si è chiesta.
     *
     * <p><b>Atterra su «Gare, eventi e obiettivi»</b>, che è la pagina dedicata. Atterrava sulla
     * home, perché lì stava il modulo; è stato tolto di là — <i>"ora apre il form in homepage e non
     * va bene, deve rimandare alla sezione dedicata"</i> — e adesso la riga si apre di qua. Ci si
     * arriva da una casella del calendario del mese — <i>"anche toccando dal calendario del mese deve
     * aprirmi un form per modificare o cancellare un evento"</i> — e l'unica cosa che serve è dire
     * alla pagina quale riga aprire.
     *
     * <p>L'id viaggia come parametro e non come percorso perché non è una risorsa diversa: è la
     * stessa pagina, con una riga aperta. E <b>quale</b> pagina lo dice {@code from}, tradotto da
     * {@link #backTo(String, int)}: dallo storico delle gare si torna nello storico, perché il modulo
     * di correzione se lo porta la riga e la riga è già lì.
     *
     * <p><b>Tranne la home.</b> Dal 26/09 la riga della home (sotto la settimana, mock 01) non ha
     * più il modulo: un tocco lì si apre qui, sulla pagina dedicata, con la riga aperta — la
     * richiesta del 21/09, alla lettera. La X della stessa riga invece torna sulla home: è un
     * comando della home, e lo dice {@code backTo}.
     */
    @GetMapping("/events")
    public String open(@RequestParam(required = false) UUID edit,
            @RequestParam(required = false) String from, RedirectAttributes redirect) {
        if (edit != null) {
            redirect.addFlashAttribute("eventEditing", edit);
        }
        // Dal calendario il foglio si apre qui, dove c'è, e si ricorda da dove si era partiti.
        if (calendarMonth(from) != null) {
            rememberTheCalendar(from, redirect);
            return backTo("programma", 0);
        }
        return "dashboard".equals(from) ? backTo("programma", 0) : backTo(from, 0);
    }
}
