package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The agenda page, and the three faults reported against it in one sitting.
 *
 * <p>All three came from the same thing: a week grid was added beside a list that already existed,
 * and nobody decided what each of the two was for. <i>"Questa schermata è un casino, ripete le stesse
 * cose e non si capisce a cosa dovrebbe servire."</i>
 */
class AgendaPageTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    /* /planned e' stata spezzata in due: il calendario e la settimana restano qui, chiedere una
       settimana e scriverla a mano sono su /programmazione. Le prove che riguardano quei due blocchi
       leggono l'altra pagina. */
    private static final Path WEEKLY = Path.of("src/main/resources/templates/training/weekly.html");
    private static final Path ACTIONS =
            Path.of("src/main/resources/templates/fragments/planned-actions.html");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/PlannedSessionService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Seven rows, and a month calendar for everything past them.
     *
     * <p>The grid used to grow a second week of rows at the weekend, with a "SETTIMANA PROSSIMA"
     * divider between them. Two faults lived there: the divider was written as a second
     * {@code th:each} over the same list, which does not interleave but emits every divider and then
     * every day — it printed the label above a Monday already gone — and the rows themselves were
     * seven days chosen by the day somebody happened to look, so anybody opening the page midweek
     * could see nothing beyond Sunday.
     *
     * <p>Both go away with the same change: the week is always its own seven rows, and what lies
     * beyond them is a calendar of the whole month. Asked for in those words — "la settimana
     * prossima deve mostrare calendario del mese completo".
     */
    @Test
    @DisplayName("the week is seven rows, and the month beyond it is a calendar")
    void theWeekIsAWeekAndTheMonthIsACalendar() throws IOException {
        String page = read(PAGE);

        assertThat(page)
                .as("one iteration, on a block that emits no tag of its own")
                .contains("<th:block th:each=\"slot : ${agendaWeek}\">");
        assertThat(page)
                .as("no divider and no second week of rows to divide")
                .doesNotContain("agenda-week-break");
        assertThat(read(SERVICE))
                .as("the grid is this week, whatever day it is read on: Monday to Sunday, and the"
                        + " day it happens to be read on decides nothing about where it starts")
                .contains("for (LocalDate day = week.monday(); !day.isAfter(week.sunday());");

        // Un mese solo, servito dal server: il carosello a tre pannelli e' stato tolto perche' su
        // questa pagina il dito trascina gli allenamenti, e nasceva per giunta sul mese SCORSO.
        // Vedi TheMonthLeafsThroughTest, che tiene l'assenza della pista.
        assertThat(page)
                .as("and the month is drawn as a calendar under it")
                .contains("${month.cells()}")
                .contains("agenda-month-grid");
        assertThat(read(SERVICE))
                .as("whole weeks, so the columns are weekdays all the way down")
                .contains("previousOrSame(java.time.DayOfWeek.MONDAY)");
    }

    /**
     * A day on the calendar opens the form on that day, with a link rather than a script.
     *
     * <p>The Content-Security-Policy has no {@code unsafe-inline}, and a calendar that only comes
     * alive once a file has arrived is a calendar that does nothing on a slow connection. Days
     * already gone are not links at all: nobody plans backwards, and a control that refuses every
     * press is worse than no control.
     */
    @Test
    @DisplayName("tapping a day opens the form on it, and the past is not tappable")
    void aDayOpensTheForm() throws IOException {
        String page = read(PAGE);

        assertThat(page)
                .as("only from today onwards")
                .contains("th:if=\"${cell.isPlannable() and !cell.hasEvent()}\"")
                .contains("th:if=\"${!cell.isPlannable() and !cell.hasEvent()}\"");
        // E una casella con una data segnata porta a quella data, non al modulo delle sedute:
        // "anche toccando dal calendario del mese deve aprirmi un form per modificare o cancellare
        // un evento". Vale anche all'indietro - non si programma nel passato, ma una gara di ieri
        // si corregge eccome, ed e' proprio il caso in cui la data era sbagliata.
        assertThat(page)
                .as("una casella con un evento porta all'evento, anche nel passato")
                .contains("th:if=\"${cell.hasEvent()}\"")
                .contains("@{/events(edit=${cell.eventId()})}");
        // La casella porta al foglio «Nuova seduta» su /programmazione, dove l'inserimento a mano si
        // e' trasferito con la divisione (dal 26/09 e' un foglio a due passi), e porta il giorno con
        // se': una casella che aprisse un modulo vuoto sarebbe una casella che fa battere di nuovo la
        // data appena toccata. Resa, non letta: e' l'indirizzo che la pagina scrive a contare.
        String rendered = AgendaPages.planned(model -> { });
        assertThat(rendered).contains("href=\"/programmazione?nuova="
                + AgendaPages.OGGI.plusDays(1) + "&amp;da=agenda#nuova-seduta\"");
        assertThat(AgendaPages.element(AgendaPages.weekly(model -> model.put("chosenDay",
                        AgendaPages.OGGI.plusDays(1).toString())), "id=\"new-session-day\""))
                .as("and the sheet opens on the day that was tapped")
                .contains("value=\"" + AgendaPages.OGGI.plusDays(1) + "\"");
        // ---------- l'ordine si e' rovesciato, ed e' la seconda volta ----------
        //
        // Il calendario era salito in cima quando era ancora la MAPPA del mese e la settimana era
        // una lista da leggere: una mappa si guarda prima di scendere nei dettagli, e fu chiesto
        // indicando il punto. Quella ragione era giusta allora e non lo e' piu'.
        //
        // Adesso la settimana e' un EDITOR - sette colonne che si toccano, si trascinano, hanno
        // ognuna il proprio piu' e si sfogliano avanti e indietro - e si apre questa pagina per
        // spostare qualcosa, non per guardare il mese. Chiesto di nuovo indicando il punto, con una
        // freccia sul rendering: "sposta «la tua settimana» sopra al calendario mensile".
        //
        // Quello che si fa sta sopra, quello che si controlla sta sotto. Il legame fra il
        // calendario e il modulo regge comunque, ed e' quello che il resto di questa prova
        // sorveglia: toccare un giorno libero ci porta, con il giorno gia' dentro.
        assertThat(page.indexOf("class=\"card agenda-week-card\""))
                .as("la settimana apre la pagina, e il calendario del mese sta sotto")
                .isGreaterThan(0)
                .isLessThan(page.indexOf("class=\"agenda-month\""));
        // Il modulo non e' piu' sotto il calendario: e' il foglio di /programmazione, dove la casella
        // porta. Quello che resta da tenere fermo e' che ci sia, e che accetti il giorno arrivato di la'.
        assertThat(read(WEEKLY))
                .as("and the sheet is where the tapped day lands")
                .contains("id=\"new-session\"");
        assertThat(read(Path.of(
                "src/main/java/app/hybrx/controller/PlannedSessionController.java")))
                .as("read back as a date, so nothing else can reach the field")
                .contains("java.time.LocalDate.parse(day.strip()).toString()");
    }

    /**
     * Only three disciplines can be written down, and one that is already stored survives an edit.
     *
     * <p>Dal 03/10 si pianifica ogni disciplina dichiarabile (Luca: <i>«rendile tutte discipline»</i>); erano tre,
     * <i>«permettere di inserire solo allenamento di corsa camminata e palestra»</i>. The dropdown is not the control:
     * the server accepts the same list, or changing the posted value would plan something else.
     *
     * <p>The exception is a session that already carries something else — planned before the list
     * narrowed, or accepted from a coach's week, which is held to the athlete's declared disciplines
     * instead. Moving one of those to another day must not silently turn it into a run.
     */
    @Test
    @DisplayName("the declarable disciplines to choose from, and an older one is not rewritten")
    void theDeclarableCanBePlanned() throws IOException {
        assertThat(app.hybrx.model.SportType.plannable()).isEqualTo(app.hybrx.model.SportType.declarable());
        assertThat(read(Path.of(
                "src/main/java/app/hybrx/controller/PlannedSessionController.java")))
                .as("the form offers that list")
                .contains("SportType.plannable()");
        assertThat(read(SERVICE))
                .as("and the server accepts that list, plus whatever the session already was")
                .contains("if (!SportType.plannable().contains(sport) && sport != alreadyStored) {")
                .contains("parse(userId, form, found.get().getSport())");
        assertThat(read(ACTIONS))
                .as("the edit control keeps a discipline it could not otherwise show")
                .contains("th:if=\"${!sports.contains(entry.sport())}\"");
    }

    /**
     * Asking the coach for a week is the first thing on the page, and it is closed.
     *
     * <p>It used to be the last, open, with its three questions spread out under it — four fields
     * and an expensive button, below the week, the calendar and the manual form. "Cosi' togliamo dal
     * fondo che e' inutile", and down there it genuinely was: anybody who had scrolled that far had
     * already planned by hand, and anybody who wanted a week from the coach had to scroll past
     * everything to find it.
     *
     * <p>Closed, because it is the only control on the page that spends an interaction: one left
     * open invites a press out of habit, and this asks for a decision every time.
     *
     * <p>What is inside it now includes the disciplines. That is not a question added for the sake
     * of it — the coach's proposal is bounded by the disciplines the athlete has declared, so
     * somebody who had never opened the goals page pressed the button, spent the interaction, and
     * was handed an empty week with nothing on screen saying why.
     */
    @Test
    @DisplayName("the ask-for-a-week fold is first, closed, and carries what it needs")
    void askingForAWeekComesFirstAndClosed() throws IOException {
        String page = read(PAGE);

        String weekly = read(WEEKLY);
        int fold = weekly.indexOf("class=\"propose-card\"");
        assertThat(fold).as("the fold").isGreaterThan(0);
        assertThat(fold)
                .as("prima del comando che apre il foglio per scrivere una seduta a mano: chiedere"
                        + " viene prima di battere")
                .isLessThan(weekly.indexOf("id=\"nuova-seduta\""));
        page = weekly;
        // Da chiusa la riga E' il bottone rosa, non una riga di intestazione: "il bottone deve
        // rimanere cosi'". Aperta smette di esserlo, e il rosa resta solo su quello che invia.
        assertThat(page.substring(fold, page.indexOf("</summary>", fold)))
                .as("closed, the summary is the primary button itself")
                .contains("class=\"btn btn-primary propose-open\"");
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .as("and stops being one when it opens, so only the submit stays pink")
                .contains(".propose-card[open] > .propose-open {");
        // Il solo tag di apertura, non tutto cio' che sta fino a </summary>: li' dentro c'e' anche
        // il testo segnaposto "tap to open", che contiene la parola e faceva fallire il controllo.
        String tag = page.substring(page.lastIndexOf("<details", fold),
                page.indexOf('>', fold) + 1);
        assertThat(tag).as("closed: a <details> with no open attribute").doesNotContain(" open");
        assertThat(page.substring(fold))
                .as("the chevron every other fold uses, so it reads as one")
                .contains("class=\"session-detail-mark\"");

        String inside = page.substring(fold, page.indexOf("</details>", fold));
        assertThat(inside)
                .as("one question about what has changed, and the disciplines, in the one form "
                        + "that spends an interaction")
                .contains("#{planned.propose.news}")
                .contains("th:placeholder=\"#{planned.propose.news.hint}\"")
                .contains("th:object=\"${load}\"")
                .contains("weeklySessions")
                .contains("#{planned.propose.cost}");
        assertThat(inside)
                .as("and not the three standing questions: those belong to setting the goals, and "
                        + "asking them again every week is asking somebody to retype what we know")
                .doesNotContain("fragments/intake");

        assertThat(read(Path.of(
                "src/main/java/app/hybrx/controller/PlannedSessionController.java")))
                .as("the disciplines are stored before the week is asked for; the news are not "
                        + "stored at all, because they are about this week")
                .contains("users.updateDisciplines(athlete, load.selectedDisciplines());")
                .contains("proposals.propose(athlete, load.getNews());")
                .doesNotContain("users.saveIntake");
    }

    /**
     * I giorni passati ci sono, e mostrano il consuntivo — non il programma.
     *
     * <p><b>Questa riga si è mossa tre volte, e le tre richieste vanno lette insieme.</b> Prima
     * partiva dal lunedì; poi <i>"non mostrare mai attività programmate, eseguite, saltate o scadute
     * in giornate antecedenti la data odierna nella sezione attività programmate, sono inutili"</i>;
     * adesso <i>"mostra sempre settimana intera con attività completate come in homepage"</i>.
     *
     * <p>Non si sono contraddetti: <b>chiedevano cose diverse sullo stesso posto</b>. Quello che era
     * inutile era il PROGRAMMA di un giorno andato — un cerchio da toccare, trascinare e saltare che
     * non serviva più a niente, cioè una riga che occupa spazio e rifiuta ogni gesto. Quello che è
     * stato chiesto adesso è il CONSUNTIVO, che è la cosa per cui si apre la pagina di sabato.
     *
     * <p>Quindi la prova sorveglia la distinzione, che è la sola cosa che tiene insieme le tre
     * richieste: sette colonne, e in un giorno passato niente sedute, niente campi da salvare e
     * niente "+" — solo cosa è successo.
     *
     * <p>E continua a sorvegliare che il <b>vecchio impianto</b> non torni: la query dedicata, il
     * tipo che ne portava i risultati e il markup che li disegnava se ne sono andati, e non servono —
     * l'esito lo calcola la funzione che disegna la striscia della home. Un pezzo tenuto «per
     * sicurezza» è un pezzo che qualcuno rimette a schermo credendo di riparare una dimenticanza.
     */
    @Test
    @DisplayName("i giorni passati mostrano cosa è successo, non cosa era previsto")
    void pastDaysAreTheRecordAndNotThePlan() throws IOException {
        assertThat(read(SERVICE))
                .as("la griglia è la settimana intera")
                .contains("for (LocalDate day = week.monday(); !day.isAfter(week.sunday());");
        assertThat(read(SERVICE))
                .as("e l'esito viene dalla stessa lettura che disegna la home, non da una seconda"
                        + " scritta qui: due letture della stessa settimana che si contraddicono"
                        + " sono il difetto peggiore che questa pagina possa avere")
                .contains("WeekAtAGlance happened = oneWeek(")
                .doesNotContain("alreadyShown")
                .doesNotContain("record DoneRow");
        assertThat(read(PAGE))
                .as("né il markup di allora")
                .doesNotContain("agenda-item-actual")
                .as("e in un giorno passato non si programma e non si sposta")
                .contains("th:each=\"booked : ${slot.sessions()}\" th:unless=\"${slot.isPast(today)}\"")
                .contains("<a class=\"agenda-add\" th:unless=\"${slot.isPast(today)}\"");
    }

    /**
     * One session, one place on the page.
     *
     * <p>The grid and the list were the same sessions, one under the other, and only the list could
     * be acted on. They are split by which days they cover — the grid owns the week on the page, the
     * list holds what falls outside it (NothingOnTheAgendaIsDrawnTwiceTest keeps the split when the
     * week is browsed) — and both open the same panel, from one fragment, so that splitting them
     * costs the athlete nothing.
     */
    @Test
    @DisplayName("the list holds only what the grid cannot show, and both can act on a session")
    void nothingIsDrawnTwice() throws IOException {
        // That the page is given the remainder of the week it shows is proved on the real controller
        // (ANewSessionComesBackWhereItWasWrittenTest.theWeekOnThePageDecidesTheList): a reading of
        // the source here pinned a local variable's name and proved nothing more (26/09).
        String page = read(PAGE);
        assertThat(page)
                .as("the week grid renders the panel and the rows outside it the sheet, both from one definition each")
                .contains("~{fragments/planned-actions :: panel(${booked}, ${agendaWeek})}")
                .contains("~{fragments/planned-actions :: sheet(${entry})}");
        assertThat(read(ACTIONS))
                .as("and both carry the controls - skip, put back, delete - and the cells that correct it (06/10)")
                .contains("'/skip'").contains("'/reopen'").contains("'/delete'")
                .containsPattern("(?s)th:fragment=\"panel\\(entry, moveDays\\)\".*~\\{fragments/planned-actions :: cells\\(\\$\\{entry\\}\\)\\}.*th:fragment=\"sheet\\(entry\\)\".*~\\{fragments/planned-actions :: cells\\(\\$\\{entry\\}\\)\\}");
        assertThat(read(ACTIONS))
                .as("and deleting still asks first")
                .contains("data-confirm=#{planned.deleteConfirm}");
    }
}
