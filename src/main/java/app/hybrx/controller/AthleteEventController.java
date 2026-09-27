package app.hybrx.controller;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.EventDuration;
import app.hybrx.dto.Pages;
import app.hybrx.dto.RaceResultForm;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;

/**
 * Le date che l'atleta segna: una gara, un test, un rientro, un intervento.
 *
 * <p>Nessuna pagina sua: il modulo è il foglio «Fissa una gara o un evento»
 * ({@code fragments/athlete-events :: eventSheet}), che sta su «Gare, eventi e obiettivi» sotto il
 * comando in cima e sullo storico delle gare. La risposta a "salvato" è la pagina da cui si è
 * partiti: «Gare, eventi e obiettivi», con la data nella carta delle gare - e, per una gara o un test
 * che deve ancora arrivare, l'offerta di un programma; lo storico, per una gara già corsa segnata da
 * lì (taglio 8, D2).
 *
 * <p>Lo stesso foglio manda anche a {@code POST /programma/apri} («Costruisci il programma»): i campi
 * del passo 1 si chiamano come qui, e {@link #discipline(String)} e {@code EventDuration} li legge
 * anche {@code ProgrammeController.open}.
 *
 * <p>La data arriva legata da Spring e non parsata a mano: viene da {@code <input type="date">}, che
 * manda sempre ISO. Una data storta - che si ottiene solo scrivendola a mano nella richiesta -
 * arriva qui come {@code null} e il servizio non salva niente.
 */
@Controller
public class AthleteEventController {

    private final AthleteEventService events;
    private final app.hybrx.service.AthleteResultService results;
    private final CurrentUserProvider currentUser;
    /** Il giorno dell'atleta, non quello del server: vedi l'offerta dopo il salvataggio. */
    private final CurrentAthlete athlete;
    private final app.hybrx.util.RateLimiter rateLimiter;
    private final long eventsPerHour;

    public AthleteEventController(AthleteEventService events,
            app.hybrx.service.AthleteResultService results, CurrentUserProvider currentUser,
            CurrentAthlete athlete, app.hybrx.util.RateLimiter rateLimiter,
            @org.springframework.beans.factory.annotation.Value("${app.ratelimit.events-per-hour:30}")
                    long eventsPerHour) {
        this.events = events;
        this.results = results;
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
     * va su «Gare, eventi e obiettivi» come prima, con l'offerta.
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
            @RequestParam(required = false) String from,
            RedirectAttributes redirect) {

        java.util.UUID userId = currentUser.get().id();
        boolean fromHistory = "storico".equals(from);
        // Prima del salvataggio, perche' e' il salvataggio a scrivere la riga e a mandare la nota al
        // modello per l'embedding - che qui non sta dentro a nessuna domanda gia' contata. Senza, uno
        // script con la sessione chiamava il fornitore senza limite e faceva crescere la tabella
        // senza tetto (scan S-097). Per atleta, come il check-up. Anche lui torna da dove si e'
        // partiti: dallo storico finiva su /programma (critica al piano, R4).
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, java.time.Duration.ofHours(1))) {
            return addRefused("event.error.tooFast", fromHistory, redirect);
        }
        EventDuration duration = new EventDuration(expectedHours, expectedMinutes);
        if (!duration.readable()) {
            return addRefused("event.error.duration", fromHistory, redirect);
        }
        EventKind what = EventKind.from(kind);
        var saved = events.add(userId, eventOn, what, title, note,
                discipline(sport), startsAt, duration.inMinutes());

        if (saved.isEmpty()) {
            return addRefused("event.error.incomplete", fromHistory, redirect);
        }

        if (fromHistory && events.belongsToTheHistory(userId, eventOn, what)) {
            redirect.addFlashAttribute("successKey", "races.added");
            return "redirect:/storico/gare";
        }

        // Niente "eventSaved": nessuno lo leggeva piu'. Riapriva il riquadro dopo il salvataggio,
        // e il riquadro adesso e' un foglio - riaprirlo vuoto direbbe che non e' successo niente,
        // mentre la conferma e' la riga nuova nell'elenco (e l'offerta qui sotto, quando c'e').
        /*
          "Quando l'utente fissa una data in calendario per gara o test dobbiamo chiedergli se creare
          un piano di allenamento apposta e portarlo a questa schermata."

          SOLO GARA E TEST. Un intervento chirurgico e un rientro sono date davanti a cui non si
          costruisce niente - la prima e' una data da cui ci si allontana, la seconda un punto da cui
          si riparte piano - e offrire dodici settimane di preparazione a chi ha appena segnato
          un'operazione e' il tipo di domanda che fa chiudere l'applicazione.

          UN'OFFERTA E NON UN DIROTTAMENTO. Si torna dove si era, con una riga che propone: chi ha
          appena segnato la data di una gara puo' aver voluto solo segnarla. Portarlo di forza su un
          modulo da cinque campi che non ha chiesto e' il modo piu' rapido di fargli evitare il
          calendario la prossima volta.
        */
        /*
          E SOLO SE DEVE ANCORA ARRIVARE, da domani in poi. "Se inserisco una gara passata non deve
          trattarla come una gara futura: serve solo per metterla a storico." E nemmeno una di oggi:
          dodici settimane verso una gara che si corre stasera - o che si e' gia' corsa, come nella
          verifica del 26/09 - sono la stessa offerta sbagliata (AthleteEventView.canBePrepared). Offrire dodici settimane di preparazione
          per una gara corsa due giorni fa non e' un'offerta inutile, e' un'offerta che dice che
          l'applicazione non ha capito cosa e' appena stato scritto - e chi la legge smette di
          fidarsi anche delle volte in cui ha ragione.

          Il confronto e' con il giorno DELL'ATLETA e non con quello del server: alle 23:30 di Roma,
          per chi e' a New York, una gara di "domani" e' ancora oggi. E' la regola dell'orologio letto
          una volta sola per richiesta.
        */
        if (what != null && what.deservesAPlan() && eventOn != null
                && eventOn.isAfter(athlete.now().today())) {
            redirect.addFlashAttribute("programmeOffer", saved.get());
            // As the row keeps it, not as it came: the flash sits in the session (scan, giro 5).
            redirect.addFlashAttribute("programmeOfferTitle",
                    app.hybrx.dto.TextLimits.clip(title, app.hybrx.dto.TextLimits.EVENT_TITLE));
        }
        return "redirect:/programma#gare";
    }

    /**
     * Un foglio d'aggiunta respinto: la frase dentro al foglio, che si riapre da solo, sulla pagina da
     * cui si è partiti. Sullo storico con {@code ?aggiungi}, perché lì il foglio si apre dall'indirizzo.
     */
    private static String addRefused(String why, boolean fromHistory, RedirectAttributes redirect) {
        redirect.addFlashAttribute("eventError", why);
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
     * parlava di lui (taglio 8, D1). Da «Gare, eventi e obiettivi» cade ancora nel foglio d'aggiunta:
     * è la voce di DA-FARE §23. Una gara che non c'è più lo dice sotto la testata ({@link #gone}).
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
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String p,
            RedirectAttributes redirect) {

        int page = Pages.read(p);
        EventDuration duration = new EventDuration(expectedHours, expectedMinutes);
        if (!duration.readable()) {
            return editRefused(eventId, "event.error.duration", from, page, redirect);
        }
        var changed = events.change(currentUser.get().id(), eventId, eventOn,
                EventKind.from(kind), title, note, discipline(sport), startsAt, duration.inMinutes());

        return switch (changed) {
            case CHANGED -> backTo(from, page);
            case INCOMPLETE -> editRefused(eventId, "event.error.incomplete", from, page, redirect);
            case NOT_FOUND -> gone(from, page, redirect);
        };
    }

    /**
     * Una correzione respinta. Dallo storico riapre il foglio di quella gara con la piega della
     * correzione e la frase; da «Gare, eventi e obiettivi» la frase va nel foglio d'aggiunta, come prima
     * (la voce di DA-FARE §23: la piega della riga non ha ancora un posto per lei).
     */
    private static String editRefused(UUID eventId, String why, String from, int page,
            RedirectAttributes redirect) {
        if ("storico".equals(from)) {
            redirect.addFlashAttribute("raceError", why);
            redirect.addFlashAttribute("eventEditing", eventId);
            return "redirect:" + raceSheet(eventId, page);
        }
        redirect.addFlashAttribute("eventError", why);
        return backTo(from, page);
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
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String p,
            RedirectAttributes redirect) {

        int page = Pages.read(p);
        RaceResultForm typed = new RaceResultForm(hours, minutes, seconds, distanceKm, heartRate,
                elevation, note);
        var outcome = results.record(currentUser.get().id(), eventId, typed);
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
     * matita che porta altrove. Sullo storico con la sua pagina e l'ancora dell'elenco (taglio 8, E5).
     */
    private static String backTo(String from, int page) {
        if ("dashboard".equals(from)) {
            return "redirect:/dashboard#date-segnate";
        }
        if ("storico".equals(from)) {
            return "redirect:/storico/gare" + (page > 0 ? "?p=" + page : "") + "#elenco";
        }
        return "redirect:/programma#gare";
    }

    /**
     * La disciplina scelta nel menu, o {@code null}.
     *
     * <p>Vuota, assente o non riconosciuta significano "nessuna", non un errore: il menu ha una voce
     * vuota - ci sono tipi che una disciplina non ce l'hanno - e un nome inventato da chi scrive
     * l'indirizzo a mano non deve rifiutare il modulo, deve semplicemente non attaccare niente.
     *
     * <p>Lo usa anche {@code ProgrammeController.open}: un foglio, una lettura.
     */
    static SportType discipline(String raw) {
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
        return "dashboard".equals(from) ? backTo("programma", 0) : backTo(from, 0);
    }
}
