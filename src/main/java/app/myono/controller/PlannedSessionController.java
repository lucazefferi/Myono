package app.myono.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import app.myono.model.SkipReason;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.Pages;
import app.myono.dto.PlannedSessionForm;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlannedSessionService;
import app.myono.service.TrainingPlanService;

/**
 * The athlete's agenda: sessions they intend to do, on days.
 *
 * <p>Its own page rather than a form on the dashboard. The dashboard answers "what now" in one line;
 * planning a week is a different activity, done sitting down on a Sunday, and it needs room for the
 * week behind as well as the week ahead.
 *
 * <p>Plain form posts and redirects, no HTMX. Every action here changes which sessions exist, which
 * changes the dashboard's cached figures and the coach's context — so the honest answer to any of
 * them is the page again, freshly read. A partial swap would leave the athlete looking at a list
 * that agreed with itself and with nothing else.
 *
 * <p>Nothing here calls the model. Writing down Thursday is not a question for a model, and since
 * 09/10 asking the coach for a whole week is not a thing this page does either (L7, decision 13:
 * «si fa tutto tramite piani»): a week comes from a plan, written by Java.
 */
@Controller
public class PlannedSessionController {

    private final PlannedSessionService planned;
    private final TrainingPlanService plans;
    private final AthleteEventService events;
    private final app.myono.service.ProgrammeService programme;
    private final CurrentUserProvider currentUserProvider;

    /**
     * Quanto lontano si puo' sfogliare il calendario, in mesi.
     *
     * <p>Non e' una difesa dal carico - sono tre conteggi per pagina - ed e' il motivo per cui il
     * numero e' piccolo: un calendario sfogliabile all'infinito e' un calendario in cui ci si perde,
     * e tornare a oggi diventa un problema da risolvere invece di un gesto. Lo legge anche il ritorno al calendario dal foglio
     * di una data ({@code AthleteEventController#calendarMonth}, 13/11).
     */
    static final int FURTHEST_MONTH = 12;

    private final app.myono.service.AdaptedWeekService adaptedWeeks;
    /** I giorni della settimana del foglio «Riorganizza», con cui si riorganizza (02/11; senza le ore dal 13/11). */
    private final app.myono.service.WeekAvailabilityService availability;
    private final CurrentAthlete athlete;

    /**
     * Chi conta le aperture di «Riorganizza la settimana» per la pagina «App» degli admin, senza chi (V246, {@link app.myono.service.FeatureUses}). Dal
     * setter: non decide niente di questa pagina, e le prove che la costruiscono a mano non ne hanno bisogno.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void countUsesWith(app.myono.service.FeatureUses uses) {
        this.uses = uses;
    }

    private app.myono.service.FeatureUses uses;

    public PlannedSessionController(PlannedSessionService planned,
            TrainingPlanService plans,
            AthleteEventService events, app.myono.service.ProgrammeService programme,
            CurrentUserProvider currentUserProvider, app.myono.service.AdaptedWeekService adaptedWeeks,
            CurrentAthlete athlete, app.myono.service.WeekAvailabilityService availability) {
        this.adaptedWeeks = adaptedWeeks;
        this.availability = availability;
        this.athlete = athlete;
        this.planned = planned;
        this.plans = plans;
        this.events = events;
        this.programme = programme;
        this.currentUserProvider = currentUserProvider;
    }

    /** La scheda eseguibile di una seduta del piano che non ne ha una (04/12): null nelle prove che costruiscono a mano. */
    private app.myono.service.PlannedSessionCards sessionCards;

    @org.springframework.beans.factory.annotation.Autowired
    void setSessionCards(app.myono.service.PlannedSessionCards sessionCards) {
        this.sessionCards = sessionCards;
    }

    /** The calendar's view from the request's cookie, or null outside a request (a test that calls the page by hand). */
    private static String agendaView() {
        if (!(org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes attributes)) {
            return null;
        }
        var cookie = org.springframework.web.util.WebUtils.getCookie(attributes.getRequest(), AGENDA_VIEW_COOKIE);
        return cookie == null ? null : cookie.getValue();
    }

    /** The cookie with the calendar's view, «mese» or «settimana», written by app.js («Il mese a scomparsa»). */
    static final String AGENDA_VIEW_COOKIE = "myono-agenda";
    static final String AGENDA_VIEW_MONTH = "mese";

    /**
     * @param mese quanti mesi in la' - o indietro - si sta sfogliando il calendario. Zero, e non
     *     nullo, e' il mese che si sta vivendo.
     * @param foglio quale foglio della seduta di {@code seduta} arriva aperto - {@code quando},
     *     {@code allenamento} o {@code nota}, i fogli delle caselle del suo pannello (06/10). E' il
     *     collegamento di una casella per chi non ha lo script, e il ritorno di un foglio respinto
     *     ({@link #refuse}). Un altro valore, o senza la seduta, non apre niente.
     * @param pagina the page of «Le prossime settimane», from zero, {@link #WEEKS_A_PAGE} weeks each. Null is the first,
     *     unless the session asked for is on another: then that one. A page past the end is the last ({@link Pages#within}).
     * @param nuova presente quando il foglio «Nuova seduta» deve arrivare aperto: vuoto dalla riga
     *     «Programma una seduta» senza script e da «Aggiungi attivita'» della home, con il giorno dal
     *     {@code +} o dalla casella del mese. Il giorno non si crede oltre l'essere ristampato in un campo
     *     data: quello che decide e' il giorno inviato, che passa dallo stesso parser di uno scritto a
     *     mano. Un valore storto apre il foglio vuoto invece di rompersi.
     * @param da {@code dashboard} quando il foglio lo apre «Aggiungi attivita'» sotto la settimana della
     *     home (06/10): salvando si torna li', e la X ci riporta ({@code newSessionClose}). Ogni altro
     *     valore e' ignorato; l'indirizzo di ritorno non arriva mai dalla richiesta.
     */
    @GetMapping("/planned")
    public String agenda(@RequestParam(required = false) Integer mese,
            @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) UUID seduta,
            @RequestParam(required = false) String foglio,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) String nuova,
            @RequestParam(required = false) String da,
            @RequestParam(required = false) String ripianifica, @RequestParam(required = false) String giorno,
            @RequestParam(required = false) String anteprima,
            java.util.Locale locale, Model model) {
        CurrentUser user = currentUserProvider.get();
        // The month open or closed as the athlete left it (19/12, Luca: «ricorda la scelta»), written by the page in a
        // cookie so the page arrives already as it was; a session asked for opens its week.
        model.addAttribute("monthOpen", seduta == null && AGENDA_VIEW_MONTH.equals(agendaView()));
        // «Prossime» and «Piano in corso» under the calendar (19/12, the mock approved).
        model.addAttribute("nextSessions", planned.nextThree(user.id()));
        model.addAttribute("planGlance", programme.glance(user.id()).orElse(null));
        /*
          LA SEDUTA DA CUI SI ARRIVA, se si arriva da un riquadro della home.

          "Se tocco la corsa del giovedi' nella home e seleziono modifica, elimina o sposta attivita'
          deve aprirmi «la tua settimana» con l'attivita' di corsa giovedi' aperta e modificabile."
          Senza, si arrivava su sette colonne tutte chiuse e bisognava ritrovare da se' la seduta da
          cui si era partiti - cioe' rifare la stessa scelta una seconda volta.

          E dopo un foglio di una casella respinto: la seduta arriva in flash (vedi refuse()), e qui
          non la si riscrive a null - il pannello rinasce aperto, con il foglio e la frase dentro, invece
          che chiuso con l'avviso in cima alla pagina, fuori vista.

          Non si verifica che sia dell'atleta ed e' voluto: l'unico effetto di questo valore e' quale
          dei radio della pagina nasce scelto, e quei radio esistono soltanto per le sedute che la
          pagina ha gia' letto - tutte sue. Un id altrui non apre niente perche' non c'e' niente da
          aprire, e un id inventato nemmeno.
        */
        if (seduta != null || !model.containsAttribute("openSession")) {
            model.addAttribute("openSession", seduta);
        }
        /*
          IL FOGLIO CHE ARRIVA APERTO, uno al massimo: il server lo decide in un posto solo, e ogni
          <dialog> della pagina lo confronta con il proprio id: dal 09/10 «Nuova seduta», che stava su
          «Programma una settimana» (L7): ?nuova, o un invio respinto - la frase sta dentro, e un errore
          in un foglio chiuso non lo legge nessuno. Il foglio delle abitudini e' diventato la pagina
          «Organizza» il 30/10 (WeekRulesController).

          E NON INSIEME AL PANNELLO DI UNA SEDUTA: con due fogli nello stesso indirizzo arrivavano aperti
          tutti e due, il foglio modale sopra al pannello chiesto (verifiche del 26/09). Vince la seduta,
          che e' la cosa per cui si arriva - e con ?foglio il foglio di una sua casella (06/10), che ha lei
          per id: «quando-ID». Poi «Nuova seduta», poi «Ripianifica».
        */
        Object open = model.getAttribute("openSession");
        boolean newSession = open == null && (nuova != null || model.containsAttribute("newSessionError"));
        // foglio != null prima: un Set.of(...) che si chiede di null lancia, non risponde falso.
        boolean replan = open == null && !newSession && (ripianifica != null
                || model.containsAttribute("replanRequest") || model.containsAttribute("replanError"));
        model.addAttribute("openSheet", open != null && foglio != null && SESSION_SHEETS.contains(foglio)
                ? foglio + "-" + open
                : newSession ? "new-session"
                : replan ? "replan" : null);
        if ("replan".equals(model.getAttribute("openSheet"))) {
            // Un'apertura chiesta, non il foglio che torna dopo un invio rifiutato: il foglio non salva niente finché non
            // si applica, quindi questo contatore è l'unico segno che è stato aperto.
            if (uses != null && ripianifica != null && !model.containsAttribute("replanRequest")
                    && !model.containsAttribute("replanError")) {
                uses.count(user.id(), app.myono.model.UsedFeature.REPLAN_OPENED);
            }
            replanSheet(user.id(), settimana, giorno, anteprima != null, locale, model);
        } else {
            model.addAttribute("replanMonday", WeekRequestController.mondayFor(athlete.now().today(), settimana));
            model.addAttribute("replanNext", WeekRequestController.isNext(settimana));
        }
        newSessionSheet(nuova, da, model);
        /*
          DA QUANTI PIANI VENGONO GLI ALLENAMENTI DI QUESTA PAGINA.

          "Piu' piani di allenamento generano piu' allenamenti che si sovrappongono agli altri" - ed
          e' questa la pagina in cui il difetto si vede: un allenamento al giorno per un mese intero,
          senza niente che dica che sono due programmi sovrapposti invece di uno fitto. Il conto si
          mostra solo da due in su, perche' con un piano solo non c'e' niente da spiegare e una riga
          che compare sempre e' una riga che non si legge piu'.

          Il numero e non l'elenco: l'elenco - con i nomi, i conti e il comando per eliminarne uno -
          sta sulla pagina del programma, e questa riga e' il collegamento che ce la porta. Averlo in
          due posti vorrebbe dire due punti in cui si elimina un piano, e due modi di sbagliarsi.
        */
        model.addAttribute("plansInAgenda", programme.plans(user.id(),
                        org.springframework.context.i18n.LocaleContextHolder.getLocale()).stream()
                .filter(plan -> plan.upcoming() > 0)
                .count());
        // Con le date segnate sopra: "su home risulta la gara fissata, in attivita' programmate no".
        // La domenica della gara diceva RIPOSO, che e' la cosa piu' sbagliata che una colonna possa
        // dire di quel giorno. Lette una volta sola per pagina - vedi "marked" qui sotto - e passate
        // sia a questa griglia sia al calendario del mese.
        /*
          ---------- la settimana si sfoglia ----------

          "La tua settimana deve permettere di scorrere tra la settimana passata e le settimane
          seguenti, tutte quelle del piano di allenamento: se sono 12 settimane devo poter scorrere
          di dodici settimane."

          Era inchiodata al lunedi' di oggi. Dodici settimane di piano esistevano nel database,
          comparivano nel calendario del mese e nella striscia della home, e l'unico posto in cui una
          seduta si sposta o si elimina ne mostrava sette giorni.

          UNA SETTIMANA PER VOLTA, dal server, e non tre pannelli da scorrere col dito come sulla
          home. Qui il trascinamento orizzontale ha gia' un significato - sposta una seduta di
          giorno - e una pista che scorre sotto lo stesso gesto sarebbe due comandi sullo stesso
          dito. Le frecce restano collegamenti veri, quindi funzionano anche senza JavaScript, ed e'
          la stessa forma che il calendario del mese usa gia' qui sopra con ?mese=N.

          INDIETRO SI ARRIVA A UNA SOLA: la settimana scorsa e' quella in cui c'e' ancora qualcosa
          da chiudere - una seduta non fatta e non saltata - e piu' indietro di cosi' non si
          programma e non si corregge, si legge lo storico.
        */
        int weeksAhead = planned.weeksAhead(user.id());
        /*
          LA SETTIMANA DELLA SEDUTA DA CUI SI ARRIVA.

          "Quando seleziono un allenamento e faccio «sposta, modifica o cancella» dalla home deve
          portarmi qua aprendo la settimana che prevede quell'allenamento."

          Il collegamento della home porta l'id della seduta e nient'altro, e per una pagina che
          mostrava sempre e solo la settimana di adesso bastava. Da quando si sfoglia non basta
          piu': una seduta fra tre settimane non e' nemmeno in pagina, quindi il pannello che la
          contiene non c'e' e il radio che la apre non esiste - si arriva su sette colonne che non
          la contengono.

          Solo quando la settimana non e' stata chiesta per nome: se c'e' ?settimana=N e' perche'
          si sta sfogliando, e la seduta aperta non deve riportare indietro a ogni freccia.
        */
        Integer fromSession = settimana != null ? null
                : planned.weekOffsetOf(user.id(), seduta).orElse(null);
        int wanted = settimana != null ? settimana : (fromSession == null ? 0 : fromSession);
        int week = Math.max(-1, Math.min(weeksAhead, wanted));
        model.addAttribute("agendaWeekOffset", week);
        rememberWhereTheAgendaIs(AGENDA_WEEK, week);
        model.addAttribute("agendaWeekFirst", -1);
        model.addAttribute("agendaWeekLast", weeksAhead);
        /*
          UNA SETTIMANA IN PAGINA, servita dal server, e le frecce sono collegamenti.

          C'e' stata una finestra di tre settimane per far scorrere la pagina col dito. E' durata
          due commit e ha rotto tre cose insieme - il trascinamento, il bottone "Sposta" e il
          pannello a fuoco - poi lo scorrimento col dito e' stato tolto da questa pagina, perche'
          qui il dito sposta gli allenamenti. Senza quel gesto, tre pannelli in pagina sono tre
          volte il lavoro per un movimento che parte solo da due frecce.
        */
        var bareWeek = planned.week(user.id(), week);
        // Only what the grid does not already draw.
        //
        // Reported by Davide: "questa schermata e un casino, ripete le stesse cose e non si capisce a
        // cosa dovrebbe servire". He was right and the duplication was total - the grid above and
        // the list below were the same sessions, twice, one under the other. The grid owns the week
        // on the page, the list keeps what falls outside it: a session further out, and anything
        // left unresolved before this Monday. The week on the page and not today's: the grid is
        // browsed, and next week's sessions were drawn in both - and the Monday the grid actually
        // drew, not a count of weeks, so the two cannot read two different todays (see
        // outsideTheWeek).
        var everyOutside = planned.outsideTheWeek(user.id(), bareWeek.get(0).day());
        int centre = centreMonth(mese);
        var bareMonth = planned.month(user.id(), centre);
        LocalDate firstShown = earliest(bareWeek.get(0).day(), bareMonth.cells().get(0).day());
        LocalDate lastShown = latest(bareWeek.get(bareWeek.size() - 1).day(),
                bareMonth.cells().get(bareMonth.cells().size() - 1).day());
        /*
          Le date segnate, lette UNA VOLTA e usate due: la griglia della settimana e il calendario
          del mese. Due letture della stessa tabella nella stessa pagina sono due risposte che un
          giorno non coincidono - ed e' la stessa scelta che la home fa gia' per le sue tre.
          Dall'intervallo che la pagina mostra, e non dalla finestra della home: il mese si sfoglia
          di un anno per parte, e una gara fuori da -60/+180 giorni spariva dal calendario (S-064).
        */
        LocalDate today = athlete.now().today();
        LocalDate reachesTo = PlannedSessionService.outsideReachesTo(today);
        var marked = events.between(user.id(), earliest(firstShown, bareWeek.get(0).day().minusDays(7)),
                latest(lastShown, reachesTo));
        /*
          «LE PROSSIME SETTIMANE» (11/12, the mock after Bevel's plan): the sessions outside the grid by week, a page of
          WEEKS_A_PAGE weeks (it was ten rows, 28/09). The list reaches a month ahead plus what was left behind, so it is
          one page almost always; the pager stays for the month that holds more. Without ?pagina= and with a session
          asked, the page is the one that holds it: its panel exists only if its row is on the page.
        */
        var everyWeek = app.myono.dto.OutsideWeek.group(everyOutside, today, reachesTo, marked, seduta);
        int lastPage = Math.max(0, (everyWeek.size() - 1) / WEEKS_A_PAGE);
        int wantedPage = pagina != null ? Pages.within(pagina) : pageOf(everyWeek, seduta);
        int shownPage = Math.min(wantedPage, lastPage);
        var shownWeeks = everyWeek.subList(Math.min(everyWeek.size(), shownPage * WEEKS_A_PAGE),
                Math.min(everyWeek.size(), (shownPage + 1) * WEEKS_A_PAGE));
        model.addAttribute("plannedWeeks", shownWeeks);
        model.addAttribute("plannedTotal", everyOutside.size());
        model.addAttribute("plannedPage", shownPage);
        // The two arrows carry the week and the month being looked at, and the anchor keeps the screen on the list.
        model.addAttribute("plannedBack", shownPage > 0
                ? agendaAt(week, centreMonth(mese), shownPage - 1) + "#fuori" : null);
        model.addAttribute("plannedForward", shownPage < lastPage
                ? agendaAt(week, centreMonth(mese), shownPage + 1) + "#fuori" : null);
        rememberWhereTheAgendaIs(AGENDA_PAGE, shownPage);
        var agendaWeek = bareWeek.stream()
                .map(slot -> slot.withEvents(marked))
                .toList();
        model.addAttribute("agendaWeek", agendaWeek);
        whereTheOpenSessionIs(agendaWeek,
                shownWeeks.stream().flatMap(w -> w.sessions().stream()).toList(), model);
        model.addAttribute("agendaWeekRange",
                weekRange(agendaWeek.get(0).day(), agendaWeek.get(6).day()));
        model.addAttribute("agendaHasRecorded",
                agendaWeek.stream().anyMatch(PlannedSessionService.AgendaDay::hasActivities));
        // Il mese come calendario, sotto la settimana. Ha preso il posto delle sette righe della
        // settimana prossima, che comparivano solo nel fine settimana: vedi PlannedSessionService.
        /*
          UN MESE SOLO, e senza parametro e' SEMPRE quello di oggi.

          "La pagina deve SEMPRE mostrare il mese corrente. Se l'utente arriva qua tramite la barra
          mostrare SEMPRE settimana e mese corrente."

          C'e' stata una finestra di tre mesi, perche' il calendario si sfogliava anche col dito e
          quello che si scorre dev'essere gia' in pagina. Il gesto e' stato tolto - qui il dito
          sposta gli allenamenti, vedi il commento sulla settimana qui sopra - e con lui l'unica
          ragione di averne tre. Ne restano due difetti in meno: un carosello nasce sul primo
          pannello, cioe' sul mese SCORSO, e ci resta ogni volta che lo script che lo centra arriva
          tardi o misura una carta ancora chiusa.

          Le frecce sono collegamenti veri a /planned?mese=N, quindi sfogliare funziona anche senza
          JavaScript, e il limite e' un anno per parte: non e' una difesa dal carico - e' un
          conteggio per pagina - e' che un calendario sfogliabile all'infinito e' un calendario in
          cui ci si perde, e tornare a oggi diventa un problema invece di un gesto.
        */
        model.addAttribute("monthOffset", centre);
        rememberWhereTheAgendaIs(AGENDA_MONTH, centre);
        // Il mese, con le date segnate sopra: "anche li' evidenzia dove ho fissato un evento". Un
        // calendario del mese senza la gara e' un calendario a cui manca la casella per cui lo si
        // apre.
        model.addAttribute("month", bareMonth.withEvents(marked));
        // "today" is not set here: ThemeAdvice puts the athlete's own today on every page, from the
        // one profile read it already makes. Deciding it here as well would be a second answer to
        // "what day is it for this person" for somebody to change independently of the first.
        // Le discipline che si possono pianificare: dal 03/10 tutte le dichiarabili. Vedi SportType.plannable().
        model.addAttribute("sports", SportType.plannable());
        // Offered as a choice on the form, so a session can point at the schedule to follow: every schedule, each with
        // its sport, and the form shows those of the session's discipline (V149, 09/10).
        model.addAttribute("plans", plans.all(user.id()));
        return "training/planned";
    }

    /**
     * Il mese chiesto (?mese=N), entro un anno per parte, e senza quello di oggi: e' lo stesso numero che la pagina ricorda.
     * Lo usa anche la pagina di un piano, per il suo calendario del mese (03/11).
     */
    static int centreMonth(Integer requested) {
        return Math.max(-FURTHEST_MONTH, Math.min(FURTHEST_MONTH, requested == null ? 0 : requested));
    }

    /** Weeks on a page of «Le prossime settimane»: a month, which is as far as the list reaches. */
    static final int WEEKS_A_PAGE = 5;

    /** The page that holds the week of the session asked for, or the first. */
    private static int pageOf(List<app.myono.dto.OutsideWeek> weeks, UUID session) {
        if (session == null) {
            return 0;
        }
        for (int i = 0; i < weeks.size(); i++) {
            if (weeks.get(i).sessions().stream().anyMatch(s -> session.equals(s.id()))) {
                return i / WEEKS_A_PAGE;
            }
        }
        return 0;
    }

    /**
     * Dove sta il pannello della seduta che arriva aperta, e cosa fare se non c'e'.
     *
     * <p>I pannelli sono quelli delle sedute dei giorni non passati della griglia e quelli delle
     * righe fuori settimana: nessun altro. <b>Un rifiuto senza il suo pannello</b> va in cima ({@code plannedError}):
     * la seduta eliminata da un'altra scheda, un giorno diventato passato. La frase si leggeva solo dentro al pannello, e
     * la pagina tornava quieta con la modifica non salvata (verifica del server, 26/09, D1). Fino al 26/10 decideva anche
     * se riaprire la piega della settimana ({@code openSessionInWeek}); la settimana non si richiude piu'.
     *
     * <p>L'oggi e' quello che {@code ThemeAdvice} mette in ogni pagina, lo stesso che il template
     * confronta: una seconda lettura dell'orologio qui sarebbe una seconda risposta.
     */
    private static void whereTheOpenSessionIs(List<PlannedSessionService.AgendaDay> week,
            List<app.myono.dto.PlannedSessionView> outside, Model model) {
        Object open = model.getAttribute("openSession");
        LocalDate today = model.getAttribute("today") instanceof LocalDate day ? day : null;
        boolean inWeek = open != null && week.stream()
                .filter(slot -> today == null || !slot.isPast(today))
                .flatMap(slot -> slot.sessions().stream())
                .anyMatch(session -> open.equals(session.id()));
        boolean inARow = open != null && outside.stream()
                .anyMatch(session -> open.equals(session.id()));
        Object refused = model.getAttribute("sessionError");
        if (refused != null && !inWeek && !inARow) {
            model.addAttribute("plannedError", refused);
        }
    }

    /** The agenda's week as it is read, by the same rule as the weeks of the list ({@link app.myono.dto.OutsideWeek#range}). */
    private static String weekRange(java.time.LocalDate monday, java.time.LocalDate sunday) {
        return app.myono.dto.OutsideWeek.range(monday, sunday,
                org.springframework.context.i18n.LocaleContextHolder.getLocale());
    }

    /**
     * Il foglio «Riorganizza la settimana», aperto (30/10): la settimana di oggi, o la prossima con {@code settimana=1}, la
     * stessa che l'agenda mostra dietro al foglio. L'anteprima si calcola qui, a ogni apertura, dall'elenco chiuso che arriva
     * in flash da {@link WeekRequestController}: il modello ha letto le parole una volta sola, e ricaricare la pagina non lo
     * richiama. Luca, 02/11: «deve sempre offrire menù settimana con giorni da selezionare e
     * ore disponibili oltre al campo di testo [...] utente deve percepire che app riceve le sue disponibilità e adatta settimana
     * in base a quello (mostrare sempre grafico con linee di sedute spostate)». Quindi i sette giorni di quella settimana, con
     * il giorno appena toccato ({@code giorno}) acceso, e l'anteprima sempre: dalle parole lette, se ci sono, o dai giorni soli.
     * Dal 13/11 senza le ore (Luca: <i>«togli la selezione delle ore disponibili da riorganizza la settimana»</i>): un giorno
     * è sì o no, deciso qui per quella settimana o dai giorni «no» dei piani.
     *
     * <p><b>Ma solo dopo «Riorganizza»</b> (Luca, 04/11: <i>«Nella schermata deve apparire solo, prima, solo riorganizza nel
     * box, nel bottone colorato. Dopo che ho fatto riorganizza mi deve mostrare sempre l'anteprima, a quel punto diventa
     * applica»</i>): prima i giorni, le parole e il bottone; dopo, l'anteprima, che resta ({@code anteprima} nell'indirizzo)
     * e segue i giorni toccati.
     *
     * @param shown se l'atleta ha già premuto «Riorganizza» in questo foglio
     */
    private void replanSheet(java.util.UUID userId, Integer settimana, String giorno, boolean shown,
            java.util.Locale locale, Model model) {
        java.time.LocalDate monday = WeekRequestController.mondayFor(athlete.now().today(), settimana);
        model.addAttribute("replanMonday", monday);
        model.addAttribute("replanNext", WeekRequestController.isNext(settimana));
        model.addAttribute("replanDays", availability.week(userId, monday));
        // With the marked dates (11/12, a tester: «nel giorno venerdì non mette il test»): the star of the month calendar.
        var marked = events.between(userId, monday, monday.plusDays(6));
        model.addAttribute("replanWeek", planned.week(userId, monday).stream().map(cell -> cell.withEvents(marked)).toList());
        java.time.DayOfWeek open = dayOf(giorno);
        model.addAttribute("replanOpenDay", open == null ? null : open.name());
        app.myono.dto.WeekRequest request = model.getAttribute("replanRequest") instanceof app.myono.dto.WeekRequest asked
                ? asked : WeekRequestController.NOTHING_ASKED;
        boolean pressed = shown || model.getAttribute("replanRequest") instanceof app.myono.dto.WeekRequest;
        model.addAttribute("replanRequest", request);
        model.addAttribute("replanShown", pressed);
        if (pressed && !model.containsAttribute("replanError")) {
            model.addAttribute("replanPreview", adaptedWeeks.ofRequest(userId, monday, request, locale).orElse(null));
        }
    }

    /** Un giorno della settimana dal nome, o null. */
    private static java.time.DayOfWeek dayOf(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return java.time.DayOfWeek.valueOf(name.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /**
     * Il foglio «Nuova seduta» sull'agenda (dal 09/10, L7): da dove si torna, e il giorno già scelto.
     *
     * <p>LA X RIPORTA DA DOVE SI E' VENUTI (06/10): aperto da «Aggiungi attivita'» della home, chiudere il
     * foglio deve riportare alla home, non lasciare l'atleta su una pagina che non aveva aperto. Il ritorno
     * arriva da {@code ?da} o, dopo un rifiuto, dal flash; l'indirizzo lo scrive il server, mai la
     * richiesta. Aperto dall'agenda stessa la X chiude il foglio e basta ({@code newSessionClose} nullo).
     *
     * <p>E il giorno scelto arriva in flash con l'errore: qui non lo si riscrive, altrimenti il foglio si
     * riaprirebbe con la frase e senza il giorno (critica al piano, S1).
     */
    private static void newSessionSheet(String nuova, String da, Model model) {
        if (nuova != null && fromTheHome(da)) {
            model.addAttribute("newSessionBack", da);
        }
        model.addAttribute("newSessionClose",
                model.getAttribute("newSessionBack") instanceof String back && fromTheHome(back) ? HOME_WEEK : null);
        if (!model.containsAttribute("chosenDay")) {
            model.addAttribute("chosenDay", parseDay(nuova));
        }
    }

    /** A day from the calendar link, or null when there is not a real date in it. */
    private static String parseDay(String day) {
        if (day == null || day.isBlank()) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(day.strip()).toString();
        } catch (java.time.format.DateTimeParseException notADate) {
            return null;
        }
    }

    /**
     * The day each session was dragged to, read out of the form.
     *
     * <p>One hidden field per session, named {@code day-<id>}, rewritten by the drag on the agenda. The
     * whole rearrangement therefore arrives in this one post rather than one post per drag — which is
     * what it used to be, and made moving four sessions four page loads.
     *
     * <p>A field with an unreadable date is skipped rather than refused: the session then keeps the
     * day it had. Losing a move the athlete made because a hidden field was malformed would be the
     * wrong trade, and the service checks the date again anyway.
     */
    private static java.util.Map<UUID, java.time.LocalDate> daysIn(
            java.util.Map<String, String> fields) {

        java.util.Map<UUID, java.time.LocalDate> days = new java.util.HashMap<>();
        fields.forEach((name, value) -> {
            if (!name.startsWith("day-")) {
                return;
            }
            try {
                days.put(UUID.fromString(name.substring(4)), java.time.LocalDate.parse(value));
            } catch (RuntimeException unreadable) {
                // Not an id, or not a date. Nothing to do: the session keeps its day.
            }
        });
        return days;
    }

    /**
     * Writes one down, from the «Nuova seduta» sheet on the agenda (on «Programma una settimana» until 09/10).
     *
     * <p>Every field arrives as a string and is parsed in the service: four of the seven are
     * optional, and an empty input bound onto a {@code LocalTime} is a 400 page rather than a
     * sentence the athlete can read.
     *
     * <p><b>Respinta, torna dentro al foglio</b>: la frase in {@code newSessionError} e non in cima
     * alla pagina, e l'agenda riapre il foglio ({@link #agenda}) <b>com'era scritto</b> - la disciplina, il
     * giorno, l'ora, i numeri, la scheda, la nota ({@code newSession}) - sul passo che contiene il
     * campo sbagliato ({@code newSessionStep}). Tornava sul passo 1 con la disciplina rimessa a
     * «Corsa»: chi correggeva solo i chilometri salvava una corsa al posto della camminata (verifica
     * nel browser, 26/09). Alla settimana e al mese che si guardavano, e l'ancora porta il foglio in
     * vista a chi non ha lo script.
     *
     * @param back {@code dashboard} quando il foglio l'ha aperto «Aggiungi attivita'» della home (06/10):
     *     salvata si torna alla settimana della home, respinta il foglio riapre con la X che ci riporta.
     *     Ogni altro valore e' ignorato: dall'agenda si torna all'agenda (Luca, 05/10: «mi manda alla pagina
     *     per programmare la settimana anziché rimandarmi alla pagina precedente»).
     */
    @PostMapping("/planned")
    public String add(
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String time,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String stations,
            @RequestParam(required = false) String sportName,
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        PlannedSessionForm written =
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note, stations, sportName);
        String errorKey = planned.schedule(user.id(), written);
        if (errorKey != null) {
            if (fromTheHome(back)) {
                redirect.addFlashAttribute("newSessionBack", back);
            }
            redirect.addFlashAttribute("newSessionError", errorKey);
            redirect.addFlashAttribute("chosenDay", parseDay(day));
            redirect.addFlashAttribute("newSession", written);
            redirect.addFlashAttribute("newSessionStep", SECOND_STEP.contains(errorKey) ? 2 : 1);
            return "redirect:" + agendaWhereItWas() + "#new-session";
        }
        return answer(null, "planned.saved", redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
    }

    /**
     * Gli errori dei campi del passo 2 del foglio «Nuova seduta» - i numeri e la scheda - e solo
     * quelli: il foglio respinto riapre sul passo del campo da correggere. Il resto (il giorno, l'ora,
     * la disciplina, troppe sedute aperte) sta sul passo 1.
     */
    private static final java.util.Set<String> SECOND_STEP = java.util.Set.of(
            "planned.error.distance", "planned.error.duration", "planned.error.plan", "planned.error.stations");

    /**
     * I fogli delle caselle di una seduta (06/10): il loro id e' il nome, un trattino e la seduta. Li apre anche la home,
     * dalle caselle della piega di una carta ({@code DashboardController.sessionSheet}).
     */
    static final java.util.Set<String> SESSION_SHEETS = java.util.Set.of("quando", "allenamento", "nota");

    /**
     * Il foglio che un «Modifica» respinto riapre: quello del campo sbagliato, come {@link #SECOND_STEP} per «Nuova
     * seduta». Il giorno e l'ora stanno in «Quando», la disciplina e i numeri in «Allenamento»; la nota non si
     * rifiuta (il server la taglia). Un errore che non e' di un campo - la seduta sparita - torna nel solo pannello.
     */
    private static final java.util.Map<String, String> SHEET_OF_ERROR = java.util.Map.of(
            "planned.error.day", "quando", "planned.error.dayRange", "quando", "planned.error.time", "quando",
            "planned.error.sport", "allenamento", "planned.error.distance", "allenamento",
            "planned.error.duration", "allenamento", "planned.error.plan", "allenamento",
            "planned.error.stations", "allenamento", "planned.error.sportName", "allenamento");

    /**
     * Moves or re-describes one: the three sheets of the cells, in the panel of a session of the week,
     * in the sheet of one outside it and, since 06/10, in the fold of a card on the home. Each sends the
     * whole session. Same parsing, same answers - except a refusal, which goes back into the session's
     * own sheet with what was written (see {@link #refuse}, and {@link #refuseAtHome} from the home).
     *
     * @param back {@code dashboard} when the sheet was opened on the home: saved or refused, the athlete
     *     lands back there. Any other value is ignored; the address never comes from the request.
     */
    @PostMapping("/planned/{sessionId}")
    public String edit(@PathVariable UUID sessionId,
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String time,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String note,
            @RequestParam(required = false) String stations,
            @RequestParam(required = false) String sportName,
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        // Il nome di «Altro» (08/11): il foglio «Allenamento» lo manda, gli altri no, e allora resta quello che c'era.
        PlannedSessionForm written =
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note, stations, sportName);
        // Il giorno di prima si legge prima di salvare: con un giorno nuovo la data «Test» segue la seduta, come nel
        // trascinamento (30/11, revisione: il foglio la segna spostata a mano, e senza il test restava sul giorno di prima).
        java.util.Optional<PlannedSessionService.Moved> move = dateOf(day)
                .flatMap(to -> planned.asMove(user.id(), sessionId, to));
        String errorKey = planned.update(user.id(), sessionId, written);
        if (errorKey == null) {
            move.filter(one -> !one.from().equals(one.to()))
                    .ifPresent(one -> events.testsFollow(user.id(), List.of(one), List.of(sessionId)));
        }
        if (errorKey != null) {
            // Quello che era stato scritto torna nel foglio, aperto: i campi tornavano ai valori del
            // database, e il km 900 da correggere andava riscritto con tutto il resto.
            redirect.addFlashAttribute("sessionEdit", written);
            String sheet = SHEET_OF_ERROR.get(errorKey);
            return fromTheHome(back) && sheet != null ? refuseAtHome(sessionId, sheet, errorKey, redirect)
                    : refuse(sessionId, errorKey, redirect);
        }
        return answer(null, "planned.saved", redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
    }

    /** Il giorno scritto nel foglio, o niente se non si legge: lo rifiuta comunque {@code update}. */
    private static java.util.Optional<java.time.LocalDate> dateOf(String day) {
        try {
            return day == null ? java.util.Optional.empty() : java.util.Optional.of(java.time.LocalDate.parse(day.trim()));
        } catch (java.time.format.DateTimeParseException unreadable) {
            return java.util.Optional.empty();
        }
    }

    /**
     * Un foglio di una casella aperto dalla home e respinto (06/10): torna sulla home, con lo stesso foglio aperto, quello
     * che era stato scritto e la frase dentro - come sull'agenda ({@link #refuse}), ma senza mandare l'atleta su
     * un'altra pagina. L'indirizzo chiede il foglio ({@code DashboardController.sessionSheet}), l'ancora lo porta in
     * vista senza script. Un errore che non e' di un campo - la seduta sparita - va all'agenda, che lo dice in cima.
     */
    private static String refuseAtHome(UUID sessionId, String sheet, String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute("sessionError", errorKey);
        return "redirect:/dashboard?seduta=" + sessionId + "&foglio=" + sheet + "#" + sheet + "-" + sessionId;
    }

    /**
     * Un gesto sul pannello di una seduta respinto: si torna all'agenda con QUEL pannello aperto e
     * la frase dentro - nel foglio del campo sbagliato, se l'errore e' di un campo ({@link #SHEET_OF_ERROR}).
     *
     * <p>Tornava con l'avviso in cima e il pannello chiuso, e la pagina che si rimette al pixel di
     * prima (app.js) lasciava l'avviso sopra lo schermo: km 900 nella piega «Modifica», e l'atleta
     * non vedeva niente. <i>«Un errore dentro a un foglio chiuso non lo legge nessuno»</i> vale anche
     * per il pannello (critica al piano del taglio 3, S3).
     *
     * <p><b>Alla settimana della seduta, non a quella ricordata</b> ({@code ?seduta=}, che
     * {@code weekOffsetOf} cerca fra le sedute dell'atleta): la settimana ricordata nella sessione
     * puo' essere un'altra - una seconda scheda, il gesto indietro del browser - e li' il pannello non
     * c'era, e con lui la frase (verifica del server, 26/09). Il mese resta quello che si guardava.
     * L'ancora porta al pannello chi non ha lo script: la frase non resta sotto la barra in basso.
     * Con lo script la porta in vista app.js, invece di rimettere la pagina al pixel di prima. Se il
     * pannello non c'e' comunque - la seduta non esiste piu' - la frase va in cima
     * ({@link #whereTheOpenSessionIs}). Senza {@code ?settimana} la pagina va alla settimana della
     * seduta: anche una seduta che era fuori settimana torna nel suo pannello, con il foglio del campo.
     */
    private static String refuse(UUID sessionId, String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute("openSession", sessionId);
        redirect.addFlashAttribute("sessionError", errorKey);
        Integer month = remembered(AGENDA_MONTH);
        String sheet = errorKey == null ? null : SHEET_OF_ERROR.get(errorKey);
        return "redirect:" + AGENDA + "?seduta=" + sessionId
                + (sheet != null ? "&foglio=" + sheet : "")
                + (month != null && month != 0 ? "&mese=" + month : "")
                + "#seduta-" + sessionId;
    }

    /**
     * «Inizia» su una seduta programmata (06/11, Davide: «Le attività programmate devono avere bottone per avviare
     * direttamente la scheda relativa, per corsa ecc apre l'esecuzione della corsa se corsa normale e ripetute se
     * ripetute»). La seduta passa a oggi se era di un altro giorno - il bottone lo chiede prima - con il test che la segue,
     * e poi parte: con una scheda come «Esegui» sulla scheda ({@code TrainingPlanController.execute}: le ripetute dal vivo
     * per un'attività di corsa a blocchi, il tracker per il resto); senza, dove porta «Inizia l'attività» di oggi
     * ({@link LiveWorkoutController#startsOf}: la corsa dal vivo con il bersaglio della seduta, o «Scegli la scheda» del suo
     * sport). Una seduta che non si inizia - di un altro, fatta, una gara - torna da dove si veniva.
     *
     * @param da {@code home} dalla Home: la corsa e le ripetute tornano lì; altrimenti al calendario. Un valore chiuso
     */
    @PostMapping("/planned/{sessionId}/inizia")
    public String start(@PathVariable UUID sessionId, @RequestParam(name = "da", required = false) String da,
            RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        LocalDate today = athlete.now().today();
        String back = "home".equals(da) ? "/dashboard" : agendaWhereItWas();
        java.util.Optional<PlannedSessionService.ToStart> found = planned.bringToToday(userId, sessionId, today);
        if (found.isEmpty()) {
            return "redirect:" + back;
        }
        PlannedSessionService.ToStart start = found.get();
        if (start.moved().errorKey() != null) {
            redirect.addFlashAttribute("plannedError", start.moved().errorKey());
            return "redirect:" + back;
        }
        events.testsFollow(userId, start.moved().moves(), start.moved().movedIds());
        if (start.planId() != null) {
            // Lo stesso «Esegui» della scheda, con la stessa richiesta (il «da» compreso): una regola sola su dove si va.
            return "forward:/plans/" + start.planId() + "/execute";
        }
        // Una seduta del piano senza scheda (04/12, Luca: «ogni tipo di allenamento che mette a piani deve avere una controparte
        // eseguibile live, se non c'è la crea per l'occasione»): la soglia, le ripetute, un test, il nuoto... la scheda si scrive
        // adesso dai numeri del piano, si attacca alla seduta, e si esegue come «Esegui». La corsa facile, il lungo, la palestra
        // e quello che non è a blocchi restano alle strade di sotto.
        if (sessionCards != null) {
            java.util.Optional<UUID> card = sessionCards.writeFor(userId, sessionId,
                    org.springframework.context.i18n.LocaleContextHolder.getLocale());
            if (card.isPresent()) {
                return "forward:/plans/" + card.get() + "/execute";
            }
        }
        String live = LiveWorkoutController.startsOf(planned.plannedFor(userId, today)).get(sessionId);
        if (live != null) {
            return "redirect:" + live;
        }
        return "redirect:/allenamento" + (start.sport() == null ? "" : "?sport=" + start.sport().id());
    }

    /**
     * Saves a whole rearrangement of the week at once.
     *
     * <p><i>"Ora spostando una sessione automaticamente ricarica la pagina, non va bene."</i> It did:
     * every drop submitted the moved session's own form, so four moves were four page loads, each one
     * throwing away the scroll position and the drag that was half thought through. The agenda now
     * keeps the moves on the page and this is where they all land, once, when the athlete presses
     * save.
     *
     * <p>One {@code day-<id>} field per session, rewritten by the drag, read by {@link #daysIn}.
     *
     * <p>The per-session mover underneath stays as it is, and stays a post of its own: it is the path
     * for an athlete with no JavaScript, who has no drag to save and no button to press here.
     */
    @PostMapping("/planned/move")
    public String moveMany(@RequestParam java.util.Map<String, String> fields,
            RedirectAttributes redirect) {

        UUID userId = currentUserProvider.get().id();
        PlannedSessionService.Rearranged done = planned.moveAll(userId, daysIn(fields));
        // Il test segue la sua seduta (06/11, Davide: «va solo lo spostamento delle icone degli allenamenti che doppiano i test
        // e non quello dei test»): la seduta della sua disciplina è il test, e la data «Test» si sposta con lei.
        events.testsFollow(userId, done.moves(), done.movedIds());
        // Le regole che lo spostamento rompe (M2, 01/11): si dicono sotto «Spostata», e le sedute restano dove sono.
        List<String> broken = adaptedWeeks.brokenByHand(userId, done.movedIds());
        if (!broken.isEmpty()) {
            redirect.addFlashAttribute("moveWarnings", broken);
        }
        if (done.errorKey() != null) {
            redirect.addFlashAttribute("plannedError", done.errorKey());
            return "redirect:" + agendaWhereItWas();
        }
        // Niente da dire quando non si e' mosso niente: si arriva qui anche premendo salva senza aver
        // trascinato nulla, e "spostate 0 sedute" e' un messaggio che racconta un errore che non c'e'.
        return done.movedNothing() ? "redirect:" + agendaWhereItWas()
                : answer(null, "planned.moved", redirect);
    }

    /**
     * La risposta al box "perche' hai saltato?".
     *
     * <p>Un endpoint solo per le cinque voci, e non cinque: quello che cambia fra loro e' cosa ne
     * fa il servizio, non come arriva. Cinque rotte avrebbero voluto dire cinque posti dove
     * dimenticarsi di controllare che la seduta sia di chi la sta chiudendo.
     *
     * <p>La proprieta' la decide la stessa cosa che la decide ovunque qui dentro: il servizio cerca
     * per id <em>e</em> per atleta, quindi la seduta di un altro semplicemente non si trova.
     */
    @PostMapping("/planned/{sessionId}/explain")
    public String explainSkip(@PathVariable UUID sessionId,
            @RequestParam(name = "why", required = false) String why,
            @RequestParam(name = "note", required = false) String note,
            @RequestParam(name = "moveTo", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate moveTo,
            RedirectAttributes redirect) {

        UUID userId = currentUserProvider.get().id();
        // Il giorno di prima si legge prima di spostare: la data «Test» di quel giorno segue la seduta (13/11).
        java.util.Optional<PlannedSessionService.Moved> move = SkipReason.from(why) == SkipReason.MOVED && moveTo != null
                ? planned.asMove(userId, sessionId, moveTo) : java.util.Optional.empty();
        boolean saved = planned.explainSkip(userId, sessionId, SkipReason.from(why), note, moveTo);
        if (saved && SkipReason.from(why) == SkipReason.MOVED) {
            move.ifPresent(one -> events.testsFollow(userId, List.of(one), List.of(sessionId)));
            // «Sposta a» rompe una regola (M2): si dice, sulla home, sotto la frase che conferma.
            List<String> broken = adaptedWeeks.brokenByHand(userId, List.of(sessionId));
            if (!broken.isEmpty()) {
                redirect.addFlashAttribute("moveWarnings", broken);
            }
        }
        /*
          ALLA HOME, NON ALL'AGENDA.

          "Dopo aver scelto perche' ho saltato un allenamento mi porta al calendario, NO! Deve
          chiudersi il box e rimanere in home."

          Ogni altra azione di questo controller parte dall'agenda e ci torna, e answer() ci rimanda
          per tutte. Questa no: il box vive sulla home, e rispondere a una domanda non e' chiedere di
          andare da un'altra parte. Con hx-swap sul body la risposta alla POST diventa la pagina, e
          la pagina giusta e' quella su cui l'atleta stava.

          La seduta non e' piu' mancante, quindi la home torna senza il box: il box si chiude perche'
          non c'e' piu' niente da chiedere, non perche' qualcuno lo nasconde.
        */
        if (saved) {
            redirect.addFlashAttribute("successKey", "planned.explained");
        } else if (SkipReason.from(why) == SkipReason.MOVED) {
            // Il giorno che lo spostamento rifiuta - passato, oltre l'ultima settimana dell'agenda, o
            // una seduta gia' fatta: la scatola torna uguale, e senza questa riga non diceva perche'
            // (giro 5).
            redirect.addFlashAttribute("skipError", "skipbox.error.moveTo");
        }
        return "redirect:/dashboard";
    }

    /**
     * Deciding not to do it.
     *
     * <p>Kept as a skipped session rather than deleted, because three skipped strength sessions is
     * something the coach needs to see and a deleted row is a week that looks unplanned.
     */
    @PostMapping("/planned/{sessionId}/skip")
    public String skip(@PathVariable UUID sessionId,
            @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        String refused = planned.skip(currentUserProvider.get().id(), sessionId);
        return gesture(refused, "planned.skipped", back, redirect);
    }

    /** Back to planned, for a skip made by mistake. */
    @PostMapping("/planned/{sessionId}/reopen")
    public String reopen(@PathVariable UUID sessionId,
            @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        String refused = planned.reopen(currentUserProvider.get().id(), sessionId);
        return gesture(refused, "planned.reopened", back, redirect);
    }

    /**
     * Removes it entirely — for one written down by mistake.
     *
     * <p>An id that is not this athlete's changes nothing and says nothing in particular. There is
     * no answer here worth guessing for.
     */
    @PostMapping("/planned/{sessionId}/delete")
    public String remove(@PathVariable UUID sessionId,
            @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        planned.remove(currentUserProvider.get().id(), sessionId);
        return gesture(null, "planned.deleted", back, redirect);
    }

    /**
     * La risposta di Salta, Rimetti ed Elimina: dove si era, o, respinto - una seduta di più di tre giorni fa, definitiva
     * (04/11) -, all'agenda con la frase in cima, come ogni gesto respinto che non è di un campo: la home non ha il posto
     * della frase. La pagina non offre il gesto su una seduta definitiva; ci arriva una pagina aperta da giorni.
     */
    private String gesture(String refused, String successKey, String back, RedirectAttributes redirect) {
        return refused != null ? answer(refused, null, redirect, AGENDA)
                : answer(null, successKey, redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
    }

    /**
     * Dove torna un gesto fatto dalla piega di una carta della home (Luca, 04/10: i comandi dell'agenda dentro la carta
     * del giorno): alla settimana della home, non all'agenda - Salta, Rimetti, Elimina e, dal 06/10, i fogli delle
     * caselle ({@link #edit}). L'indirizzo e' una costante, e il parametro dice solo da dove si e' partiti - nessun
     * indirizzo arriva dal modulo, quindi non c'e' un rinvio aperto da costruire. Un foglio respinto torna sulla home
     * con il foglio aperto ({@link #refuseAtHome}); un gesto respinto che non e' di un campo, all'agenda
     * ({@link #refuse}), che ha la frase.
     */
    static final String HOME_WEEK = "/dashboard#sezione-programma";

    static boolean fromTheHome(String back) {
        return "dashboard".equals(back);
    }

    /**
     * One place deciding what a redirect carries, so no action forgets to say what happened.
     *
     * <p><b>E dove si riatterra.</b> <i>"Quando elimino qualcosa non deve riportarmi in cima alla
     * schermata."</i> Tornava a {@code /planned} e basta, cioe' in cima: chi cancellava la terza
     * seduta del giovedi' si ritrovava davanti la presentazione della pagina e doveva riscendere
     * fino a dov'era per cancellare la quarta.
     *
     * <p>Riatterra dov'era senza un'ancora: lo fa il modulo che rimette la pagina al pixel di prima
     * (vedi {@link #AGENDA}). Il messaggio resta in cima, dov'e' sempre stato: e' un avviso che
     * sparisce da solo. Un errore invece si porta in vista (app.js, {@code data-arrive-here}), e
     * quello di un pannello torna dentro al pannello ({@link #refuse}).
     */
    private String answer(String errorKey, String successKey, RedirectAttributes redirect) {
        return answer(errorKey, successKey, redirect, AGENDA);
    }

    /**
     * Lo stesso, ma tornando dove si era: all'agenda ({@link #AGENDA}, dove l'atleta era) o alla settimana
     * della home ({@link #HOME_WEEK}), per i gesti fatti dalla piega di una carta.
     */
    private String answer(String errorKey, String successKey, RedirectAttributes redirect,
            String where) {
        if (errorKey != null) {
            redirect.addFlashAttribute("plannedError", errorKey);
        } else {
            redirect.addFlashAttribute("successKey", successKey);
        }
        return "redirect:" + (AGENDA.equals(where) ? agendaWhereItWas() : where);
    }

    /**
     * L'agenda alla settimana, al mese e alla pagina dell'elenco che si stavano guardando.
     *
     * <p>Ogni gesto sull'agenda - eliminare, saltare, spostare - riportava alla settimana corrente,
     * con lo scroll di prima: su una settimana sfogliata tre in avanti sembrava che il gesto non fosse
     * servito (scan S-063). La pagina ricorda nella sessione dove l'atleta era, e i due numeri sono
     * quelli che il server stesso aveva scelto e limitato: non arrivano dal modulo, quindi non c'e'
     * niente da fidarsi.
     */
    static String agendaWhereItWas() {
        return agendaAt(remembered(AGENDA_WEEK), remembered(AGENDA_MONTH), remembered(AGENDA_PAGE));
    }

    /**
     * L'indirizzo dell'agenda a una settimana, un mese e una pagina: quello che vale zero (o manca) non si
     * scrive, cosi' l'indirizzo di oggi resta {@code /planned}. Lo usano il ritorno dopo un gesto e le due
     * frecce dell'elenco «Fuori da questa settimana»: Thymeleaf scrive un parametro nullo come
     * {@code settimana=} vuoto invece di ometterlo.
     */
    static String agendaAt(Integer week, Integer month, Integer page) {
        StringBuilder where = new StringBuilder(AGENDA);
        String separator = "?";
        if (week != null && week != 0) {
            where.append(separator).append("settimana=").append(week);
            separator = "&";
        }
        if (month != null && month != 0) {
            where.append(separator).append("mese=").append(month);
            separator = "&";
        }
        if (page != null && page != 0) {
            where.append(separator).append("pagina=").append(page);
        }
        return where.toString();
    }

    private static void rememberWhereTheAgendaIs(String key, int offset) {
        org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes()
                .setAttribute(key, offset,
                        org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
    }

    private static Integer remembered(String key) {
        Object value = org.springframework.web.context.request.RequestContextHolder
                .currentRequestAttributes()
                .getAttribute(key, org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        return value instanceof Integer offset ? offset : null;
    }

    private static final String AGENDA_WEEK = "myono.agenda.week";
    private static final String AGENDA_MONTH = "myono.agenda.month";
    /** La pagina di «Fuori da questa settimana»: dopo un gesto sulla riga si torna a quella. */
    private static final String AGENDA_PAGE = "myono.agenda.page";

    /**
     * Dove si torna dopo aver toccato la settimana.
     *
     * <p><b>Senza ancora</b>, ed e' il seguito di <i>"quando elimino qualcosa non deve riportarmi
     * in cima alla schermata"</i>: l'ancora era la risposta a quella richiesta, e adesso c'e' di
     * meglio. Il modulo che rimette la pagina dov'era - vedi {@code app.js} - riporta l'atleta al
     * pixel da cui e' partito, mentre un'ancora lo porta al bordo di una carta, che e' un punto
     * che non stava guardando. E averle tutte e due vuol dire vederle litigare: la pagina salta
     * all'ancora, poi si corregge, e il movimento si vede - <i>"si sposta in alto e in basso e poi
     * torna al punto iniziale"</i>.
     */
    private static final String AGENDA = "/planned";

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
