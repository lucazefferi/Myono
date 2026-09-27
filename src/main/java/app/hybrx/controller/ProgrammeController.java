package app.hybrx.controller;

import app.hybrx.dto.TextLimits;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.model.EventKind;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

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
    private final MacroCycleService cycles;
    private final CurrentAthlete athlete;
    private final CurrentUserProvider currentUser;
    private final PlannedSessionService planned;
    private final AthleteEventService events;
    private final app.hybrx.service.AthleteResultService results;
    /** Per dare un nome alla gara quando l'atleta non gliene ha dato uno: vedi open(). */
    private final org.springframework.context.MessageSource messages;
    /** Il secchio di {@code POST /events}, lo stesso: vedi open(). */
    private final app.hybrx.util.RateLimiter rateLimiter;
    private final long eventsPerHour;

    public ProgrammeController(ProgrammeService programme, MacroCycleService cycles,
            CurrentAthlete athlete, CurrentUserProvider currentUser,
            PlannedSessionService planned, AthleteEventService events,
            app.hybrx.service.AthleteResultService results,
            org.springframework.context.MessageSource messages,
            app.hybrx.util.RateLimiter rateLimiter,
            @org.springframework.beans.factory.annotation.Value("${app.ratelimit.events-per-hour:30}")
                    long eventsPerHour) {
        this.messages = messages;
        this.rateLimiter = rateLimiter;
        this.eventsPerHour = eventsPerHour;
        this.programme = programme;
        this.cycles = cycles;
        this.athlete = athlete;
        this.currentUser = currentUser;
        this.planned = planned;
        this.events = events;
        this.results = results;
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
            @RequestParam(required = false) java.util.UUID evento,
            @RequestParam(required = false) String aggiungi,
            @RequestParam(required = false) java.util.UUID risultato,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        var user = currentUser.get();
        model.addAttribute("generatorOn", programme.isAvailable());

        var locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        var open = programme.view(user.id(), locale);
        model.addAttribute("cycle", open.orElse(null));
        /*
          I PIANI, IN TUTTI E DUE I RAMI DELLA PAGINA.

          "Piu' piani di allenamento generano piu' allenamenti che si sovrappongono agli altri."

          Chi non ha un blocco aperto e' esattamente la persona che ha bisogno di vedere l'elenco: i
          piani che gli riempiono il calendario sono tutti abbandonati, e quando la pagina era il
          modulo e basta dei due programmi sovrapposti non si vedeva traccia. Messo prima del ramo,
          non dentro: un addAttribute dimenticato in uno dei due e' una pagina che funziona a meta' e
          nessun errore.
        */
        model.addAttribute("plans", programme.plans(user.id(), locale));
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
        model.addAttribute("races", races);
        // I risultati gia' registrati, in una query sola per tutta la pagina: il modulo di ogni
        // gara passata si riapre con dentro quello che c'era, e una query per riga qui sarebbe la
        // forma che arriva in produzione sembrando a posto.
        model.addAttribute("results", results.byEvent(user.id(),
                races.stream().map(app.hybrx.dto.AthleteEventView::id).toList()));
        /*
          LE GARE DI OGGI GIA' FINITE, che la riga tratta come passate: il tempo o «senza tempo» e il
          modulo del risultato al tocco. Fino al 26/09 decideva il giorno, e la sera della gara la
          riga diceva «Modifica», il tempo appena scritto non si vedeva, e ?risultato= apriva il
          modulo anche alle nove del mattino, prima della partenza (verifiche del 26/09). Il momento
          e' quello di tutta la richiesta, e la fine la conta AthleteEvent.endOf - lo stesso conto
          con cui la home comincia a chiedere «Com'e' andata?».
        */
        java.time.LocalDateTime moment = athlete.now().moment().toLocalDateTime();
        model.addAttribute("endedToday", races.stream()
                .filter(race -> race.isToday() && race.hasEndedBy(moment))
                .map(app.hybrx.dto.AthleteEventView::id)
                .collect(java.util.stream.Collectors.toSet()));

        if (open.isEmpty()) {
            /*
              QUANTI PASSI HA IL FOGLIO. «Fissa una gara o un evento» e' un foglio solo: il passo 1
              segna la data, i passi 2 e 3 costruiscono il programma, e ci sono solo dove un programma
              si puo' aprire - il generatore acceso e nessun blocco aperto, cioe' qui. Una parola sola
              per il template: un foglio che lo decidesse da se' guardando generatorOn e cycle
              scriverebbe la condizione una seconda volta, e lo storico delle gare, che non ha ne'
              l'uno ne' l'altro, sbaglierebbe per primo.
            */
            boolean planSteps = programme.isAvailable();
            model.addAttribute("planSteps", planSteps);
            if (!planSteps) {
                return "training/programme";
            }
            model.addAttribute("goals", RaceGoal.values());
            /*
              Quali dei cinque tipi aprono un programma, per app.js: con uno di questi il foglio ha
              tre passi, con gli altri il solo «Fissa la data». La regola vive in
              EventKind.deservesAPlan() e da li' esce: scritta una seconda volta nello script sarebbe
              la meta' che il giorno in cui cambia resta indietro, e la meta' che resta indietro e'
              sempre quella che nessuno guarda. Il server decide comunque per conto suo, in open().
            */
            model.addAttribute("planKinds", java.util.Arrays.stream(EventKind.values())
                    .filter(EventKind::deservesAPlan)
                    .map(Enum::name)
                    .collect(java.util.stream.Collectors.joining(",")));
            /*
              "Se ho gia' una settimana programmata deve chiedermi se partire da quella o dalla fine
              di quella settimana."

              LA DOMANDA COMPARE SOLO SE C'E' QUALCOSA DA PERDERE. Chi apre la pagina con la
              settimana vuota non ha niente da salvaguardare, e chiedergli da dove partire e' una
              scelta fra una risposta giusta e una identica: un modulo che fa domande inutili si
              impara a compilarlo senza leggerle, ed e' cosi' che poi si sbaglia quella che conta.
            */
            model.addAttribute("weekAlreadyPlanned",
                    !planned.thisWeek(user.id()).isEmpty());
            model.addAttribute("weekdays", app.hybrx.dto.WeekdayChoice.week(locale));
            /*
              Arrivato dal calendario: la data e il nome della gara sono gia' noti, e il foglio si
              apre al passo 2 con dentro quelli invece che con un ripiego. Chiedere di nuovo una data
              che l'applicazione ha appena salvato non e' solo lavoro doppio - e' il modo in cui la
              gara segnata e la gara preparata diventano due giorni diversi.

              SOLO UNA GARA O UN TEST, E NON ANCORA CORSA: AthleteEventView.canBePrepared, la regola
              dell'offerta «Preparala». Un ?evento= di un rientro apriva il foglio su un passo senza
              il tipo scelto e senza un comando per fissarlo; uno di una gara passata lo apriva su un
              giorno che «Costruisci» rifiuta sempre, e il rifiuto tornava allo stesso ?evento=, cioe'
              allo stesso foglio con lo stesso errore. L'offerta non genera nessuno dei due indirizzi,
              quindi arrivano cosi' solo da un link vecchio o scritto a mano, e valgono come nessuno.

              UNA VARIABILE E UN addAttribute SOLO, e non e' pulizia. La prima stesura ne faceva due:
              la data della gara, e subito sotto il ripiego a dodici settimane - che la cancellava,
              ogni volta, proprio nel caso che quelle righe esistono per servire. Nessun test se ne
              e' accorto perche' guardavano il template, dove le due righe non si vedono. Con un
              valore solo il ripiego non puo' piu' passare davanti a niente.
            */
            var race = events.view(user.id(), evento, athlete.now().today())
                    .filter(app.hybrx.dto.AthleteEventView::canBePrepared);
            race.ifPresent(found -> model.addAttribute("fromEvent", found));
            // Dodici settimane da lunedì prossimo: è la durata che l'atleta ha nominato, e serve
            // solo a riempire il campo quando non c'è una gara da cui prenderla - la data resta sua,
            // e con lei tutta la periodizzazione.
            model.addAttribute("suggestedRace", race
                    .map(found -> found.eventOn())
                    .orElseGet(() -> athlete.now().today().plusWeeks(12).with(DayOfWeek.SUNDAY)));
            return "training/programme";
        }

        List<app.hybrx.dto.WeekProgramme> weeks = programme.programme(user.id());
        int today = programme.weekNumberOn(user.id(), athlete.now().today());
        int wanted = settimana == null ? today : settimana;
        // "Visionabili una ad una." Il numero arriva dall'indirizzo, quindi fuori intervallo non e'
        // un errore da segnalare: e' una freccia premuta una volta di troppo, e la risposta giusta
        // e' la prima o l'ultima (AWeekTooFarGivesTheFirstOrTheLastTest).
        int shown = Math.max(1, Math.min(weeks.size(), wanted));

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
     * «Costruisci il programma»: segna la data e apre il blocco. La periodizzazione esce da qui e da
     * due date.
     *
     * <p><b>Lo manda il foglio «Fissa una gara o un evento»</b>, lo stesso che con «Salva la data» e
     * «Fissa la data» manda a {@code POST /events}: i campi del passo 1 hanno i nomi di quello, e si
     * leggono con le stesse due funzioni ({@link AthleteEventController#discipline(String)},
     * {@code EventDuration}). Il vecchio modulo del programma aveva
     * nomi suoi - {@code raceOn}, {@code raceName} - e perdeva disciplina, ora, durata e nota. Nessun
     * alias per i nomi vecchi: li mandava solo quel modulo, e il modulo non c'e' piu'.
     *
     * <p><b>Ogni errore torna nel foglio</b> ({@code eventError}, che lo riapre da solo), e quando si
     * arrivava da una gara gia' segnata con {@code ?evento}, cosi' il foglio si riapre su quella gara
     * invece che vuoto. {@code programmeError} resta a {@link #deletePlan}, che e' un errore della
     * pagina.
     *
     * <p><b>Conta nel limite di {@code /events}</b>, nello stesso secchio: da qui si scrive la stessa
     * riga. E arrivando da una gara gia' segnata ({@code eventId}) il giorno e il tipo sono quelli
     * della sua riga, non quelli della richiesta.
     */
    @PostMapping("/programma/apri")
    public String open(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate eventOn,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) java.time.LocalTime startsAt,
            @RequestParam(required = false) String expectedHours,
            @RequestParam(required = false) String expectedMinutes,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String goal,
            @RequestParam(required = false) Short daysPerWeek,
            @RequestParam(required = false) String baselineKm,
            @RequestParam(required = false) Integer paceMin,
            @RequestParam(required = false) Integer paceSec,
            @RequestParam(required = false) String start,
            @RequestParam(required = false) java.util.UUID eventId,
            @RequestParam(required = false) List<String> off,
            RedirectAttributes redirect) {

        /*
          IL LIMITE DI /events, LO STESSO SECCHIO. Questo indirizzo legge tutti i campi di /events, e
          con un rientro, un intervento o «altro» fa la stessa scrittura - una riga in athlete_events,
          e la sua nota verso l'embedding - senza nessun limite: trentacinque invii di seguito con la
          sessione di un atleta lasciavano trentacinque righe, e /events rispondeva ancora perche' il
          suo secchio nessuno l'aveva toccato. E' la crescita senza tetto di S-097 da una seconda
          porta. Contato prima di tutto, come la', e un secchio solo per le due porte: due secchi
          sarebbero il doppio del limite. Conta anche il programma: apre un blocco e segna una data.
        */
        if (!rateLimiter.tryConsumeFor(currentUser.get().id(), "events", eventsPerHour,
                java.time.Duration.ofHours(1))) {
            redirect.addFlashAttribute("eventError", "event.error.tooFast");
            return "redirect:/programma";
        }

        /*
          UNA GARA GIA' SEGNATA DICE LEI IL GIORNO E IL TIPO. L'id che arriva dalla richiesta vale
          solo se la gara e' dell'atleta - un id altrui e' come se non fosse arrivato niente, e la
          gara si segna (audit di sicurezza di settembre 2026, B-1) - e solo se si puo' preparare,
          con la regola di GET /programma?evento= (AthleteEventView.canBePrepared). Il blocco l'id
          non lo tiene piu': nessuno lo leggeva (scan S-164).

          Il giorno si rilegge dalla riga e non da eventOn: la sola lettura della data era solo nel
          browser, e una richiesta con l'id della gara del 20/12 e il 14 febbraio apriva dodici
          settimane verso il 14 febbraio senza segnare niente - la gara risultava gia' segnata. Cioe'
          un programma verso una gara che per il resto dell'applicazione non esiste.

          Letto qui, prima dei rifiuti, perche' un rifiuto riporta il foglio sulla stessa gara.
        */
        var race = events.view(currentUser.get().id(), eventId, athlete.now().today())
                .filter(app.hybrx.dto.AthleteEventView::canBePrepared);
        LocalDate day = race.map(app.hybrx.dto.AthleteEventView::eventOn).orElse(eventOn);

        if (day == null) {
            redirect.addFlashAttribute("eventError", "programme.error.incomplete");
            return "redirect:/programma";
        }

        /*
          CHE COS'E' QUESTA DATA, e quindi se c'e' un programma da aprire.

          "L'utente deve anche potersi preparare per un rientro nella corsa, un intervento o
          qualsiasi altra cosa." Le opzioni sono i cinque EventKind, ma solo gara e test aprono
          dodici settimane: davanti alle altre tre non ci si allena - un intervento e' una data da
          cui ci si allontana, un rientro un punto da cui si riparte piano - e la regola sta gia' in
          EventKind.deservesAPlan(), con la sua ragione accanto.

          IL SERVER DECIDE, non lo schermo. Con lo script un rientro ha il solo «Fissa la data», che
          va a /events; senza script i comandi visibili sono due, «Fissa la data» (a /events) e
          «Costruisci il programma» (qui), per ogni tipo, e una richiesta che porta i campi del
          programma non deve poter aprire dodici settimane verso un'operazione al menisco.

          ASSENTE VUOL DIRE GARA, e non "altro" come in EventKind.from. Il foglio il tipo lo manda
          sempre - cinque pastiglie, una gia' scelta - quindi una richiesta senza il campo e' una
          richiesta scritta a mano: e mandata a questo indirizzo, chiede un programma.
        */
        EventKind marked = race.map(app.hybrx.dto.AthleteEventView::kind)
                .orElseGet(() -> kind == null || kind.isBlank() ? EventKind.RACE : EventKind.from(kind));
        // Una disciplina non scelta, su un tipo che ne ha una, e' la corsa: e' quello che questo
        // indirizzo ha sempre segnato, e i programmi che sa costruire sono di corsa.
        SportType discipline = marked.hasDiscipline()
                ? java.util.Optional.ofNullable(AthleteEventController.discipline(sport))
                        .orElse(SportType.RUNNING)
                : null;
        // Le due caselle come scritte, con la loro forma: «1.0» nelle ore era una pagina 404, prima di
        // arrivare qui (taglio 8, D11). Un rifiuto torna nel foglio, sulla gara da cui si e' partiti.
        app.hybrx.dto.EventDuration duration = new app.hybrx.dto.EventDuration(expectedHours, expectedMinutes);
        if (!duration.readable()) {
            return refused("event.error.duration", race.isPresent(), eventId, redirect);
        }
        Short minutes = duration.inMinutes();

        if (!marked.deservesAPlan()) {
            /*
              Si fissa la data e basta, ed e' tutto quello che serviva: il rientro compare nel mese,
              nella striscia della settimana e in quello che il coach tiene presente, che sono
              esattamente le cose che una data segnata deve fare. E' la strada di chi non ha lo
              script e preme «Costruisci il programma»: con lo script un rientro passa da «Fissa la
              data» e da /events.

              Si torna al recap e non in cima: la data appena fissata e' una delle righe li' dentro,
              ed e' l'unica conferma che serve.
            */
            UUID onlyMarked = events.markOnce(currentUser.get().id(), day, marked,
                    nameFor(title, "event.kind." + marked.messageSuffix()), note, discipline,
                    startsAt, minutes)
                    .orElse(null);
            if (onlyMarked == null) {
                redirect.addFlashAttribute("eventError", "event.error.incomplete");
                return "redirect:/programma";
            }
            redirect.addFlashAttribute("successKey", "programme.marked");
            return "redirect:/programma#gare";
        }

        boolean alreadyMarked = race.isPresent();

        var chosen = RaceGoal.fromId(goal);
        if (chosen.isEmpty()) {
            return refused("programme.error.incomplete", alreadyMarked, eventId, redirect);
        }

        /*
          PRIMA IL PROGRAMMA, POI LA GARA. Era il contrario: la gara si segnava e il blocco si apriva
          dopo, quindi una data gia' passata con «Costruisci il programma» lasciava una riga nel
          calendario sotto l'errore «quel giorno di gara e' gia' passato» - una data segnata che
          l'atleta credeva rifiutata. La regola della data passata la tiene solo
          MacroCycleService.open, e il blocco non tiene l'id della gara (S-164): aprirlo prima non
          scrive la regola una seconda volta e non perde niente.
        */
        var opened = cycles.open(currentUser.get().id(), chosen.get(), day,
                daysPerWeek, null, number(baselineKm), pace(paceMin, paceSec),
                "next".equals(start));

        if (opened.isEmpty()) {
            return refused("programme.error.notopened", alreadyMarked, eventId, redirect);
        }

        /*
          IL PIANO SEGNA SEMPRE LA SUA GARA SUL CALENDARIO.

          "Quando creo un programma di allenamenti per una gara si deve automaticamente creare la
          gara fissata in quel giorno, perche' ora un piano per una gara non genera l'icona della
          stella in calendario ne' il promemoria in homepage."

          Prima la scriveva SOLO se l'atleta compilava il nome, e un piano aperto senza nome nasceva
          verso una gara che per il resto dell'applicazione non esisteva: niente stella nel mese,
          niente riga in home, niente nel prompt del coach. Il nome sul foglio e' obbligatorio; il
          ripiego sul tipo di gara resta per una richiesta che non lo porta.

          UNA VOLTA SOLA: markOnce riusa la riga che esiste gia' per quel giorno con quel nome,
          invece di aggiungerne una seconda identica. Riaprire il piano per correggerlo segnava la
          stessa gara due volte - riportato con la schermata cerchiata: due "HYROX Milano" al 13
          dicembre. E con tutto quello che il foglio manda: nota, disciplina, ora e durata.

          CHI ARRIVA DALLA RIGA DEL CALENDARIO porta gia' l'id: quella e' la gara, e non se ne segna
          nessun'altra.

          Se la scrittura non riesce, il blocco resta aperto lo stesso: il programma e' la cosa che
          l'atleta ha chiesto, e una data segnata che non si e' scritta non e' una ragione per
          toglierglielo.
        */
        if (!alreadyMarked) {
            events.markOnce(currentUser.get().id(), day, marked,
                    nameFor(title, "programme.goal." + chosen.get().messageSuffix()), note,
                    discipline, startsAt, minutes);
        }

        /*
          I giorni occupati si applicano PRIMA che il programma venga guardato la prima volta. Erano
          un modulo a parte, dopo: "i giorni in cui non puoi deve chiederlo qua, non dopo aver fatto
          il programma". Sono il dato che decide dove cadono le sedute gia' della prima settimana, e
          chiederli dopo vuol dire mostrare dodici settimane costruite su un'ipotesi e poi chiedere
          se l'ipotesi era sbagliata.
        */
        programme.setUnavailable(currentUser.get().id(), daysOff(off));
        redirect.addFlashAttribute("successKey", "programme.opened");
        return "redirect:/programma";
    }

    /**
     * Un invio del foglio rifiutato: la frase torna dentro al foglio, che si riapre da solo.
     *
     * <p>Arrivando da una gara gia' segnata si torna con {@code ?evento}, cosi' il foglio si riapre
     * su quella gara, al passo 2 e con la data gia' scritta. Senza, si riapriva al passo 1 vuoto, e
     * la gara da cui si era partiti non c'era piu'. I valori scritti nei campi non si riportano: e'
     * un limite scritto (DA-FARE §23).
     */
    private static String refused(String why, boolean alreadyMarked, UUID eventId,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("eventError", why);
        if (alreadyMarked) {
            redirect.addAttribute("evento", eventId);
        }
        return "redirect:/programma";
    }

    /**
     * Il nome che va sulla data segnata: quello scritto, o il tipo stesso.
     *
     * <p>Sul foglio il nome e' obbligatorio, e arrivando da una gara non si chiede perche' la gara
     * c'e' gia'. Il ripiego resta per una richiesta che non lo porta - scritta a mano, o con il nome
     * di soli spazi - perche' una data senza nome non si scrive affatto ({@code markOnce} la
     * rifiuta), e il risultato sarebbe dodici settimane verso una gara che per il resto
     * dell'applicazione non esiste: niente stella nel mese, niente riga in home, niente nel prompt
     * del coach.
     *
     * <p>"Maratona" o "Rientro" non sono bei nomi e non devono esserlo: sono nomi che l'atleta
     * corregge in un tocco dalla riga stessa, e valgono infinitamente piu' di una data non segnata.
     * Non inventano niente - il tipo lo ha scelto lui.
     */
    private String nameFor(String written, String fallbackKey) {
        if (written != null && !written.isBlank()) {
            // Tagliato dove lo taglia il foglio: diventa il nome di una data segnata.
            return TextLimits.clip(written, TextLimits.EVENT_TITLE);
        }
        return messages.getMessage(fallbackKey, null, fallbackKey,
                org.springframework.context.i18n.LocaleContextHolder.getLocale());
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
     * invece di aggiungere. Vedi {@code ProgrammeService.saveToCalendar}.
     *
     * <p>Torna sulla settimana da cui e' partito, non in cima: chi ha appena salvato guardando la
     * settimana sette vuole restare li' e vedere che e' andata.
     */
    @PostMapping("/programma/salva")
    public String saveToCalendar(@RequestParam(required = false) Integer settimana,
            java.util.Locale locale, RedirectAttributes redirect) {
        int written = programme.saveToCalendar(currentUser.get().id(), locale);

        redirect.addFlashAttribute("successKey",
                written > 0 ? "programme.saved" : "programme.saved.nothing");
        if (settimana != null) {
            redirect.addAttribute("settimana", settimana);
        }
        return "redirect:/programma";
    }

    /**
     * Elimina un piano, e con lui gli allenamenti che aveva scritto.
     *
     * <p><i>"Devo poter eliminare un piano di allenamento e conseguentemente tutti gli allenamenti
     * programmati in quel piano devono sparire ovunque."</i>
     *
     * <p>NON E' "CHIUDI" CON PIU' FORZA, e le due cose restano tutte e due. Chiudere vuol dire che la
     * preparazione e' finita: le sedute che l'atleta ha davanti restano, perche' sono la sua
     * settimana. Eliminare vuol dire che quel piano non doveva esserci - un secondo programma aperto
     * per sbaglio sopra al primo - e allora anche quello che ha scritto in agenda non doveva
     * esserci.
     *
     * <p>Il piano arriva come parametro e non dalla sessione: si elimina anche un piano abbandonato,
     * e di abbandonati ce n'e' quanti se ne vuole. L'atleta e' comunque dentro la query che lo
     * cerca - {@code findByIdAndUserId} - quindi un id altrui non trova niente da cancellare.
     */
    @PostMapping("/programma/elimina")
    public String deletePlan(@RequestParam(required = false) java.util.UUID piano,
            RedirectAttributes redirect) {
        int removed = programme.deletePlan(currentUser.get().id(), piano);
        if (removed < 0) {
            redirect.addFlashAttribute("programmeError", "programme.plans.gone");
        } else {
            redirect.addFlashAttribute("successKey", "programme.plans.deleted");
        }
        return "redirect:/programma";
    }

    /** Chiude il blocco. Abbandonato e non cancellato: resta uno storico, non una gara corsa. */
    @PostMapping("/programma/chiudi")
    public String close(RedirectAttributes redirect) {
        cycles.abandon(currentUser.get().id());
        redirect.addFlashAttribute("successKey", "programme.closed");
        return "redirect:/programma";
    }

    /** I giorni spuntati, quelli che si riconoscono. */
    private static Set<DayOfWeek> daysOff(List<String> off) {
        return off == null ? Set.of()
                : off.stream().map(ProgrammeController::weekday).filter(day -> day != null)
                        .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Un giorno della settimana, da una casella spuntata.
     *
     * <p>Nullo invece di un'eccezione quando non si riconosce: il valore arriva da un modulo, e la
     * regola di questa applicazione per i valori che arrivano da un modulo è che uno inatteso si
     * ignora - mai salvato e mai rimandato indietro. Una casella manomessa non può far fallire il
     * salvataggio delle altre sei.
     */
    private static DayOfWeek weekday(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return DayOfWeek.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException notADay) {
            return null;
        }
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
            BigDecimal km = app.hybrx.dto.Decimals.parse(typed);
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
     */
    static Short pace(Integer minutes, Integer seconds) {
        if (minutes == null && seconds == null) {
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
