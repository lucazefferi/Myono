package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.controller.PlanBookController;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanCard;
import app.myono.dto.PlanWeekView;
import app.myono.dto.WeekdayChoice;
import app.myono.model.EventKind;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;

/**
 * «Piani di allenamento», «Nuovo piano» e il piano, resi davvero fino a {@code </main>}.
 *
 * <p>Pagine nuove del 03/10, con chiavi composte a runtime (gli scopi, il titolo della domanda per tipo
 * di data), un {@code choice} nella testata degli aperti, un pager con le parole risolte in un
 * {@code th:with} e un frammento con parametro dopo {@code </main>}: tutte cose che un'occhiata al
 * sorgente vede uguali scritte bene e scritte male, e che sbagliate fermano Thymeleaf a meta' pagina con
 * stato 200 (src/main/resources/templates/CLAUDE.md).
 */
class ThePlansPagesRenderTest {

    private static final UUID MARATHON = UUID.randomUUID();
    private static final UUID SWIM = UUID.randomUUID();
    private static final UUID RACE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);

    private static AthleteEventView race() {
        return new AthleteEventView(RACE, TODAY.plusDays(44), EventKind.RACE, "Mezza di Firenze", null,
                SportType.RUNNING, 44, null, null, null, false);
    }

    private static PlanCard marathon() {
        return new PlanCard(MARATHON, "Maratona di Roma", List.of("race"), null, null, "28 set 2026",
                "21 mar 2027", true, true, false, false, 1, 25, List.of(race()));
    }

    private static PlanCard swim() {
        return new PlanCard(SWIM, "Migliorare in uno sport · Nuoto", List.of("improve_sport"),
                "swimming", null, "28 set 2026", "22 nov 2026", true, false, false, false, 1, 8, List.of());
    }

    @Test
    @DisplayName("l'elenco: gli aperti con la loro settimana, i chiusi, il comando per crearne uno")
    void theBookRenders() {
        PlanCard closed = new PlanCard(UUID.randomUUID(), "10 km di Milano", List.of("race"), null, null,
                "1 lug 2026", "14 set 2026", false, true, false, false, 11, 11, List.of());
        String html = render("training/plans", model -> {
            model.setVariable("openPlans", List.of(marathon(), swim(), new PlanCard(UUID.randomUUID(), "Le mie schede",
                    List.of("improve_sport"), null, null, "12 ott 2026", "9 nov 2026", true, false, true, false, 3, 0,
                    List.of()), new PlanCard(UUID.randomUUID(), "In pausa", List.of("improve_sport"), null, null,
                    "12 ott 2026", "7 dic 2026", true, false, true, true, 2, 8, List.of())));
            model.setVariable("closedPlans", List.of(closed));
            model.setVariable("closedPage", 0);
            model.setVariable("closedCount", 11);
            model.setVariable("closedHasNext", true);
            model.setVariable("mostOpen", PlanBookService.MOST_OPEN);
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).as("una strada sola (02/11): «Crea un piano» va dritto a «Nuovo piano», senza il foglio delle due strade")
                .contains("<a class=\"btn btn-primary programme-add\" href=\"/piani/nuovo\">Crea un piano di allenamento</a>")
                .contains("Lo scrive Myono dal tuo obiettivo. Se fai palestra, può usare le tue schede.")
                .doesNotContain("id=\"crea\"").doesNotContain("Come lo vuoi costruire").doesNotContain("/piani/schede/nuovo");
        assertThat(html)
                .contains("href=\"/piani/nuovo\"")
                .contains("Aperti · 4")
                .as("un piano in pausa lo dice al posto della settimana").contains(">In pausa<")
                .doesNotContain("Settimana 2 di 8")
                .as("un piano «Sempre» non ha un numero di settimane").contains(">Settimana 3<")
                .doesNotContain("di 0")
                .contains("href=\"/piani/" + MARATHON + "\"")
                .contains("Settimana 1 di 25")
                .contains(">21 mar 2027<")
                .contains("Migliorare in uno sport · Nuoto")
                .contains("10 km di Milano").contains(">chiuso<")
                .as("il pager di casa, con le parole risolte")
                .contains("11 piani chiusi").contains("href=\"/piani?pagina=1\"");
        assertThat(html).as("senza schede in calendario fuori da un piano, niente carta").doesNotContain("schede-sciolte");
    }

    /**
     * Le schede messe in calendario dalla creazione guidata prima del 31/10, senza un piano (Luca: «Il piano palestra non
     * appare quindi non posso cancellarlo»): una carta con quante sono e «Togli dal calendario», con la conferma.
     */
    @Test
    @DisplayName("le schede in calendario senza un piano: quante sono, e «Togli dal calendario» con la conferma")
    void theLooseCardsCanBeTakenOff() {
        String html = render("training/plans", model -> {
            model.setVariable("openPlans", List.of());
            model.setVariable("closedPlans", List.of());
            model.setVariable("closedPage", 0);
            model.setVariable("closedCount", 0);
            model.setVariable("closedHasNext", false);
            model.setVariable("mostOpen", PlanBookService.MOST_OPEN);
            model.setVariable("looseCards", 7);
        });

        String card = TemplatePages.element(html, "id=\"schede-sciolte\"");
        assertThat(card).contains("Schede in calendario senza piano")
                .contains("7 sedute da fare, messe in calendario dalla creazione delle schede senza un piano.")
                .contains("action=\"/piani/schede-sciolte/togli\"")
                .contains("data-confirm=\"Tolgo dal calendario le 7 sedute da fare? Quelle fatte restano.\"")
                .contains(">Togli dal calendario<");
    }

    /**
     * Il secondo lotto dei moduli a passi (04/12, DA-FARE §121): «Crea un nuovo allenamento» ha la freccia in cima e «Scorri:
     * c'è altro sotto» prima dei comandi di ogni passo; «Nuova seduta» la pastiglia in fondo al corpo del foglio.
     */
    @Test
    @DisplayName("«Crea un nuovo allenamento» e «Nuova seduta» come l'ingresso: la freccia, e la pastiglia prima dei comandi")
    void theOtherStepFormsLookLikeTheEntrance() throws java.io.IOException {
        String page = GymPages.newPage(new GymPages.Server().newPlan("coach"));
        assertThat(page).contains("data-plan-create-arrow");
        java.util.regex.Matcher navs = java.util.regex.Pattern.compile("<div class=\"plan-create-nav").matcher(page);
        while (navs.find()) {
            String before = page.substring(Math.max(0, navs.start() - 400), navs.start());
            assertThat(before).as("la pastiglia subito prima dei comandi").contains("data-more-below");
        }
        String planned = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/training/planned.html"));
        assertThat(planned.substring(planned.indexOf("new-session-form"), planned.indexOf("event-sheet-foot")))
                .contains("more-below :: pill");
        String app = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        assertThat(app).contains("if (arrow) arrow.hidden = step === 1;");
    }

    /**
     * I moduli a passi come l'ingresso (04/12, il mock approvato: Luca, «Moduli a passi ok»): la freccia in cima al posto di
     * «Indietro», e «C'è altro sotto» sopra «Avanti», col segno della fine del passo subito prima: dal 05/12 una sfumatura
     * e una «V», senza la pastiglia con le parole.
     */
    @Test
    @DisplayName("«Nuovo piano» come l'ingresso: la freccia in cima, e «C'è altro sotto» prima dei comandi in fondo")
    void theNewPlanStepsLookLikeTheEntrance() throws java.io.IOException {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", PlanBookController.PlanDraft.fresh(EventKind.RACE));
            model.setVariable("generatorOn", true);
            model.setVariable("races", List.of(race()));
        });

        String head = TemplatePages.element(html, "<div class=\"plan-steps-head\"");
        assertThat(head).contains("data-plan-steps-back").contains("aria-label=\"Indietro\"");
        assertThat(html).containsPattern("data-more-end[^>]*></span>\\s*<p class=\"more-below\" data-more-below hidden")
                .contains("<span class=\"more-below-mark\"></span>")
                .as("dal 05/12 senza parole: una sfumatura e una «V» (Luca: «un pugno in un occhio»)")
                .doesNotContain("Scorri: c&#39;è altro sotto");
        assertThat(html.indexOf("data-more-below")).as("prima dei comandi in fondo").isLessThan(html.indexOf("plan-steps-foot"));
        String script = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/plan-new.js"));
        assertThat(script).contains("document.querySelector('[data-plan-steps-back]')").contains("leave.hidden = i > 0");
        String app = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        assertThat(app).contains("document.querySelectorAll('[data-more-below]')");
    }

    /**
     * «Nuovo piano» a passi (30/11, Luca: «troppo lungo e non è molto stile mobile», e sui mock «più interattivo e mobile»):
     * cinque passi in un modulo solo, con i nomi dei campi di prima, e senza script tutti in vista.
     */
    @Test
    @DisplayName("«Nuovo piano»: cinque passi in un modulo, lo scopo a righe, gli sport a tessere, i giorni, il riepilogo")
    void theNewPlanFormRenders() throws java.io.IOException {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", PlanBookController.PlanDraft.fresh(EventKind.RACE));
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", true);
            model.setVariable("races", List.of(race()));
        });

        assertThat(html).doesNotContain("??").endsWith("</main>").contains("action=\"/piani\"");
        // 12/12, Luca: «OGNI STEP DEVE AVERE UN SOLO BLOCCO». Una domanda per passo; quelli della palestra ci sono solo con la
        // palestra, e qui non c'è.
        assertThat(java.util.regex.Pattern.compile("<fieldset class=\"plan-step[^\"]*\" id=\"plan-step-(\\d+)\"")
                .matcher(html).results().map(found -> found.group(1)).toList())
                .as("un passo per domanda, in ordine")
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "21", "22", "23", "24");
        assertThat(html).as("i passi li mostra lo script, uno per volta: senza, si vedono tutti")
                .doesNotContain("is-away")
                .contains("data-step-label=\"Passo %N% di %OF%\"")
                .as("niente più pieghe da aprire: la corsa è un passo suo (Luca, 12/12)").doesNotContain("<details");

        String one = step(html, 1);
        assertThat(one).as("lo scopo: una riga per scopo, una sola scelta, la gara già scelta, e si va avanti al tocco")
                .contains("data-plan-step-auto")
                .containsPattern("<input type=\"radio\" name=\"scopo\" value=\"RACE\" data-plan-purpose\\s+checked")
                .contains(">Rientro da un infortunio<").contains(">Migliorare in uno sport<")
                .doesNotContain("<select").doesNotContain("type=\"checkbox\" name=\"scopo\"");

        assertThat(step(html, 2)).as("«Che gara?»: le gare segnate e «Una gara nuova», al tocco")
                .contains(">Che gara?<").contains("data-plan-step-auto").contains("name=\"gara\" value=\"" + RACE + "\"")
                .contains("name=\"gara\" value=\"nuova\"").doesNotContain("name=\"giornoGara\"");
        assertThat(step(html, 3)).as("la gara nuova, con il giorno nel calendario del telefono")
                .contains("data-plan-race-new").contains("<input type=\"date\" id=\"plan-race-day\" name=\"giornoGara\"");
        assertThat(step(html, 4)).as("che gara è, al tocco").contains("data-plan-step-auto")
                .contains("name=\"goal\" value=\"MARATHON\"");
        assertThat(step(html, 5)).as("una tessera per ogni sport che si dichiara, e «Altro»: caselle «altra», con le volte sotto")
                .contains("name=\"altra\" value=\"TRAIL\"").contains("name=\"altra\" value=\"ALTRO\"")
                .contains("data-sport=\"trail\"").doesNotContain("value=\"SWIMMING\"").contains("name=\"volte_STRENGTH\"")
                .contains("name=\"volte_OTHER\"")
                .doesNotContain("value=\"MIX\"").doesNotContain("name=\"disciplina\"")
                .as("le tessere che il mix incastra lo dicono, le altre si scelgono da sole")
                .containsPattern("data-plan-tile=\"RUNNING\" data-mixable=\"1\"")
                .containsPattern("data-plan-tile=\"TRAIL\">")
                .contains("data-mix-most=\"7\"");
        // A ticked tile asks what its number is (12/12, Luca: «non si capisce a cosa si riferisce il numero»).
        String five = step(html, 5);
        assertThat(five.split("class=\"plan-tile-name\"", -1).length - 1).as("una domanda per ogni tessera")
                .isEqualTo(five.split("<span class=\"plan-tile-ask\" aria-hidden=\"true\">Quante volte a settimana\\?</span>", -1).length - 1)
                .isPositive();
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).as("spuntata, la tessera dice la domanda al posto del nome, e le volte entrano con un battito")
                .contains(".plan-steps.is-stepped .plan-tile-cell:has(input:checked) .plan-tile-ask { display: block;")
                .contains(".plan-steps.is-stepped .plan-tile-cell:has(input:checked) .plan-times { animation: plan-times-beat");
        assertThat(step(html, 6)).as("lo sport scritto a mano, solo lui").contains("data-plan-other-sport")
                .doesNotContain("data-plan-tile-box");

        assertThat(step(html, 7)).as("la durata: settimane con il numero grande, o fino a un giorno")
                .contains("id=\"plan-weeks\" name=\"settimane\"").contains("Settimane, da 1 a 52")
                .contains("<input type=\"date\" id=\"plan-until\" name=\"fine\"")
                .doesNotContain("name=\"giorni\"");
        assertThat(step(html, 8)).as("quante volte a settimana, al tocco").contains("data-plan-step-auto")
                .contains("name=\"daysPerWeek\" value=\"5\" checked");
        assertThat(step(html, 9))
                .as("i giorni in cui puoi allenarti (13/11), tutti spenti in partenza (25/11), e il valore vuoto che arriva sempre")
                .contains("Scegli i giorni in cui puoi allenarti")
                .contains("name=\"giorni\" value=\"MONDAY\"").contains("name=\"giorni\" value=\"SUNDAY\"")
                .doesNotContainPattern("name=\"giorni\" value=\"[A-Z]+\"[^>]*checked")
                .contains("<input type=\"hidden\" name=\"giorni\" value=\"\">");
        assertThat(step(html, 10)).as("da quando, al tocco").contains("data-plan-step-auto")
                .contains("name=\"start\" value=\"next\"");
        String running = step(html, 11);
        assertThat(running).as("la corsa: un passo suo, aperto, con i due passi al km")
                .contains("data-plan-running").contains(">La corsa<")
                .contains("name=\"paceMin\"").contains("name=\"paceSec\"").doesNotContain("id=\"plan-baseline\"");
        // 16/12, Luca: «la schermata dei chilometri massimi a settimana nella corsa continua a non capirsi che c'è una voce
        // da aggiungere sotto». La casella sotto i due passi stava fuori dallo schermo: è un passo suo, con la sua domanda.
        String longest = step(html, 12);
        assertThat(longest).as("la settimana più alta, un passo suo")
                .contains("data-plan-running").contains(">Quanti km nella tua settimana più carica?<")
                .contains("id=\"plan-baseline\"").contains("I chilometri della tua settimana più carica");

        assertThat(step(html, 22)).as("il nome").contains("id=\"plan-title\" name=\"titolo\"")
                .contains("indipendente dal nome della gara");
        assertThat(step(html, 23)).as("la nota con il microfono (05/11)")
                .containsPattern("<textarea id=\"plan-note\" name=\"nota\" rows=\"3\"\\s+maxlength=\"1000\"")
                .contains("domenica sempre corsa, lunedì sempre palestra, mai attività pesanti al giovedì");
        assertThat(step(html, 24)).as("il riepilogo lo compone lo script").contains("data-plan-summary hidden");
        assertThat(TemplatePages.element(html, "<span class=\"replan-field plan-note-field\""))
                .contains("data-dictate").doesNotContain("type=\"submit\"");
        // 16/12, Luca: «devo vedere l'animazione di creazione uguale a quella quando si creano le schede, anche per il piano».
        assertThat(TemplatePages.element(html, "<div class=\"proposal-wait htmx-indicator\""))
                .as("l'attesa delle schede, con le parole del piano").contains("id=\"plan-wait\"")
                .contains("Myono sta preparando il tuo piano").contains("Metto in fila le settimane");

        // 30/11, Luca: «Se vedi il messaggio di errore è sbagliato, deve comparire sotto ai nomi». La frase di una scelta
        // che manca la scrive app.js dopo la casella, cioè dentro alla griglia dei giorni, se il gruppo non chiede di stare sotto.
        assertThat(java.util.regex.Pattern.compile("<[^>]*data-plan-need=[^>]*>").matcher(html).results()
                .map(java.util.regex.MatchResult::group).toList())
                .as("ogni gruppo che chiede una scelta mette la sua frase fuori di sé: sopra un elenco, sotto una fila")
                .hasSize(3).allMatch(tag -> tag.contains("data-invalid-below") || tag.contains("data-invalid-above"));
        assertThat(TemplatePages.element(html, "<div class=\"plan-purpose-rows\"")).as("lo scopo: in cima (Luca, 30/11)")
                .startsWith("<div class=\"plan-purpose-rows\" data-invalid-above");
        assertThat(html).as("i giorni: sotto ai cerchi").contains("<div class=\"plan-days\" data-invalid-below");
        // 30/11, Luca: «Se non completo alcune cose nello step precedente, che sono cose obbligatorie, non posso andare nello
        // step successivo». I tre controlli del server che plan-new.js fa prima di «Avanti», con la frase del server.
        for (String id : List.of("plan-race-day", "plan-weeks", "plan-until")) {
            assertThat(TemplatePages.element(html, "id=\"" + id + "\"")).as(id).contains("data-plan-check=")
                    .contains("data-plan-said=\"Scegli");
        }
        String foot = TemplatePages.element(html, "<div class=\"plan-steps-foot\"");
        assertThat(foot.indexOf("type=\"submit\""))
                .as("il primo bottone d'invio è «Visiona proposta del piano»: Invio in un campo non manda altro")
                .isPositive().isLessThan(foot.indexOf("data-plan-next"));
        assertThat(html).as("nessuna domanda «collegali o sostituisci?» se nessuno l'ha posta").doesNotContain("id=\"conflitto\"")
                .contains("/js/plan-new.js");
    }

    /**
     * «Vuoi usare le tue schede o crearne di nuove?» (02/11, DA-FARE §65 passo 3, mock «piano con le tue schede»): le schede
     * di palestra con che scheda sono, le prime spuntate quante le palestre proposte, la riga dei non letti, i pezzi della
     * riga del conto per lo script, e «Due attività uguali di fila» con la risposta di prima.
     */
    @Test
    @DisplayName("la palestra nel modulo: le tue schede con che scheda sono, le prime spuntate, e la domanda dei giorni di fila")
    void theGymQuestionRenders() {
        UUID legs = UUID.randomUUID();
        UUID arms = UUID.randomUUID();
        UUID pull = UUID.randomUUID();
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", new PlanBookController.PlanDraft("IMPROVE_SPORT", null, "STRENGTH", null,
                    "settimane", "8", null, null, null, null, null, null, (short) 5, null, null, null, null));
            model.setVariable("purposes", PlanPurpose.values());
            model.setVariable("disciplines", SportType.declarable());
            model.setVariable("goals", RaceGoal.values());
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
            model.setVariable("races", List.of());
            model.setVariable("gymCards", List.of(
                    new app.myono.dto.PlanGymCard(legs, "Gambe", "Gambe · Forza", "6 esercizi", 3, app.myono.dto.PlanGymCard.Origin.MINE, null, List.of(), null),
                    new app.myono.dto.PlanGymCard(arms, "Braccia", "", "5 esercizi", 0, app.myono.dto.PlanGymCard.Origin.MINE, null, List.of(), null),
                    new app.myono.dto.PlanGymCard(pull, "Trazione", "Trazione · Massa", "6 esercizi", 0, app.myono.dto.PlanGymCard.Origin.MINE, null, List.of(), null)));
            model.setVariable("alikeAnswer", "mai");
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        String gym = html.substring(html.indexOf("data-plan-gym"), html.indexOf("data-plan-alike"));
        assertThat(gym)
                .contains("Vuoi usare le tue schede o crearne di nuove?")
                .contains("name=\"schede\" value=\"mie\" data-plan-gym-source checked")
                .contains(">Me le scrive Myono<")
                .as("le prime due spuntate: due palestre, quante la pastiglia ne propone")
                .containsPattern("value=\"" + legs + "\"\\s+checked")
                .containsPattern("value=\"" + arms + "\"\\s+checked")
                .doesNotContainPattern("value=\"" + pull + "\"\\s+checked")
                .contains("<span class=\"record-sub plan-gym-kind\">Gambe · Forza</span>")
                .contains("<span class=\"plan-gym-n\">6 esercizi</span>").contains("<span class=\"plan-gym-n\">5 esercizi</span>")
                .as("tutte dell'atleta: nessun gruppo").doesNotContain("plan-gym-group")
                .contains("data-plan-gym-unread=\"" + legs + "\"")
                .contains("Gambe · 3 esercizi non ancora letti: per ora li considero pesanti.")
                .contains("data-week-many=\"%N% palestre a settimana\"").contains("data-rotate-head=\"%K% schede per %G%\"")
                .doesNotContain("data-toccate");
        String alike = html.substring(html.indexOf("data-plan-alike"));
        assertThat(alike).contains("Due palestre uguali di fila?")
                .contains("name=\"giorniDiFila\" value=\"mai\" checked")
                .doesNotContain("name=\"giorniDiFila\" value=\"si\" checked")
                .as("Luca, 05/11: «Aggiungi qua un bottone quando approvo io»")
                .contains("name=\"giorniDiFila\" value=\"chiedi\"").contains(">Quando approvo io<");

        // 30/11, Luca: «non ti permette di specificare cosa vuoi dalla scheda, come invece fa il builder delle schede».
        String brief = TemplatePages.element(html, "<div class=\"plan-part plan-gym-brief\"");
        // 16/12, Luca: «Il box che chiede se ci sono esercizi che voglio non ha il microfono per poter inserire voce».
        int box = brief.indexOf("id=\"plan-gym-preferences\"");
        String around = brief.substring(brief.lastIndexOf("<span", box), brief.indexOf("</span>", box));
        assertThat(around).as("gli esercizi preferiti si dettano, nella casella loro")
                .startsWith("<span class=\"replan-field plan-note-field\"").contains("data-dictate")
                .containsOnlyOnce("<textarea");
        List<Integer> minutes = app.myono.dto.GymBrief.MINUTES;
        assertThat(brief).as("con «Nuove» le domande del builder: obiettivo, durata, divisione, luogo, esercizi")
                .contains("name=\"gymFocus\" value=\"coach_decides\"").contains("name=\"gymSplit\"")
                .doesNotContain("name=\"gymExperience\"").contains("name=\"gymPlace\"").contains("name=\"gymPreferences\"")
                .as("la durata è uno slider con i passi del builder, GymBrief.MINUTES")
                .contains("type=\"range\" id=\"plan-gym-minutes\" name=\"gymMinutes\"")
                .contains("min=\"" + minutes.get(0) + "\"").contains("max=\"" + minutes.get(minutes.size() - 1) + "\"")
                .contains("step=\"" + (minutes.get(1) - minutes.get(0)) + "\"")
                .as("e le tre domande di Davide: la carta, anche senza risposte (Luca, 30/11: «carta e fogli»), e i campi")
                .contains("data-plan-intake-card").contains(">Tocca per rispondere<").contains("name=\"intent\"")
                .contains("name=\"limitations\"").contains("name=\"dietConditions\"");
        assertThat(brief).as("«Una sola» scheda resta nel builder: in un piano ogni palestra ha la sua")
                .doesNotContain("gymSingle").doesNotContain("Una sola");
    }

    /**
     * Davide, 28/12: <i>«Quando ho tante schede già caricate è un casino capire cosa c'è dentro, e non capisco le mie, quelle di
     * Myono o altro. Devo poterle aprire e vedere cosa c'è dentro, devo vedere data di creazione e chi le ha create»</i>.
     */
    @Test
    @DisplayName("«Quali schede usi?»: le schede per chi le ha create, con la data, e ognuna si apre sui suoi esercizi")
    void theCardsSayWhoMadeThemAndOpen() {
        java.util.function.BiFunction<String, app.myono.dto.PlanGymCard.Origin, app.myono.dto.PlanGymCard> card =
                (name, origin) -> new app.myono.dto.PlanGymCard(UUID.randomUUID(), name, "Gambe · Forza", "2 esercizi", 0, origin,
                        origin == app.myono.dto.PlanGymCard.Origin.IMPORTED ? null : "12 dic 2026",
                        List.of(new app.myono.dto.PlanGymCard.Line("Squat con bilanciere", 4, "6-8"),
                                new app.myono.dto.PlanGymCard.Line("Plank", 3, null)),
                        // The figure too, as every real card has it: with none in the tests the page fell only in production.
                        new app.myono.dto.MuscleMap(false, 3200, List.of(new app.myono.dto.MuscleMap.Group(
                                app.myono.dto.CatalogExercise.Muscle.QUADRICEPS, 3200, 100, "#e81c24"))));
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", PlanBookController.PlanDraft.fresh(null));
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("gymCards", List.of(card.apply("Gambe", app.myono.dto.PlanGymCard.Origin.MINE),
                    card.apply("Spinta", app.myono.dto.PlanGymCard.Origin.APP),
                    card.apply("Tirata", app.myono.dto.PlanGymCard.Origin.APP),
                    card.apply("Vecchia", app.myono.dto.PlanGymCard.Origin.IMPORTED)));
        });
        assertThat(html).doesNotContain("??").endsWith("</main>");
        String list = TemplatePages.element(html, "<ul class=\"record-list plan-gym-list\"");
        assertThat(list).as("un gruppo per chi l'ha scritta, una volta sola")
                .containsPattern("(?s)plan-gym-group\">Create da te<.*>Gambe<.*plan-gym-group\">Create da Myono<.*>Spinta<.*>Tirata<"
                        + ".*plan-gym-group\">Importate da una foto<.*>Vecchia<")
                .containsOnlyOnce(">Create da Myono<")
                .contains(">Creata da te · 12 dic 2026<").contains(">Creata da Myono · 12 dic 2026<").contains(">Importata<")
                .as("e si apre sui suoi esercizi")
                .containsPattern("(?s)<details class=\"plan-gym-look\">.*?<summary>.*?2 esercizi.*?</summary>.*?"
                        + "Squat con bilanciere</span>\\s*<span class=\"plan-gym-sets\">4 × 6-8<.*?Plank</span>\\s*"
                        + "<span class=\"plan-gym-sets\">3 serie<");
        assertThat(list.split("data-plan-gym-card", -1)).as("una spunta per scheda, fuori dalla parte che si apre").hasSize(5);
        assertThat(list.split("<span class=\"plan-card-preview-ico is-muscles\"[^>]*>\\s*<svg", -1)).as("la sagoma di ogni scheda")
                .hasSize(5);
        assertThat(list).doesNotContainPattern("(?s)<details class=\"plan-gym-look\">(?:(?!</details>).)*<input");
    }

    /**
     * Le tre domande (30/11, mock B, Luca: «Per ora fai B», poi «procedi con i tre fogli» e «carta e fogli» anche la prima
     * volta): la carta con le tre risposte, una riga per domanda che apre il suo foglio dal basso, e i campi nei fogli dentro al
     * modulo, che partono con il piano. Senza risposte la carta c'è lo stesso, con «Tocca per rispondere».
     */
    @Test
    @DisplayName("le tre domande già risposte: la carta con le risposte, e i campi nel foglio dentro al modulo")
    void theAnsweredQuestionsAreACard() {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", PlanBookController.PlanDraft.fresh(null));
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("gymCards", List.of());
            model.setVariable("intake", new app.myono.dto.AthleteIntake("Mettere massa in generale", " ", null, true));
        });
        assertThat(html).doesNotContain("??").endsWith("</main>");
        String card = TemplatePages.element(html, "<div class=\"plan-intake-card\"");
        assertThat(card).contains("Le tue risposte di sempre").contains(">Mettere massa in generale<")
                .as("una risposta vuota dice che non l'hai detto").contains(">Tocca per rispondere<")
                .contains(">Niente da dichiarare<");
        // 30/11, Luca: «procedi con i tre fogli». Ogni riga apre il foglio della sua domanda.
        for (String sheet : List.of("intent", "limits", "diet")) {
            assertThat(card).contains("data-sheet-open=\"plan-intake-" + sheet + "\"");
            assertThat(html.indexOf("id=\"plan-intake-" + sheet + "\""))
                    .as("il foglio %s sta dentro al modulo: la risposta parte con il piano", sheet)
                    .isPositive().isLessThan(html.indexOf("</form>"));
        }
        String intent = TemplatePages.element(html, "<dialog class=\"checkin-dialog plan-intake-sheet\" id=\"plan-intake-intent\"");
        assertThat(intent).as("aperto senza script, la casella che parte e le scelte da toccare")
                .contains(" open ").contains("name=\"intent\"").contains("data-intake-chip=\"Mettere massa\"")
                .contains("Cosa vuoi ottenere?");
        String limits = TemplatePages.element(html, "<dialog class=\"checkin-dialog plan-intake-sheet\" id=\"plan-intake-limits\"");
        assertThat(limits).contains("name=\"limitations\"").contains("data-intake-chip=\"Spalla\"")
                .as("«No, nessuno» e «Sì» non partono: il modulo che nominano non c'è")
                .contains("form=\"plan-intake-local\"")
                .as("una risposta vuota è una domanda a cui nessuno ha risposto: né «No» né «Sì» spuntati")
                .doesNotContainPattern("value=\"(no|yes)\"\\s+checked");
        String diet = TemplatePages.element(html, "<dialog class=\"checkin-dialog plan-intake-sheet\" id=\"plan-intake-diet\"");
        assertThat(diet).contains("name=\"dietConditions\"").contains("name=\"noDietConditions\"")
                .containsPattern("name=\"noDietConditions\"[^>]*checked");
        // 30/11, Luca: «Tessera precompila». Ogni tessera dell'obiettivo porta una scelta della prima domanda, e ogni parola
        // che porta è una di quelle scelte: le due liste stanno in due chiavi, e una tradotta senza l'altra spegnerebbe il legame.
        List<String> words = java.util.regex.Pattern.compile("data-intake-word=\"([^\"]+)\"").matcher(html).results()
                .map(found -> found.group(1)).toList();
        assertThat(words).as("una per tessera, tranne «Myono»").hasSize(app.myono.model.GymFocus.values().length - 1);
        assertThat(words).allSatisfy(word -> assertThat(intent).contains("data-intake-chip=\"" + word + "\""));
        assertThat(java.util.regex.Pattern.compile("name=\"(intent|limitations|dietConditions|noDietConditions)\"")
                .matcher(html).results().map(found -> found.group(1)).toList())
                .as("ogni risposta ha un campo solo: due con lo stesso nome Spring li unisce con la virgola")
                .containsExactlyInAnyOrder("intent", "limitations", "dietConditions", "noDietConditions");
    }

    /**
     * Chi non ha schede di palestra (29/11, Luca: *«se non ho schede deve essere chiaro che la scrive lui»*): fino ad allora la
     * parte delle schede non c'era affatto, e niente diceva che le avrebbe scritte Myono. Ora c'è, senza la domanda e senza
     * le righe: una frase che lo dice anche senza script, «Nuove» già scelta in un campo nascosto, e la riga del conto, che lo
     * script compone come per «Nuove» («Myono scrive 5 schede di palestra: una per seduta…»).
     */
    @Test
    @DisplayName("«Nuovo piano» senza schede di palestra: è detto che le scrive Myono, senza chiedere quali usare")
    void withoutCardsMyonoWritesThem() {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", new PlanBookController.PlanDraft("IMPROVE_SPORT", null, "STRENGTH", null,
                    "settimane", "8", null, null, null, null, null, null, (short) 5, null, null, null, null));
            model.setVariable("purposes", PlanPurpose.values());
            model.setVariable("disciplines", SportType.declarable());
            model.setVariable("goals", RaceGoal.values());
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
            model.setVariable("races", List.of());
            model.setVariable("gymCards", List.of());
        });
        assertThat(html).doesNotContain("??").endsWith("</main>");
        int at = html.indexOf("data-plan-gym");
        assertThat(at).as("la parte delle schede c'è anche senza schede").isPositive();
        String gym = html.substring(at, html.indexOf("data-plan-alike"));
        assertThat(gym).contains(">La palestra<")
                .contains("Non hai ancora schede di palestra: se il piano ha la palestra, le scrive Myono.")
                .contains("<input type=\"hidden\" name=\"schede\" value=\"nuove\" data-plan-gym-source>")
                .contains("data-plan-gym-count").contains("data-new-head-many=\"Myono scrive %N% schede di palestra\"")
                .as("niente domanda e niente righe da spuntare").doesNotContain("Vuoi usare le tue schede")
                .doesNotContain("value=\"mie\"").doesNotContain("data-plan-gym-card");
    }

    /**
     * Dalla creazione guidata con «Mettila anche in calendario» e nessun piano con la palestra (03/11): «Nuovo piano» dice
     * perché è lì, in un avviso che resta, e ha la palestra e le schede appena create già spuntate (e solo loro).
     */
    @Test
    @DisplayName("«Nuovo piano» dalla creazione guidata: la frase, la palestra, le schede nuove spuntate e solo loro")
    void theNewPlanFormFromTheGuidedBuilder() {
        UUID push = UUID.randomUUID();
        UUID legs = UUID.randomUUID();
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", PlanBookController.PlanDraft.forTheCards(List.of(push.toString()), 3));
            model.setVariable("successKey", "saved.plan.toAPlan");
            model.setVariable("purposes", PlanPurpose.values());
            model.setVariable("disciplines", SportType.declarable());
            model.setVariable("goals", RaceGoal.values());
            model.setVariable("generatorOn", true);
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
            model.setVariable("races", List.of());
            model.setVariable("gymCards", List.of(
                    new app.myono.dto.PlanGymCard(legs, "Gambe", "Gambe · Forza", "6 esercizi", 0, app.myono.dto.PlanGymCard.Origin.MINE, null, List.of(), null),
                    new app.myono.dto.PlanGymCard(push, "Spinta", "Spinta · Massa", "5 esercizi", 0, app.myono.dto.PlanGymCard.Origin.MINE, null, List.of(), null)));
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(TemplatePages.element(html, "class=\"alert alert-notice\"")).contains("role=\"status\"")
                .contains("Scheda creata. Per metterla in calendario serve un piano: qui sotto la palestra e la scheda"
                        + " nuova sono già scelte.");
        assertThat(html).as("la palestra è la tessera spuntata").containsPattern("name=\"altra\" value=\"STRENGTH\"[^>]*checked");
        String gym = html.substring(html.indexOf("data-plan-gym"), html.indexOf("data-plan-alike"));
        assertThat(gym).contains("data-toccate=\"1\"").contains("name=\"schede\" value=\"mie\" data-plan-gym-source checked")
                .containsPattern("value=\"" + push + "\"\\s+checked")
                .doesNotContainPattern("value=\"" + legs + "\"\\s+checked");
    }

    @Test
    @DisplayName("un secondo blocco verso una gara: il modulo torna con la domanda aperta")
    void theConflictAsks() {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", new PlanBookController.PlanDraft("RACE", null, null, null,
                    "settimane", "8", null, null, "nuova", "Mezza di Firenze", "16/11/2026", "HALF_MARATHON",
                    (short) 5, null, null, null, null));
            model.setVariable("conflict", marathon());
            model.setVariable("purposes", PlanPurpose.values());
            model.setVariable("disciplines", SportType.declarable());
            model.setVariable("goals", RaceGoal.values());
            model.setVariable("generatorOn", true);
            model.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
            model.setVariable("weekAlreadyPlanned", false);
            model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
            model.setVariable("races", List.of());
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        int dialog = html.indexOf("id=\"conflitto\"");
        assertThat(dialog).isPositive();
        assertThat(html.indexOf("</form>")).as("il foglio sta dentro al modulo: i bottoni lo rimandano intero")
                .isGreaterThan(dialog);
        assertThat(html)
                .contains("«Maratona di Roma» ha già le sue settimane fino al 21 mar 2027")
                .contains("name=\"conflitto\" value=\"unisci\"")
                .contains("name=\"conflitto\" value=\"sostituisci\"")
                .as("e il modulo com'era scritto")
                .contains("value=\"Mezza di Firenze\"").contains("value=\"16/11/2026\"");
    }

    private static PlanWeekView week() {
        return new PlanWeekView(2, 8, 1, "12 ott", "18 ott", List.of(
                new PlanWeekView.Row(UUID.randomUUID(), "mar 13", "swimming", "sport-swimming", "Nuoto a ritmo",
                        "10×100 m con 15\" di recupero · Lo stesso tempo su tutte le 100.", true, false, null, null),
                new PlanWeekView.Row(UUID.randomUUID(), "gio 15", "strength", "sport-strength", "Rinforzo",
                        "30' · Esercizi per la zona infortunata.", false, true, null, null),
                new PlanWeekView.Row(UUID.randomUUID(), "ven 16", "strength", "sport-strength", "Total body B",
                        "Stacco a gambe tese con manubri, Military press, Squat a corpo libero e altri 4 esercizi.", false,
                        false, "trainingPlan.weeks.byMyono", MYONO_CARD),
                new PlanWeekView.Row(UUID.randomUUID(), "sab 17", "swimming", "sport-swimming", "Nuoto al lago",
                        "L'hai messa tu in calendario: il piano la conta fra le sue sedute, e resta tua.", false, false,
                        "trainingPlan.weeks.byYou", null)));
    }

    /** La scheda che Myono ha scritto per il piano, nella settimana di {@link #week}. */
    private static final UUID MYONO_CARD = UUID.randomUUID();

    @Test
    @DisplayName("eliminando un piano con eventi collegati il cestino apre «Eliminare il piano?»; senza, la conferma di sempre")
    void deletingAskAboutTheEvents() {
        // Luca, 05/11, con il «Test di forza» rimasto da un piano eliminato: «eliminando un piano si deve chiedere se eliminare
        // anche gli eventi correlati o tenerli per integrarli in piani futuri».
        AthleteEventView test = new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.TEST, "Test di forza", null,
                SportType.STRENGTH, 0, null, null, null, false);
        String asking = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", true);
            model.setVariable("planWeek", week());
            model.setVariable("eraseEvents", List.of(test));
            model.setVariable("eraseOpen", false);
        });
        assertThat(asking).doesNotContain("??")
                .containsPattern("<a class=\"orb-x plan-erase\"[^>]*data-sheet-open=\"elimina\"")
                .contains("<dialog class=\"checkin-dialog\" id=\"elimina\"").contains(">Eliminare il piano?<")
                .contains(">Test di forza<")
                // 05/11, la seconda volta: «deve sempre chiedere di selezionare eventi del piano da eliminare. Diversamente
                // devono rimanere, spiegare bene». Una casella per evento, nessuna spuntata, e la frase che dice cosa resta.
                .contains("Questo evento è collegato solo a lui: spuntalo per eliminarlo con il piano.")
                .contains("Quelli che non spunti restano nel calendario")
                .containsPattern("<input type=\"checkbox\" name=\"evento\" value=\"" + test.id() + "\">")
                .doesNotContain("name=\"eventi\" value=\"elimina\"")
                .contains(">Elimina il piano<").contains(">Annulla<");
        String signs = asking.substring(asking.indexOf("page-title-signs"), asking.indexOf("</header>", asking.indexOf("page-title-signs")));
        assertThat(signs).as("niente conferma generica sopra al foglio").doesNotContain("data-confirm=");
        // 05/11, Luca: «Spostalo e rendilo colore dettaglio come gli altri bottoni (metti X anziché cestino)»: nella riga del
        // titolo, dopo il nome, e con la X.
        String titleRow = asking.substring(asking.indexOf("page-title-row"), asking.indexOf("</header>"));
        assertThat(titleRow).contains("class=\"page-title\"").contains("page-title-signs")
                .contains("M5.8 5.8 18.2 18.2").doesNotContain("M4 7h16M10 11v6");

        String plain = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", true);
            model.setVariable("planWeek", week());
            model.setVariable("eraseEvents", List.of());
        });
        String plainSigns = plain.substring(plain.indexOf("page-title-signs"), plain.indexOf("</header>", plain.indexOf("page-title-signs")));
        assertThat(plain).doesNotContain("id=\"elimina\"");
        assertThat(plainSigns).containsPattern("<button class=\"orb-x plan-erase\" type=\"submit\"").contains("data-confirm=");
    }

    @Test
    @DisplayName("il piano: gli scopi, le date, le settimane una alla volta, e il foglio «lo colleghi?» aperto")
    void thePlanRendersWithTheQuestion() {
        String html = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(race()), List.of(marathon())));
            model.setVariable("linkOpen", true);
            model.setVariable("generatorOn", true);
            model.setVariable("planWeek", week());
            model.setVariable("successKey", "trainingPlan.created");
            model.setVariable("writtenCount", 24);
            model.setVariable("droppedCount", 2);
            model.setVariable("countedCount", 1);
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).as("una seduta scritta a mano che il piano conta: chi l'ha scritta al posto della disciplina (02/11)")
                .contains("Una seduta che avevi scritto tu conta nel piano: quella settimana ne mette una in meno, e la tua"
                        + " resta dov&#39;è.")
                .contains("<span class=\"plan-session-tag\"> · Scritta da te</span>");
        String byYou = html.substring(html.indexOf("sab 17"), html.indexOf("plan-session-how", html.indexOf("sab 17")));
        assertThat(byYou).contains("Scritta da te").doesNotContain(" · Nuoto");
        // La seduta con una scheda è la scheda (03/11, Luca: «myono deve creare delle vere e proprie schede con l'editor,
        // eseguibili»): la riga intera apre /plans/{id}, con «Scritta da Myono» e gli esercizi; le altre restano senza.
        String rows = html.substring(html.indexOf("<ul class=\"record-list\""),
                html.indexOf("</ul>", html.indexOf("<ul class=\"record-list\"")));
        String card = rows.substring(rows.lastIndexOf("<li", rows.indexOf("ven 16")), rows.indexOf("</li>", rows.indexOf("ven 16")));
        assertThat(card).contains("class=\"record-tile plan-session-row has-card\"")
                .contains("<a class=\"record-open\" href=\"/plans/" + MYONO_CARD + "\">")
                .contains("<span class=\"plan-session-tag\"> · Scritta da Myono</span>")
                .contains("Military press, Squat a corpo libero e altri 4 esercizi.")
                .contains("record-go");
        assertThat(card.indexOf("Total body B")).as("il nome dentro al collegamento")
                .isGreaterThan(card.indexOf("<a class=\"record-open\""));
        assertThat(rows.split("<a class=\"record-open\"", -1)).as("un solo collegamento: le sedute senza scheda no")
                .hasSize(2);
        assertThat(html)
                .contains("Migliorare in uno sport").contains("Nuoto")
                .as("le settimane sono gia' scritte: niente «Proponi la settimana» (Luca, 03/10)")
                .doesNotContain("Proponi la settimana")
                .as("con sedute fuori il numero lo dice una riga sola").doesNotContain("Piano creato: 24 sedute nel calendario.")
                .contains("Ho inserito 24 sedute su 26: negli altri giorni hai già altri allenamenti.")
                .contains("id=\"settimane\"")
                .contains("Settimana 2 di 8 · 12 ott – 18 ott")
                .contains("Nuoto a ritmo").contains("10×100 m con 15&quot; di recupero")
                .contains(" · fatta").contains(" · saltata")
                .contains("href=\"/piani/" + SWIM + "?settimana=1#settimane\"")
                .contains("href=\"/piani/" + SWIM + "?settimana=3#settimane\"")
                .contains("Nessuna data collegata")
                .as("i «?» dicono a cosa serve «Collega» (Luca, 03/10): sulla carta delle date e nei due gruppi del foglio")
                .contains("Collegare una data dice al piano cosa sta preparando: la vedi qui")
                .contains("Collegare una data dice al piano cosa sta preparando: la vedi in «Le date del piano»")
                .contains("Due piani collegati diventano uno");
        assertThat(html).as("lo scheletro detto in cima alla carta, sopra la settimana (Luca, 31/10)")
                .contains("Queste sono le attività previste dal programma. Ogni settimana Myono le smista sui tuoi giorni,"
                        + " secondo la tua condizione e le tue abitudini");
        assertThat(html.indexOf("plan-skeleton-note")).isLessThan(html.indexOf("card-head"));
        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"collega\"");
        assertThat(sheet).isPositive();
        String inside = html.substring(sheet, html.indexOf("</dialog>", sheet));
        assertThat(inside)
                .contains("data-sheet-autoopen=\"1\"")
                .contains("action=\"/piani/" + SWIM + "/collega\"")
                .contains("name=\"eventi\" value=\"" + RACE + "\"")
                .contains("name=\"piani\" value=\"" + MARATHON + "\"")
                .contains("No, tienilo da solo");
        assertThat(html).contains("action=\"/piani/" + SWIM + "/elimina\"")
                .contains("Sì, eliminalo");
    }

    /**
     * Luca, 03/11, con la pagina del piano appena confermato e il calendario delle attività accanto: <i>«Dopo aver confermato un
     * piano di allenamento, la schermata che si apre deve mostrarmi anche il calendario del mese»</i>. La stessa carta del
     * calendario delle attività (un frammento solo), sopra le settimane, con le frecce che sfogliano il mese restando sul piano.
     */
    @Test
    @DisplayName("il piano mostra il calendario del mese, quello delle attività, e le frecce restano sul piano")
    void thePlanShowsTheMonth() {
        var cell = new app.myono.service.PlannedSessionService.MonthCell(java.time.LocalDate.of(2026, 11, 9), true, false,
                false, List.of("strength"), List.of());
        String html = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", true);
            model.setVariable("planWeek", week());
            model.setVariable("month", new app.myono.service.PlannedSessionService.MonthGrid(java.time.YearMonth.of(2026, 11),
                    List.of(cell)));
            model.setVariable("monthOffset", 0);
            model.setVariable("agendaWeekOffset", 0);
            model.setVariable("monthBase", "/piani/" + SWIM);
            model.setVariable("monthWeek", 2);
        });
        assertThat(html).doesNotContain("??").endsWith("</main>");
        String month = TemplatePages.element(html, "class=\"card agenda-month-card\"");
        assertThat(month).as("la carta del calendario delle attività").contains("novembre 2026").contains("agenda-month-grid")
                .contains("data-sport=\"strength\"")
                .as("le frecce sfogliano il piano, senza ancore come sull'agenda")
                .contains("href=\"/piani/" + SWIM + "?mese=-1&amp;settimana=2\"")
                .contains("href=\"/piani/" + SWIM + "?mese=1&amp;settimana=2\"");
        assertThat(html.indexOf("agenda-month-card")).as("sopra le settimane").isLessThan(html.indexOf("id=\"settimane\""));
    }

    /**
     * Luca, 08/12, con un video del calendario: <i>«Se clicco un allenamento presente in calendario deve aprirmi i dettagli di
     * quell'allenamento non la proposta per inserirne uno nuovo, se tocco spazio vuoto allora va bene proposta per inserirne
     * uno nuovo»</i>. Ogni casella con una seduta apriva il foglio «Nuova seduta».
     */
    @Test
    @DisplayName("la casella con un allenamento apre quell'allenamento, quella vuota la nuova seduta")
    void aCellWithAWorkoutOpensIt() {
        java.util.UUID session = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        java.util.UUID done = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b2");
        var planned = new app.myono.service.PlannedSessionService.MonthCell(java.time.LocalDate.of(2026, 11, 20), true,
                false, false, List.of("running"), List.of(), session, null);
        var loose = new app.myono.service.PlannedSessionService.MonthCell(java.time.LocalDate.of(2026, 11, 3), true,
                false, true, List.of("strength"), List.of(), null, done);
        var empty = new app.myono.service.PlannedSessionService.MonthCell(java.time.LocalDate.of(2026, 11, 21), true,
                false, false, List.of());
        String html = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", true);
            model.setVariable("planWeek", week());
            model.setVariable("month", new app.myono.service.PlannedSessionService.MonthGrid(java.time.YearMonth.of(2026, 11),
                    List.of(loose, planned, empty)));
            model.setVariable("monthOffset", 0);
            model.setVariable("agendaWeekOffset", 0);
            model.setVariable("monthBase", "/piani/" + SWIM);
            model.setVariable("monthWeek", 2);
        });
        String month = TemplatePages.element(html, "class=\"card agenda-month-card\"");
        assertThat(month)
                .as("la seduta del giorno, nella sua settimana")
                .contains("href=\"/planned?seduta=" + session + "&amp;mese=0#seduta-" + session + "\"")
                .as("l'allenamento fatto senza seduta, anche in un giorno passato")
                .contains("href=\"/activities/" + done + "\"")
                .as("e il giorno vuoto la nuova seduta, lui solo")
                .contains("nuova=2026-11-21")
                .doesNotContain("nuova=2026-11-20");
    }

    /** Il nuoto con la scelta sui giorni con altri allenamenti. */
    private static PlanCard swim(app.myono.model.BesideChoice beside) {
        PlanCard plan = swim();
        return new PlanCard(plan.id(), plan.title(), plan.purposeKeys(), plan.disciplineKey(), plan.sportName(),
                plan.startLabel(), plan.endLabel(), plan.open(), plan.raceBlock(), plan.ofSchedules(), plan.paused(),
                plan.week(), plan.weeks(), plan.events(), beside);
    }

    private static String planPage(PlanCard plan, java.util.function.Consumer<WebContext> more) {
        return render("training/plan", model -> {
            model.setVariable("plan", plan);
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", true);
            more.accept(model);
        });
    }

    /**
     * L'interruttore «Accanto agli altri allenamenti» (30/11, Luca: sulla pagina del piano non c'era un modo di cambiare idea
     * dopo, si rifaceva il piano): il tocco manda l'opposto di adesso, e acceso da qui due dure insieme no («senza-dure»). Un
     * piano chiuso, o a generatore spento, non lo mostra.
     */
    @Test
    @DisplayName("l'interruttore «Accanto agli altri allenamenti»: spento manda «senza-dure», acceso manda «false»")
    void theBesideSwitch() {
        String off = planPage(swim(), model -> { });
        String form = TemplatePages.element(off, "<form class=\"plan-beside\"");
        assertThat(form).contains("action=\"/piani/" + SWIM + "/accanto\"").contains("Accanto agli altri allenamenti")
                .containsPattern("name=\"si\" value=\"senza-dure\"")
                .containsPattern("role=\"switch\"[^>]*aria-checked=\"false\"");

        String on = TemplatePages.element(planPage(swim(app.myono.model.BesideChoice.ON), model -> { }),
                "<form class=\"plan-beside\"");
        assertThat(on).containsPattern("name=\"si\" value=\"false\"").containsPattern("aria-checked=\"true\"");

        assertThat(planPage(swim(), model -> model.setVariable("generatorOn", false)))
                .as("a generatore spento le settimane non si riscrivono: niente interruttore").doesNotContain("plan-beside");
    }

    /**
     * Dopo il sì di «Mettile lo stesso», o dopo l'interruttore (30/11, Luca: la riga diceva ancora «negli altri giorni hai già
     * altri allenamenti», meno precisa): quante stanno accanto, i giorni con due dure insieme con «Non metterle», quelle
     * saltate per un test o una gara; e dopo l'interruttore «Ho riscritto le settimane», non «Piano creato».
     */
    @Test
    @DisplayName("dopo il sì: quante accanto, le dure insieme con «Non metterle», e niente «negli altri giorni»")
    void afterTheYesTheLinesSayWhatIsBeside() {
        var beside = new app.myono.service.PlanProposals.Beside(true, true, 6, List.of("lun 30 nov"), List.of());
        String created = planPage(swim(app.myono.model.BesideChoice.ON), model -> {
            model.setVariable("successKey", "trainingPlan.created");
            model.setVariable("writtenCount", 16);
            model.setVariable("droppedCount", 1);
            model.setVariable("countedCount", 0);
            model.setVariable("beside", beside);
        });
        assertThat(created).doesNotContain("??").endsWith("</main>")
                .as("quante sono entrate, anche con qualcosa saltato: la riga «su N» non c'è più")
                .contains("Piano creato: 16 sedute nel calendario.")
                .contains("6 sedute stanno in giorni in cui hai già altri allenamenti: le ho messe accanto")
                .contains("In un giorno hai una seduta dura accanto a un&#39;altra dura:").contains("<li>lun 30 nov</li>")
                .containsPattern("(?s)action=\"/piani/" + SWIM + "/accanto\".*?value=\"senza-dure\".*?>Non metterle<")
                .contains("Una seduta non l&#39;ho messa: cade in un giorno di test o di gara.")
                .doesNotContain("negli altri giorni hai già altri allenamenti").doesNotContain(">Saltale<");

        String rewritten = planPage(swim(app.myono.model.BesideChoice.ON), model -> {
            model.setVariable("writtenCount", 16);
            model.setVariable("droppedCount", 0);
            model.setVariable("besideSaved", true);
            model.setVariable("beside", new app.myono.service.PlanProposals.Beside(true, true, 0));
        });
        assertThat(rewritten).contains("Ho riscritto le settimane: 16 sedute nel calendario.").doesNotContain("Piano creato");

        // E a ogni visita, senza flash (30/11, «il sì vale per sempre, ma si dice»): i giorni come stanno adesso.
        String visit = planPage(swim(app.myono.model.BesideChoice.ON), model -> model.setVariable("besideNow",
                new app.myono.service.PlanProposals.Beside(true, true, 0, List.of("mer 9 dic", "ven 11 dic"), List.of())));
        assertThat(visit).doesNotContain("??").endsWith("</main>")
                .contains("In 2 giorni hai una seduta dura accanto a un&#39;altra dura:")
                .containsPattern("<li>mer 9 dic</li>\\s*<li>ven 11 dic</li>")
                .containsPattern("(?s)action=\"/piani/" + SWIM + "/accanto\".*?value=\"senza-dure\".*?>Non metterle<")
                .doesNotContain("stanno in giorni in cui hai già altri allenamenti");
    }

    /**
     * Il piano appena nato (04/11, Luca: «Quando creo un nuovo piano deve essere scritto bello grande che si riadatterà ogni
     * volta alle mie disponibilità», e con la prima settimana inserita «deve sempre aprirmi anche il form di selezione della
     * disponibilità»; mock B): la carta grande dopo «Crea il piano», e i giorni di questa settimana quando parte da questa.
     */
    @Test
    @DisplayName("appena creato: la carta grande «si adatta a te»; da questa settimana anche i giorni, i passati spenti, e «Sistema da oggi»")
    void aNewPlanSaysItAdapts() {
        java.time.LocalDate monday = java.time.LocalDate.of(2026, 11, 2);
        var week = new app.myono.dto.AvailableWeek(monday, java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(day -> new app.myono.dto.DayAvailability(day, day == java.time.DayOfWeek.THURSDAY, false))
                .toList(), false);
        java.util.function.Consumer<WebContext> base = model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("generatorOn", false);
        };
        String thisWeek = render("training/plan", model -> {
            base.accept(model);
            model.setVariable("planAdapts", true);
            model.setVariable("adaptsWeek", week);
            model.setVariable("adaptsMonday", monday);
            model.setVariable("adaptsToday", monday.plusDays(2));
            model.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });
        assertThat(thisWeek).doesNotContain("??").endsWith("</main>");
        String card = TemplatePages.element(thisWeek, "<section class=\"card plan-adapts\"");
        assertThat(card).contains("Ogni settimana si risistema sui tuoi giorni").contains("href=\"/chat\"")
                .contains("I tuoi giorni questa settimana, da oggi")
                .contains("Vale solo per questa settimana").contains("Sistema da oggi")
                .as("«Sistema da oggi» porta a «Riorganizza la settimana» (13/11: era «Mostra la settimana» degli orari)")
                .contains("href=\"/planned?ripianifica=#settimana\"").doesNotContain("/settimana/mostra")
                .as("lunedì e martedì passati: spenti; i giorni si guardano, senza ore e senza collegamenti")
                .contains("<span class=\"avail-day is-past\"").contains("<span class=\"avail-day is-set\"")
                .doesNotContain("/orari").doesNotContain("avail-t").doesNotContain("giorno=");
        assertThat(thisWeek.indexOf("plan-adapts")).as("in cima, sopra il riassunto del piano")
                .isLessThan(thisWeek.indexOf("plan-summary"));

        String nextWeek = render("training/plan", model -> {
            base.accept(model);
            model.setVariable("planAdapts", true);
        });
        assertThat(TemplatePages.element(nextWeek, "<section class=\"card plan-adapts\""))
                .contains("Ogni settimana si risistema sui tuoi giorni").doesNotContain("da oggi");

        String later = render("training/plan", base::accept);
        assertThat(later).as("la carta solo dopo la creazione").doesNotContain("plan-adapts");

        // Cosa il piano ha preso dal riquadro (05/11), detto in una riga sotto «Piano creato».
        String kept = render("training/plan", model -> {
            base.accept(model);
            model.setVariable("planNoteSaid", List.of(
                    new PlanBookController.PlanNoteSaid("trainingPlan.note.rule.easy", "Giovedì", null),
                    new PlanBookController.PlanNoteSaid("trainingPlan.note.rule.sport", "Domenica", "sport.running"),
                    new PlanBookController.PlanNoteSaid("trainingPlan.note.rule.runs", null, null,
                            List.of("run.write.kind.THRESHOLD", "run.write.kind.INTERVALS"))));
        });
        assertThat(TemplatePages.element(kept, "<div class=\"alert alert-success plan-note-said\""))
                .contains("Dalle tue parole il piano tiene:").contains("Giovedì: niente di pesante ·")
                .contains("Domenica: Corsa ·")
                .as("the turn of the hard runs asked in the box (20/12), in its order")
                .contains("Corsa, le sedute dure a turno: Soglia, Ripetute.");
    }

    @Test
    @DisplayName("il rifiuto del tetto dei piani aperti dice il numero, non «{0}»")
    void theCapRefusalSaysTheNumber() {
        String html = render("training/plan-new", model -> {
            newPlanPage(model);
            model.setVariable("draft", new PlanBookController.PlanDraft("IMPROVE_SPORT", null, null, null,
                    "settimane", "8", null, null, null, null, null, null, (short) 3, null, null, null, null));
            model.setVariable("purposes", PlanPurpose.values());
            model.setVariable("disciplines", SportType.declarable());
            model.setVariable("goals", RaceGoal.values());
            model.setVariable("generatorOn", true);
            model.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
            model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
            model.setVariable("races", List.of());
            model.setVariable("planError", "trainingPlan.error.tooMany");
            model.setVariable("planErrorArg", 6);
        });
        assertThat(html).contains("Hai già 6 piani aperti").doesNotContain("{0}");
    }

    @Test
    @DisplayName("a generatore spento le settimane non ci sono, e al loro posto niente (D4, 09/10)")
    void withoutTheGeneratorThereAreNoWeeks() {
        String html = render("training/plan", model -> {
            model.setVariable("plan", swim());
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("linkOpen", false);
            model.setVariable("generatorOn", false);
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).doesNotContain("id=\"settimane\"")
                .as("«Proponi la settimana» portava alla settimana proposta, tolta con L7: nessun comando al suo posto")
                .doesNotContain("Proponi la settimana").doesNotContain("/programmazione");
    }

    @Test
    @DisplayName("un blocco chiuso con le sue date: niente «Chiudi» né X per scollegare, ma «Elimina» sì")
    void aClosedPlanOnlyReads() {
        PlanCard closed = new PlanCard(MARATHON, "Maratona di Roma", List.of("race"), null, null, "1 lug 2026",
                "14 set 2026", false, true, false, false, 11, 11, List.of(race()));
        String html = render("training/plan", model -> {
            model.setVariable("plan", closed);
            model.setVariable("candidates", new PlanBookService.Candidates(List.of(), List.of()));
            model.setVariable("linkOpen", false);
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).contains("Questo piano è chiuso.").doesNotContain("plan-skeleton-note")
                .doesNotContain("/scollega").doesNotContain("/chiudi").doesNotContain("id=\"collega\"");
        assertThat(html).as("chiuso non toglieva le sue sedute, e senza «Elimina» restavano per sempre (11/10)")
                .contains("/piani/" + MARATHON + "/elimina").contains("Elimina il piano");
    }

    private static final app.myono.dto.TrainingPlanView LEGS = new app.myono.dto.TrainingPlanView(UUID.randomUUID(),
            "Gambe", null, List.of(), 0);
    private static final app.myono.dto.TrainingPlanView INTERVALS = new app.myono.dto.TrainingPlanView(
            UUID.randomUUID(), "Ripetute 6×1000", null, List.of(), 0, SportType.RUNNING, List.of(
                    app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK, 6,
                            1000, null, "4:45/km", 90, null)));

    @Test
    @DisplayName("un piano con le schede (mock 3): la settimana, il foglio, le durate con le loro date, le gare")
    void theSchedulePlanFormRenders() {
        UUID race = UUID.randomUUID();
        // Dal 02/11 la pagina è solo «Modifica il piano»: un piano di schede nuovo non si compone più (DA-FARE §65).
        UUID editing = UUID.randomUUID();
        String html = render("training/plan-schedules-new", model -> {
            model.setVariable("draft", new app.myono.controller.SchedulePlanController.Draft("Verso Hyrox Milano",
                    List.of("MONDAY:" + LEGS.id(), "TUESDAY:" + INTERVALS.id()), "8", race.toString(), true));
            model.setVariable("composer", new app.myono.dto.SchedulePlanComposer(List.of(
                    new app.myono.dto.SchedulePlanComposer.Entry(0, "lun", "MONDAY:" + LEGS.id(), LEGS),
                    new app.myono.dto.SchedulePlanComposer.Entry(1, "mar", "TUESDAY:" + INTERVALS.id(), INTERVALS)),
                    List.of(LEGS, INTERVALS),
                    List.of(new app.myono.dto.SchedulePlanComposer.WeekOption(4, "12 ottobre", "8 novembre"),
                            new app.myono.dto.SchedulePlanComposer.WeekOption(8, "12 ottobre", "6 dicembre"),
                            new app.myono.dto.SchedulePlanComposer.WeekOption(12, "12 ottobre", "3 gennaio")),
                    List.of(new app.myono.dto.SchedulePlanComposer.RaceOption(race, "Hyrox Milano", "sab 12 dicembre",
                            "12 dicembre", List.of("16 novembre", "19 ottobre", "12 ottobre", "12 ottobre"))),
                    "19 ottobre", "12 dicembre", "12 ottobre"));
            model.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
            model.setVariable("mostEntries", 14);
            model.setVariable("addOpen", false);
            model.setVariable("editing", editing);
            model.setVariable("formAction", "/piani/" + editing + "/modifica");
            sheet(model, null, List.of(LEGS, INTERVALS));
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html)
                .contains("action=\"/piani/" + editing + "/modifica\"").contains("value=\"sempre\"").contains(">Sempre<")
                .contains("data-from-sempre=\"12 ottobre\"").contains("«Sempre»: finché non lo fermi.")
                .contains("Modifica il piano").contains(">Verso Hyrox Milano<")
                .contains("value=\"MONDAY:" + LEGS.id() + "\"").contains("value=\"togli-1\"")
                .contains("Palestra · ").contains("Corsa · 6 km")
                .contains("+ Aggiungi una scheda a un giorno").contains("data-sheet-open=\"aggiungi\"")
                .contains("8 sett.").contains("Da 19 ottobre a 12 dicembre.")
                .contains("data-span-template=\"Da {from} a {to}.\"")
                .contains("sab 12 dicembre · il piano finisce lì").contains("data-from-8=\"19 ottobre\"")
                .contains("Carico che cresce").contains("+7% a settimana, scarico ogni 4ª")
                .contains("name=\"cresce\" value=\"on\" role=\"switch\" checked")
                .contains("Salva il piano").doesNotContain("Metti in calendario")
                .as("il foglio: i giorni e le schede appartengono al modulo per attributo")
                .contains("name=\"giorno\" form=\"schedule-plan\"").contains("name=\"scheda\" form=\"schedule-plan\"")
                .contains("value=\"aggiungi\"");
        assertThat(html.indexOf("value=\"resta\"")).as("Invio nel titolo non riscrive il piano")
                .isPositive().isLessThan(html.indexOf("value=\"salva\""));
        assertThat(html).as("con le gare segnate, nessun «+ Segna una gara o un test»")
                .doesNotContain("value=\"gara\"").doesNotContain("Segna una gara o un test");

        String sheet = TemplatePages.element(html, "id=\"aggiungi\"");
        assertThat(sheet).as("le discipline, come in «Scegli la scheda» (24/10): Palestra scelta, e non partono col modulo")
                .containsPattern("<input type=\"radio\" name=\"disciplina-foglio\" data-plan-sheet-sport"
                        + " value=\"STRENGTH\" checked")
                .contains(">Palestra<").contains(">Corsa<")
                .doesNotContain("name=\"disciplina-foglio\" form=");
        assertThat(sheet).as("la carta di palestra si vede ed e' scelta, quella di corsa aspetta la sua pastiglia")
                .containsPattern("class=\"schedule-plan-goal is-shown\" data-sport=\"STRENGTH\">\\s*"
                        + "<input type=\"radio\" name=\"scheda\" form=\"schedule-plan\" value=\"" + LEGS.id() + "\" checked")
                .containsPattern("class=\"schedule-plan-goal\" data-sport=\"RUNNING\">\\s*"
                        + "<input type=\"radio\" name=\"scheda\" form=\"schedule-plan\" value=\"" + INTERVALS.id() + "\">");
    }

    /** Le pastiglie del foglio come le scrive {@code SchedulePlanController.page}: si apre sulla prima disciplina. */
    /**
     * Quello che {@code PlanBookController.create} mette sempre sulla pagina «Nuovo piano»: le scelte della palestra del
     * builder (30/11), i tetti delle volte e il modulo della scheda vuoto. Ogni prova ci scrive sopra quello che guarda.
     */
    private static void newPlanPage(WebContext model) {
        model.setVariable("purposes", PlanPurpose.values());
        model.setVariable("disciplines", SportType.declarable());
        model.setVariable("goals", RaceGoal.values());
        model.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
        model.setVariable("mostWeeks", PlanBookService.MOST_WEEKS);
        model.setVariable("races", List.of());
        model.setVariable("gymSplits", app.myono.model.GymSplit.values());
        model.setVariable("gymFocuses", app.myono.model.GymFocus.values());
        model.setVariable("gymPlaces", app.myono.model.GymPlace.offered());
        model.setVariable("gymMinutes", app.myono.dto.GymBrief.MINUTES);
        model.setVariable("gymForm", new app.myono.dto.GymBriefForm());
        model.setVariable("mostPerSport", app.myono.dto.DisciplineMix.MOST_PER_DISCIPLINE);
        model.setVariable("mostPerWeek", app.myono.dto.GymBrief.MOST_DAYS);
    }

    private static void sheet(WebContext model, String eventFrom, List<app.myono.dto.TrainingPlanView> library) {
        java.util.Map<SportType, Long> counts = new java.util.EnumMap<>(SportType.class);
        library.forEach(one -> counts.merge(one.sport(), 1L, Long::sum));
        List<app.myono.controller.HistoryFilter.Chip> chips = counts.entrySet().stream()
                .map(one -> new app.myono.controller.HistoryFilter.Chip(one.getKey(), one.getValue())).toList();
        model.setVariable("sheetFilter", new app.myono.controller.HistoryFilter(chips, null, library.size()));
        model.setVariable("sheetSport", library.get(0).sport());
        model.setVariable("sheetPick", library.get(0).id());
        model.setVariable("eventFrom", eventFrom == null ? "piano" : eventFrom);
        model.setVariable("eventSheetClose", "/piani/schede/nuovo?bozza=1");
    }

    @Test
    @DisplayName("«Modifica il piano» (L4): la stessa pagina, con la durata e la gara, e «Salva il piano»")
    void theEditPageRenders() {
        UUID plan = UUID.randomUUID();
        String html = render("training/plan-schedules-new", model -> {
            model.setVariable("draft", new app.myono.controller.SchedulePlanController.Draft("Base",
                    List.of("MONDAY:" + LEGS.id()), null, null, false));
            model.setVariable("composer", new app.myono.dto.SchedulePlanComposer(List.of(
                    new app.myono.dto.SchedulePlanComposer.Entry(0, "lun", "MONDAY:" + LEGS.id(), LEGS)),
                    List.of(LEGS), List.of(new app.myono.dto.SchedulePlanComposer.WeekOption(4, "a", "b"),
                            new app.myono.dto.SchedulePlanComposer.WeekOption(8, "a", "b"),
                            new app.myono.dto.SchedulePlanComposer.WeekOption(12, "a", "b")),
                    List.of(), "a", "b", "a"));
            model.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
            model.setVariable("mostEntries", 14);
            model.setVariable("addOpen", false);
            model.setVariable("editing", plan);
            model.setVariable("formAction", "/piani/" + plan + "/modifica");
            sheet(model, "piano:" + plan, List.of(LEGS));
            model.setVariable("eventSheetClose", "/piani/" + plan + "/modifica?bozza=1");
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).contains("action=\"/piani/" + plan + "/modifica\"").contains("Modifica il piano")
                .contains("value=\"salva\"").contains("Salva il piano").contains("href=\"/piani/" + plan + "\"")
                .as("anche la durata e la gara (Luca, 09/10)").contains("Per quanto").contains("name=\"settimane\"");
        assertThat(html).as("senza gare, il modo di segnarne una (24/10): un comando del modulo, non lo script")
                .containsPattern("<button class=\"schedule-plan-add\" type=\"submit\" name=\"comando\" value=\"gara\""
                        + " formnovalidate>\\+ Segna una gara o un test</button>");
        String race = TemplatePages.element(html, "id=\"event-sheet\"");
        assertThat(race).as("il foglio della gara, chiuso, che dice da dove parte e torna qui con la bozza")
                .doesNotContain(" open=\"open\"").contains("name=\"from\" value=\"piano:" + plan + "\"")
                .contains("href=\"/piani/" + plan + "/modifica?bozza=1\"");
        assertThat(TemplatePages.element(html, "id=\"aggiungi\"")).as("una disciplina sola: niente pastiglie")
                .doesNotContain("data-plan-sheet-sport");
    }

    @Test
    @DisplayName("un piano «Sempre» in pausa: «In pausa», nessuna barra, «Riprendi»")
    void aPausedForeverPlanRenders() {
        UUID id = UUID.randomUUID();
        var view = new app.myono.dto.SchedulePlanView(id, "Base", 0, 5, null, "lunedì 12 ottobre",
                "domenica 15 novembre", true, List.of(), List.of(), null, true, true);
        String html = render("training/plan-schedules", model -> model.setVariable("plan", view));

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html).contains("Piano · sempre").contains(">In pausa<").contains("/piani/" + id + "/riprendi")
                .contains("Da lunedì 12 ottobre, finché non lo fermi.")
                .doesNotContain("dash-progress").doesNotContain("/pausa\"");
    }

    @Test
    @DisplayName("il piano di schede in corso (mock 4): la settimana, la barra a trattini, lo stato, i posti rimasti fuori")
    void theSchedulePlanRenders() {
        UUID id = UUID.randomUUID();
        var view = new app.myono.dto.SchedulePlanView(id, "Verso Hyrox Milano", 8, 3, 39L, "19 ottobre",
                "12 dicembre", true, List.of(
                        new app.myono.dto.SchedulePlanView.Row(UUID.randomUUID(), "lun", "sport-strength", "Gambe",
                                "strength", null, null, null, 6, app.myono.dto.SchedulePlanView.State.DONE, null),
                        new app.myono.dto.SchedulePlanView.Row(UUID.randomUUID(), "sab", "sport-running", "Lungo lento",
                                "running", new java.math.BigDecimal("17.0"), null, null, null,
                                app.myono.dto.SchedulePlanView.State.TODO, "+1")),
                List.of(new app.myono.dto.SchedulePlanView.Missing("gio", "Simulazione Hyrox", true)),
                new app.myono.dto.SchedulePlanView.Growth(14, false, 4), false, false);
        String html = render("training/plan-schedules", model -> {
            model.setVariable("plan", view);
            model.setVariable("writtenCount", 30);
            model.setVariable("droppedCount", 2);
        });

        assertThat(html).doesNotContain("??").endsWith("</main>");
        assertThat(html)
                .contains("Piano · 8 settimane").contains("Settimana 3 di 8").contains("Fra 39 giorni")
                .contains("class=\"dash-progress schedule-plan-bar\"")
                .contains("Palestra · 6 esercizi").contains("Corsa · 17 km (+1)")
                .contains("Questa settimana +14% sul carico della prima. La 4ª è di scarico.")
                .contains(">Fatta<").contains(">Da fare<")
                .contains("gio: «Simulazione Hyrox» non è entrata, il giorno era già occupato.")
                .contains("Piano creato: 30 sedute nel calendario.")
                .contains("/piani/" + id + "/chiudi").contains("/piani/" + id + "/elimina")
                .as("i due comandi del mock 4").contains("/piani/" + id + "/pausa").contains("Metti in pausa")
                .contains("href=\"/piani/" + id + "/modifica\"").contains("Modifica il piano");
        assertThat(html.split("class=\"is-done\"", -1)).hasSize(3);
    }

    private static String render(String template, Consumer<WebContext> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine).process(template, Set.of("main"), context).strip();
    }

    /** One step of «Nuovo piano», whole, by its number. */
    private static String step(String html, int n) {
        return TemplatePages.element(html, "id=\"plan-step-" + n + "\" data-plan-step=");
    }
}
