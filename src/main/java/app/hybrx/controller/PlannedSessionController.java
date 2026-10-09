package app.hybrx.controller;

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
import app.hybrx.model.SkipReason;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.Pages;
import app.hybrx.dto.TrainingLoadForm;
import app.hybrx.dto.PlannedSessionForm;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.HistoryAndRecordsService;
import app.hybrx.service.PlanProposalService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.UserService;
import app.hybrx.service.TrainingPlanService;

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
 * <p>One action here costs an AI interaction and the rest cost nothing. Writing down Thursday is not
 * a question for a model; asking the coach to propose a week is, and it is charged to the athlete's
 * own daily allowance because they pressed the button.
 */
@Controller
public class PlannedSessionController {

    private final PlannedSessionService planned;
    private final PlanProposalService proposals;
    private final TrainingPlanService plans;
    private final UserService users;
    private final AthleteEventService events;
    private final app.hybrx.service.ProgrammeService programme;
    private final app.hybrx.service.WeekRearrangementService rearrangements;
    private final CurrentUserProvider currentUserProvider;

    /**
     * Quanto lontano si puo' sfogliare il calendario, in mesi.
     *
     * <p>Non e' una difesa dal carico - sono tre conteggi per pagina - ed e' il motivo per cui il
     * numero e' piccolo: un calendario sfogliabile all'infinito e' un calendario in cui ci si perde,
     * e tornare a oggi diventa un problema da risolvere invece di un gesto.
     */
    private static final int FURTHEST_MONTH = 12;

    public PlannedSessionController(PlannedSessionService planned,
            PlanProposalService proposals, TrainingPlanService plans, UserService users,
            AthleteEventService events, app.hybrx.service.ProgrammeService programme,
            app.hybrx.service.WeekRearrangementService rearrangements,
            CurrentUserProvider currentUserProvider) {
        this.planned = planned;
        this.proposals = proposals;
        this.plans = plans;
        this.users = users;
        this.events = events;
        this.programme = programme;
        this.rearrangements = rearrangements;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * @param mese quanti mesi in la' - o indietro - si sta sfogliando il calendario. Zero, e non
     *     nullo, e' il mese che si sta vivendo.
     * @param foglio quale foglio della seduta di {@code seduta} arriva aperto - {@code quando},
     *     {@code allenamento} o {@code nota}, i fogli delle caselle del suo pannello (06/10). E' il
     *     collegamento di una casella per chi non ha lo script, e il ritorno di un foglio respinto
     *     ({@link #refuse}). Un altro valore, o senza la seduta, non apre niente.
     * @param abitudini presente (anche vuoto) quando la riga «Come organizzi la settimana» e' stata
     *     toccata senza script: la pagina arriva con il foglio delle abitudini gia' aperto. Il valore
     *     non si legge - decide solo se il foglio nasce aperto.
     * @param pagina la pagina di «Fuori da questa settimana», da zero, dieci righe l'una. Nullo e' la
     *     prima, salvo che si arrivi da una seduta che sta in un'altra: allora e' quella. Una pagina
     *     oltre la fine e' l'ultima ({@link Pages#within}).
     */
    @GetMapping("/planned")
    public String agenda(@RequestParam(required = false) Integer mese,
            @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) UUID seduta,
            @RequestParam(required = false) String foglio,
            @RequestParam(required = false) String abitudini,
            @RequestParam(required = false) Integer pagina, Model model) {
        CurrentUser user = currentUserProvider.get();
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
          <dialog> della pagina lo confronta con il proprio id. Qui e' quello delle abitudini, che
          prima si apriva solo con lo script (un <button> che senza script non faceva niente); su
          /programmazione e' «Nuova seduta» (weekly()).

          E NON INSIEME AL PANNELLO DI UNA SEDUTA: con ?seduta e ?abitudini nello stesso indirizzo
          arrivavano aperti tutti e due, il foglio modale sopra al pannello chiesto (verifiche del
          26/09). Vince la seduta, che e' la cosa per cui si arriva - e con ?foglio il foglio di una
          sua casella (06/10), che ha lei per id: «quando-ID».
        */
        Object open = model.getAttribute("openSession");
        // foglio != null prima: un Set.of(...) che si chiede di null lancia, non risponde falso.
        model.addAttribute("openSheet", open != null && foglio != null && SESSION_SHEETS.contains(foglio)
                ? foglio + "-" + open
                : abitudini != null && open == null ? "week-habits" : null);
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
        weekHabits(user.id(), model);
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
        /*
          «FUORI DA QUESTA SETTIMANA» SI SFOGLIA, dieci righe per volta (Luca, 28/09: «aggiungi una logica di
          paginazione di 10 elementi per volta»): l'elenco arriva fino a un mese avanti piu' tutto cio' che
          e' rimasto indietro, e ogni riga porta con se' il suo pannello - trenta righe erano trenta pannelli
          in pagina. La lista e' gia' limitata dal servizio (una finestra, non uno storico), quindi si taglia
          qui e non con una query. Il numero della pagina e' quello di casa (HistoryAndRecordsService.A_PAGE):
          un pager che conta dieci di qua e trenta di la' e' un pager da imparare due volte.

          La pagina la sceglie chi scrive l'indirizzo, e si limita: sotto zero e' la prima, oltre la fine e'
          l'ultima - dopo aver eliminato l'ultima riga dell'ultima pagina si torna li', non su una pagina
          vuota. Senza ?pagina= e con una seduta chiesta, e' la pagina che la contiene: il pannello che la
          apre esiste solo se la riga e' in pagina, come per la settimana (weekOffsetOf).
        */
        int perPage = HistoryAndRecordsService.A_PAGE;
        int lastPage = Math.max(0, (everyOutside.size() - 1) / perPage);
        int wantedPage = pagina != null ? Pages.within(pagina) : pageOf(everyOutside, seduta, perPage);
        int shownPage = Math.min(wantedPage, lastPage);
        var outside = everyOutside.subList(Math.min(everyOutside.size(), shownPage * perPage),
                Math.min(everyOutside.size(), (shownPage + 1) * perPage));
        model.addAttribute("planned", outside);
        model.addAttribute("plannedTotal", everyOutside.size());
        model.addAttribute("plannedPage", shownPage);
        // Le due frecce dell'elenco portano la settimana e il mese che si guardano (sfogliare l'elenco non
        // deve riportare a oggi) e l'ancora, cosi' lo schermo resta sull'elenco.
        model.addAttribute("plannedBack", shownPage > 0
                ? agendaAt(week, centreMonth(mese), shownPage - 1) + "#fuori" : null);
        model.addAttribute("plannedForward", shownPage < lastPage
                ? agendaAt(week, centreMonth(mese), shownPage + 1) + "#fuori" : null);
        rememberWhereTheAgendaIs(AGENDA_PAGE, shownPage);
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
        var marked = events.between(user.id(), firstShown, lastShown);
        var agendaWeek = bareWeek.stream()
                .map(slot -> slot.withEvents(marked))
                .toList();
        model.addAttribute("agendaWeek", agendaWeek);
        whereTheOpenSessionIs(agendaWeek, outside, model);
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
        // The coach's proposed week, when there is one waiting to be agreed to, and whether the
        // button that asks for one is worth drawing at all — some installations have no provider.
        model.addAttribute("proposal", proposals.current(user.id()).orElse(null));
        model.addAttribute("canPropose", proposals.isAvailable());
        // The three questions, pre-filled with what was answered last time.
        model.addAttribute("intake", users.getIntake(user.id()));
        // And what they train, how often. Same two answers the goals page takes, asked again on the
        // form that spends the interaction: the coach's week is bounded by the declared disciplines,
        // so without them the button returns an empty week and nothing says why.
        model.addAttribute("load", TrainingLoadForm.of(users.getDisciplines(user.id())));
        return "training/planned";
    }

    /** Il mese chiesto, entro un anno per parte: e' lo stesso numero che la pagina ricorda. */
    private static int centreMonth(Integer requested) {
        return Math.max(-FURTHEST_MONTH, Math.min(FURTHEST_MONTH, requested == null ? 0 : requested));
    }

    /** La pagina che contiene la seduta chiesta, o la prima se non e' nell'elenco. */
    private static int pageOf(List<app.hybrx.dto.PlannedSessionView> every, UUID session, int perPage) {
        if (session == null) {
            return 0;
        }
        for (int i = 0; i < every.size(); i++) {
            if (session.equals(every.get(i).id())) {
                return i / perPage;
            }
        }
        return 0;
    }

    /**
     * Dove sta il pannello della seduta che arriva aperta, e cosa fare se non c'e'.
     *
     * <p>I pannelli sono quelli delle sedute dei giorni non passati della griglia e quelli delle
     * righe fuori settimana: nessun altro. Due cose dipendono da dove sta quello chiesto:
     * <ul>
     *   <li><b>la piega della settimana</b> arriva aperta quando il pannello e' li' dentro
     *       ({@code openSessionInWeek}), anche se l'atleta l'aveva chiusa: <i>«deve aprirmi "la tua
     *       settimana" con l'attivita' di corsa giovedi' aperta e modificabile»</i>, e una piega
     *       chiusa sopra al pannello chiesto non mostra niente (verifica delle regole, 26/09);</li>
     *   <li><b>un rifiuto senza il suo pannello</b> va in cima ({@code plannedError}): la seduta
     *       eliminata da un'altra scheda, un giorno diventato passato. La frase si leggeva solo dentro
     *       al pannello, e la pagina tornava quieta con la modifica non salvata (verifica del server,
     *       26/09, D1).</li>
     * </ul>
     *
     * <p>L'oggi e' quello che {@code ThemeAdvice} mette in ogni pagina, lo stesso che il template
     * confronta: una seconda lettura dell'orologio qui sarebbe una seconda risposta.
     */
    private static void whereTheOpenSessionIs(List<PlannedSessionService.AgendaDay> week,
            List<app.hybrx.dto.PlannedSessionView> outside, Model model) {
        Object open = model.getAttribute("openSession");
        LocalDate today = model.getAttribute("today") instanceof LocalDate day ? day : null;
        boolean inWeek = open != null && week.stream()
                .filter(slot -> today == null || !slot.isPast(today))
                .flatMap(slot -> slot.sessions().stream())
                .anyMatch(session -> open.equals(session.id()));
        boolean inARow = open != null && outside.stream()
                .anyMatch(session -> open.equals(session.id()));
        model.addAttribute("openSessionInWeek", inWeek);
        Object refused = model.getAttribute("sessionError");
        if (refused != null && !inWeek && !inARow) {
            model.addAttribute("plannedError", refused);
        }
    }

    /**
     * Il lunedi' e la domenica di una settimana, scritti come si leggono.
     *
     * <p>Il mese si nomina una volta sola quando i sette giorni ci stanno dentro — <i>"5 - 12
     * ottobre"</i> — e due volte quando la settimana scavalca — <i>"29 settembre - 5 ottobre"</i>.
     * Senza quella distinzione una settimana a cavallo direbbe "29 - 5 ottobre", che e' una data
     * che non esiste.
     *
     * <p>Dai nomi dei mesi di Java e non da dodici chiavi per lingua: i nomi dei mesi non sono una
     * cosa di cui questa applicazione debba mantenere una traduzione.
     */
    private static String weekRange(java.time.LocalDate monday, java.time.LocalDate sunday) {
        java.util.Locale locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        var withMonth = java.time.format.DateTimeFormatter.ofPattern("d MMMM", locale);
        var dayOnly = java.time.format.DateTimeFormatter.ofPattern("d", locale);
        return (monday.getMonth() == sunday.getMonth() ? dayOnly : withMonth).format(monday)
                + " – " + withMonth.format(sunday);
    }

    /**
     * Programmare una settimana: chiederla a Hybrx, o scriverla a mano.
     *
     * <p>Nata spezzando questa pagina in due. Faceva quattro cose — il calendario del mese, la
     * settimana con gli spostamenti, la proposta del coach e l'inserimento manuale — e le prime due
     * rispondono a <i>«com'è messa la mia settimana»</i> mentre le seconde due a <i>«cosa ci metto
     * dentro»</i>. Chieste separate, con il calendario tolto di qui.
     *
     * <p>LO STESSO MODELLO DELL'ALTRA, e non è pigrizia: le due pagine condividono quasi tutto —
     * la settimana, le discipline, le schede, la proposta in attesa — e la parte che non serve qui è
     * il calendario del mese, che costa una lettura già fatta per la striscia. Due costruttori di
     * modello diversi vorrebbero dire due posti in cui ricordarsi di aggiungere un dato, ed è così
     * che una delle due pagine comincia a sapere qualcosa che l'altra non sa.
     *
     * <p><b>Il foglio «Nuova seduta» vive qui</b> (mock 04, taglio 3 del 26/09): un modulo, due
     * passi. Il {@code +} di un giorno e la casella libera del mese, sull'agenda, portano qui con il
     * giorno dentro, come portavano al modulo lungo di prima - la divisione dei compiti che Luca ha
     * chiesto il 14/09, e che il mock (il foglio aperto dall'agenda) avrebbe disfatto.
     *
     * @param nuova presente quando il foglio deve arrivare aperto: vuoto dal comando della pagina
     *     senza script, con il giorno dal {@code +} o dalla casella del mese. Il giorno non si crede
     *     oltre l'essere ristampato in un campo data: quello che decide e' il giorno inviato, che
     *     passa dallo stesso parser di uno scritto a mano. Un valore storto apre il foglio vuoto
     *     invece di rompersi. Era {@code ?day=}: da quando lo manda solo il {@code +}, uno basta.
     * @param da {@code agenda} quando il foglio si apre dall'agenda (05/10), {@code dashboard} quando lo apre «Aggiungi
     *     attivita'» sotto la settimana della home (06/10): salvando si torna li', e la X ci riporta
     *     ({@code newSessionClose}). Ogni altro valore e' ignorato; l'indirizzo di ritorno non arriva mai dalla
     *     richiesta.
     */
    @GetMapping("/programmazione")
    public String weekly(@RequestParam(required = false) String nuova,
            @RequestParam(required = false) String da, Model model) {
        agenda(null, null, null, null, null, null, model);
        if (FROM_AGENDA.equals(da) || FROM_HOME.equals(da)) {
            model.addAttribute("newSessionBack", da);
        }
        /*
          LA X RIPORTA DA DOVE SI E' VENUTI (06/10): aperto dalla home o dall'agenda, chiudere il foglio lasciava
          l'atleta su /programmazione, una pagina che non aveva aperto. Il ritorno arriva da ?da o, dopo un rifiuto,
          dal flash; l'indirizzo lo scrive il server, mai la richiesta.
        */
        Object back = model.getAttribute("newSessionBack");
        model.addAttribute("newSessionClose", FROM_HOME.equals(back) ? HOME_WEEK
                : FROM_AGENDA.equals(back) ? agendaWhereItWas() : null);
        /*
          Il foglio arriva aperto quando lo si e' chiesto (?nuova) e quando un invio e' stato
          respinto: la frase sta dentro, e un errore in un foglio chiuso non lo legge nessuno. E il
          giorno scelto arriva in flash con l'errore: qui non lo si riscrive, altrimenti il foglio si
          riaprirebbe con la frase e senza il giorno (critica al piano, S1).
        */
        boolean refused = model.containsAttribute("newSessionError");
        model.addAttribute("openSheet", nuova != null || refused ? "new-session" : null);
        if (!model.containsAttribute("chosenDay")) {
            model.addAttribute("chosenDay", parseDay(nuova));
        }
        return "training/weekly";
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
     * Asks the coach for a week.
     *
     * <p>Costs one AI interaction from the athlete's own daily allowance, because they asked for it.
     * Nothing it returns is in their plan yet: the reply is stored as a proposal and shown for
     * approval, session by session.
     */
    @PostMapping("/planned/propose")
    public String propose(@ModelAttribute TrainingLoadForm load, RedirectAttributes redirect) {
        // Le discipline si salvano prima di chiedere la settimana: quello che l'atleta ha appena
        // dichiarato e' cio' attorno a cui la settimana va costruita, e sopravvive a un fornitore
        // che non risponde.
        //
        // Le tre domande non sono piu' qui. Sono la situazione ferma dell'atleta - obiettivi,
        // infortuni, patologie alimentari - e si rispondono quando si impostano gli obiettivi:
        // riproporle a ogni settimana e' chiedere di riscrivere quello che l'applicazione sa gia'.
        // Al loro posto una sola casella, "hai qualche novita' da dirmi?", che non si salva perche'
        // parla di questa settimana e la prossima sarebbe sbagliata.
        UUID athlete = currentUserProvider.get().id();
        users.updateDisciplines(athlete, load.selectedDisciplines());
        String errorKey = proposals.propose(athlete, load.getNews());
        return answer(errorKey, "planned.propose.ready", redirect, WEEKLY);
    }

    /**
     * Takes the sessions the athlete ticked into their plan, and clears the proposal.
     *
     * <p>Only the ticked ones. Unticking everything and pressing accept is the same as discarding
     * it, which is the honest reading of that gesture rather than an error to complain about.
     */
    @PostMapping("/planned/propose/accept")
    public String acceptProposal(@RequestParam(name = "keep", required = false) List<UUID> keep,
            @RequestParam java.util.Map<String, String> fields, RedirectAttributes redirect) {

        int accepted = proposals.accept(currentUserProvider.get().id(), keep, daysIn(fields));
        return answer(null, accepted > 0 ? "planned.propose.accepted" : "planned.propose.discarded",
                redirect);
    }

    /**
     * The day each session was dragged to, read out of the form.
     *
     * <p>One hidden field per session, named {@code day-<id>}, rewritten by the drag. The whole
     * rearrangement therefore arrives in this one post rather than one post per drag — which is what
     * it used to be, and made moving four sessions four page loads.
     *
     * <p>A field with an unreadable date is skipped rather than refused: the session then keeps the
     * day the coach gave it. Losing a session the athlete asked to keep because a hidden field was
     * malformed would be the wrong trade, and the service checks the date against the week's window
     * again anyway.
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
                // Not an id, or not a date. Nothing to do: the proposed day stands.
            }
        });
        return days;
    }

    /**
     * Moves a proposed session to another day.
     *
     * <p>What makes the proposal something the athlete shapes rather than only accepts or refuses:
     * the coach picks Thursday, they know Thursday is the school run, and they put it on Friday
     * without spending another interaction on a whole new week.
     *
     * <p>A plain form post, so it works with a dragged session and with the day picker beside it. The
     * day arrives as a string and is parsed in the service, like every other date on this page: a
     * malformed one is a refusal, never a 400 page.
     */
    @PostMapping("/planned/propose/move")
    public String moveProposed(@RequestParam(required = false) UUID sessionId,
            @RequestParam(required = false) String day, RedirectAttributes redirect) {

        java.time.LocalDate target;
        try {
            target = java.time.LocalDate.parse(day == null ? "" : day.strip());
        } catch (RuntimeException notADate) {
            return answer("planned.error.day", null, redirect);
        }
        boolean moved = sessionId != null
                && proposals.moveProposed(currentUserProvider.get().id(), sessionId, target);
        return answer(moved ? null : "planned.propose.error.notMoved", "planned.propose.moved",
                redirect, WEEKLY);
    }

    /** Throws the proposal away. It was never the athlete's, so nothing is kept. */
    @PostMapping("/planned/propose/discard")
    public String discardProposal(RedirectAttributes redirect) {
        proposals.discard(currentUserProvider.get().id());
        return answer(null, "planned.propose.discarded", redirect, WEEKLY);
    }

    /**
     * Come l'atleta organizza la settimana: quello che ha scelto, e quello che lo storico dice.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>. Il
     * coach riorganizza la settimana con queste regole ({@code WeekRearranger}); qui l'atleta le
     * vede e le cambia, e vede anche da dove vengono - «dal tuo storico» non è «l'hai scelto tu».
     */
    private void weekHabits(java.util.UUID userId, Model model) {
        java.util.Locale locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        app.hybrx.service.WeekHabits.Learned learned = rearrangements.learned(userId);
        String apart;
        if (stated.separateRunAndGym() != null) {
            apart = stated.separateRunAndGym() ? "statedApart" : "statedTogether";
        } else if (learned.apart() != null) {
            apart = learned.apart() ? "learnedApart" : "learnedTogether";
        } else {
            apart = "unknown";
        }
        model.addAttribute("habitsApart", apart);
        model.addAttribute("habitsStated", stated.separateRunAndGym() == null ? ""
                : stated.separateRunAndGym() ? "apart" : "together");
        model.addAttribute("habitsNever", stated.neverTrainDays().stream()
                .map(java.time.DayOfWeek::name).toList());
        model.addAttribute("habitsNeverLabel", stated.neverTrainDays().stream().sorted()
                .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, locale))
                .collect(java.util.stream.Collectors.joining(", ")));
        model.addAttribute("habitsOftenLabel", learned.oftenSkipped().stream().sorted()
                .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, locale))
                .collect(java.util.stream.Collectors.joining(", ")));
        model.addAttribute("habitDays", app.hybrx.dto.WeekdayChoice.week(locale));
    }

    /**
     * Salva come l'atleta organizza la settimana.
     *
     * <p>Tutto quello che arriva è controllato qui: un valore sconosciuto per la separazione vale
     * «non l'ho detto», un giorno che non è un giorno si ignora. Sono impostazioni, non testo libero,
     * e nessuna delle due arriva mai al modello come istruzione: il coach le legge come fatti.
     */
    @PostMapping("/planned/abitudini")
    public String saveHabits(@RequestParam(required = false) String apart,
            @RequestParam(name = "never", required = false) List<String> never,
            RedirectAttributes redirect) {
        Boolean separate = "apart".equals(apart) ? Boolean.TRUE
                : "together".equals(apart) ? Boolean.FALSE : null;
        java.util.Set<java.time.DayOfWeek> days = java.util.EnumSet.noneOf(java.time.DayOfWeek.class);
        for (String raw : never == null ? List.<String>of() : never) {
            try {
                days.add(java.time.DayOfWeek.valueOf(raw));
            } catch (IllegalArgumentException | NullPointerException notADay) {
                // Ignorato: un giorno che non è un giorno non si salva e non si spiega.
            }
        }
        users.updateWeekPreferences(currentUserProvider.get().id(), separate, days);
        redirect.addFlashAttribute("successKey", "planned.habits.saved");
        return "redirect:" + agendaWhereItWas();
    }

    /**
     * Writes one down, from the «Nuova seduta» sheet on {@code /programmazione}.
     *
     * <p>Every field arrives as a string and is parsed in the service: four of the seven are
     * optional, and an empty input bound onto a {@code LocalTime} is a 400 page rather than a
     * sentence the athlete can read.
     *
     * <p><b>Respinta, torna dentro al foglio</b>: la frase in {@code newSessionError} e non in cima
     * alla pagina, e la pagina riapre il foglio (weekly()) <b>com'era scritto</b> - la disciplina, il
     * giorno, l'ora, i numeri, la scheda, la nota ({@code newSession}) - sul passo che contiene il
     * campo sbagliato ({@code newSessionStep}). Tornava sul passo 1 con la disciplina rimessa a
     * «Corsa»: chi correggeva solo i chilometri salvava una corsa al posto della camminata (verifica
     * nel browser, 26/09).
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
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        PlannedSessionForm written =
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note, stations);
        String errorKey = planned.schedule(user.id(), written);
        String origin = FROM_AGENDA.equals(back) || FROM_HOME.equals(back) ? back : null;
        if (errorKey != null) {
            if (origin != null) {
                redirect.addFlashAttribute("newSessionBack", origin);
            }
            redirect.addFlashAttribute("newSessionError", errorKey);
            redirect.addFlashAttribute("chosenDay", parseDay(day));
            redirect.addFlashAttribute("newSession", written);
            redirect.addFlashAttribute("newSessionStep", SECOND_STEP.contains(errorKey) ? 2 : 1);
            return "redirect:" + WEEKLY;
        }
        // Dall'agenda si torna all'agenda, alla settimana che si guardava (05/10); dalla home alla sua settimana
        // (06/10); dalla pagina, alla pagina.
        return answer(null, "planned.saved", redirect,
                FROM_HOME.equals(origin) ? HOME_WEEK : FROM_AGENDA.equals(origin) ? AGENDA : WEEKLY);
    }

    /** Il foglio «Nuova seduta» aperto dall'agenda: uno dei due ritorni diversi da {@link #WEEKLY} che {@link #add} conosce. */
    static final String FROM_AGENDA = "agenda";

    /** Il foglio «Nuova seduta» aperto da «Aggiungi attivita'» sulla home (06/10): l'altro ritorno, a {@link #HOME_WEEK}. */
    static final String FROM_HOME = "dashboard";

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
            "planned.error.stations", "allenamento");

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
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        PlannedSessionForm written =
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note, stations);
        String errorKey = planned.update(user.id(), sessionId, written);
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
     * Saves a whole rearrangement of the week at once.
     *
     * <p><i>"Ora spostando una sessione automaticamente ricarica la pagina, non va bene."</i> It did:
     * every drop submitted the moved session's own form, so four moves were four page loads, each one
     * throwing away the scroll position and the drag that was half thought through. The agenda now
     * keeps the moves on the page and this is where they all land, once, when the athlete presses
     * save.
     *
     * <p>Same wire shape as accepting a proposed week - one {@code day-<id>} field per session,
     * rewritten by the drag - so both weeks are read by the same {@link #daysIn} and there is one
     * format to understand rather than two.
     *
     * <p>The per-session mover underneath stays as it is, and stays a post of its own: it is the path
     * for an athlete with no JavaScript, who has no drag to save and no button to press here.
     */
    @PostMapping("/planned/move")
    public String moveMany(@RequestParam java.util.Map<String, String> fields,
            RedirectAttributes redirect) {

        PlannedSessionService.Rearranged done =
                planned.moveAll(currentUserProvider.get().id(), daysIn(fields));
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

        boolean saved = planned.explainSkip(currentUserProvider.get().id(), sessionId,
                SkipReason.from(why), note, moveTo);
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
        planned.skip(currentUserProvider.get().id(), sessionId);
        return answer(null, "planned.skipped", redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
    }

    /** Back to planned, for a skip made by mistake. */
    @PostMapping("/planned/{sessionId}/reopen")
    public String reopen(@PathVariable UUID sessionId,
            @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        planned.reopen(currentUserProvider.get().id(), sessionId);
        return answer(null, "planned.reopened", redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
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
        return answer(null, "planned.deleted", redirect, fromTheHome(back) ? HOME_WEEK : AGENDA);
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
     * Lo stesso, ma tornando dove si era.
     *
     * <p>Le due pagine sono nate da una sola, e questa e' la conseguenza che si dimentica: chiedere
     * una settimana al coach, spostarne una seduta e scriverne una a mano si fanno su
     * {@code /programmazione}, e rimandare all'agenda come faceva prima vorrebbe dire sbalzare
     * l'atleta su un'altra pagina a ogni gesto. Dal 26/09 la seduta scritta a mano nasce nel foglio
     * «Nuova seduta», che si chiude salvando: la terza seduta di fila si scrive riaprendolo.
     *
     * <p>Accettare la proposta e' l'unica eccezione, e va nell'altro verso: quelle sedute ora sono
     * nella settimana, e la settimana sta sull'agenda.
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

    private static final String AGENDA_WEEK = "hybrx.agenda.week";
    private static final String AGENDA_MONTH = "hybrx.agenda.month";
    /** La pagina di «Fuori da questa settimana»: dopo un gesto sulla riga si torna a quella. */
    private static final String AGENDA_PAGE = "hybrx.agenda.page";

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

    /** E dove si torna dopo aver chiesto o scritto qualcosa. */
    private static final String WEEKLY = "/programmazione";

    private static LocalDate earliest(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
