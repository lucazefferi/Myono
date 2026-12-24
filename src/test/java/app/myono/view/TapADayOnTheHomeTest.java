package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Toccando una colonna della home si apre quello che c'è in programma quel giorno.
 *
 * <p><b>Chiesto così:</b> <i>"Cliccando le varie giornate nella home deve aprirmi un box uguale a
 * quello «in programma oggi» ma con scritto «in programma X» — mercoledì, giovedì, ossia il giorno
 * corrispondente — coi dettagli dell'attività programmata e link «modifica o sposta attività» che
 * rimanda alla programmazione settimanale."</i>
 *
 * <p>Le sette colonne dicono <b>cosa</b> e <b>se</b> — una sagoma dentro un cerchio, una spunta — e
 * non hanno posto per dire quanto: in quaranta pixel «Palestra 60 min» non ci sta. Il riquadro sotto
 * lo diceva per un giorno solo, il più vicino, quindi per sapere cosa c'era giovedì bisognava aprire
 * un'altra pagina.
 */
class TapADayOnTheHomeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 15);
    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    private static DayPlan plan(LocalDate day, SportType... sports) {
        return new DayPlan(day, java.util.Arrays.stream(sports)
                .map(sport -> new PlannedSessionView(UUID.randomUUID(), sport, day, null, null,
                        null, null, null, null, PlannedStatus.PLANNED, null, null))
                .map(PlannedSessionView.class::cast)
                .toList());
    }

    /**
     * L'identificatore è la data in forma ISO e non un indice: gli indici ripartono da zero in ogni
     * settimana del carosello, e tre pannelli con gli stessi sette identificatori sarebbero ventuno
     * etichette che ne aprono sette.
     */
    @Test
    @DisplayName("ogni giorno si aggancia al suo riquadro con la propria data")
    void everyDayIsKeyedByItsOwnDate() {
        assertThat(plan(TODAY).key()).isEqualTo("2026-09-15");
        assertThat(plan(TODAY.plusWeeks(1)).key())
                .as("la stessa colonna di un'altra settimana ha un'altra chiave")
                .isEqualTo("2026-09-22");
    }

    /** «Oggi» e «domani» si leggono meglio di un nome di giorno, e sono le parole di sempre. */
    @Test
    @DisplayName("oggi e domani si chiamano così, il resto col nome del giorno")
    void todayAndTomorrowKeepTheirWords() {
        assertThat(plan(TODAY).nearnessKey(TODAY)).isEqualTo("planned.today");
        assertThat(plan(TODAY.plusDays(1)).nearnessKey(TODAY)).isEqualTo("planned.tomorrow");
        assertThat(plan(TODAY.plusDays(2)).nearnessKey(TODAY)).isNull();
        assertThat(plan(TODAY.plusDays(2)).dayName(Locale.ITALIAN)).isEqualTo("giovedì");
        assertThat(plan(TODAY.plusDays(2)).dayLabel()).isEqualTo("17/09");
    }

    /** Un giorno senza niente lo dice: una colonna che si tocca e non risponde sembra un guasto. */
    @Test
    @DisplayName("un giorno vuoto è vuoto, e il riquadro lo dice")
    void anEmptyDaySaysSo() throws IOException {
        assertThat(plan(TODAY).isEmpty()).isTrue();
        assertThat(plan(TODAY, SportType.RUNNING).isEmpty()).isFalse();

        assertThat(withoutMarkupComments(read(STRIP)))
                .contains("th:if=\"${plan.isEmpty()}\"")
                .contains("#{next.planned.nothing}");
    }

    /**
     * L'etichetta si stende sopra la colonna invece di contenerla: un {@code <li>} non può essere un
     * {@code <label>}, e mettere il contenuto dentro un'etichetta vorrebbe dire rifare la
     * disposizione della colonna dentro di lei.
     *
     * <p>Il margine azzerato perché è un {@code <label>}: la regola globale dei moduli lo raggiunge,
     * ed è già costata una volta sul cerchio delle sedute di {@code /planned}.
     */
    @Test
    @DisplayName("la colonna si tocca senza cambiare di un pixel")
    void theColumnBecomesTappableWithoutMoving() throws IOException {
        String page = withoutMarkupComments(read(STRIP));

        assertThat(page).contains("<label class=\"week-day-open\" th:for=\"'wd-' + ${col.day()}\">");
        assertThat(page)
                .as("e dice ad alta voce di quale giorno si tratta")
                .contains("#{week.day.open(");

        String css = withoutCodeComments(read(CSS));
        int rule = css.indexOf(".week-day-open {");
        assertThat(rule).isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .contains("position: absolute")
                .contains("inset: 0")
                .as("azzerato, perché label { margin } lo raggiunge")
                .contains("margin: 0");
    }

    /**
     * Radio e non caselle, con un gruppo solo: la mutua esclusione sta dentro al tipo di controllo.
     * E {@code +} e non {@code ~} nel foglio di stile — i riquadri sono tutti fratelli, e {@code ~}
     * prende ogni fratello successivo.
     */
    @Test
    @DisplayName("se ne apre uno alla volta, e la regola usa +")
    void oneOpensAtATime() throws IOException {
        String page = withoutMarkupComments(read(STRIP));

        assertThat(page)
                .contains("<input type=\"radio\" name=\"week-open\" class=\"week-plan-toggle\"");
        // Dal 04/10 il giorno toccato si apre sotto la settimana, e all'arrivo li' non e' aperto niente: il giorno
        // programmato piu' vicino sta gia' in alto, in «In programma» (week-strip :: today), sempre aperto.
        assertThat(page).as("sotto la settimana nessun giorno parte aperto").doesNotContain("th:checked=\"${openDay");
        assertThat(page).as("in alto il giorno programmato più vicino")
                .contains("th:if=\"${comingDay != null and comingDay.equals(plan.day())}\"");

        String css = withoutCodeComments(read(CSS));
        assertThat(css)
                .contains(".week-plan-toggle:checked + .week-plan-day { display: flex;")
                .doesNotContain(".week-plan-toggle:checked ~");
        // A tester, 23/12: «Quando clicco i giorni mi riporta alla home». The tap focuses the radio, the browser scrolls a
        // focused field into view, and parked at -9999px that was the first part of the home's carousel.
        assertThat(css).as("the radio is hidden where it stands")
                .contains("\n.week-plan-toggle { position: absolute; width: 1px; height: 1px; margin: 0; opacity: 0;"
                        + " pointer-events: none; }")
                .doesNotContain(".week-plan-toggle { position: absolute; left: -9999px; }");
    }

    /**
     * L'apertura la fa il gruppo di radio da solo; lo script dice soltanto <b>quale</b> delle sette
     * colonne sta parlando nel riquadro. Qui e non nel foglio di stile per la stessa ragione dei
     * pannelli dell'agenda: i radio stanno sotto la striscia, e nessun combinatore CSS guarda
     * all'indietro.
     */
    @Test
    @DisplayName("la colonna aperta si accende, e una sola alla volta")
    void theOpenColumnLightsUp() throws IOException {
        String js = withoutCodeComments(read(JS));

        assertThat(js).contains("document.querySelector('.week-plans')");
        assertThat(js)
                .contains("plans.addEventListener('change', show);")
                .contains("document.querySelectorAll('.week-day.is-open')");

        String css = withoutCodeComments(read(CSS));
        int rule = css.indexOf(".week-day.is-open {");
        assertThat(rule).isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .as("il contorno e la faccia: il solo contorno ce l'ha già il giorno di oggi")
                .contains("box-shadow: inset")
                .contains("--solid:");
    }

    /**
     * <i>"Un link «modifica o sposta attività» che rimanda alla programmazione settimanale per
     * poterla spostare, annullare o modificare nei suoi dettagli."</i> Dritto alla griglia della
     * settimana e non in cima alla pagina: un collegamento che scarica una pagina e la lascia
     * scorrere dall'inizio è un collegamento a cui bisogna credere.
     */
    @Test
    @DisplayName("il riquadro porta alla programmazione settimanale, dritto alla griglia")
    void theBoxLinksToTheWeeklyEditor() throws IOException {
        String page = withoutMarkupComments(read(STRIP));
        assertThat(page)
                .contains("<a class=\"next-planned-edit\"")
                .contains("th:text=\"#{next.planned.edit}\"");
        // E porta la seduta con se': "deve aprirmi «la tua settimana» con l'attivita' di corsa
        // giovedi' aperta e modificabile". Dal 06/10 non c'e' bisogno di andare all'agenda: la carta ha le caselle
        // della SUA seduta, e ognuna apre il suo foglio sulla home (TheDayCardIsTheSessionPanelTest).
        assertThat(page)
                .as("ogni carta ha le caselle della SUA seduta; un giorno vuoto non ne ha e va all'agenda")
                .contains("~{fragments/planned-actions :: cells(${booked})}")
                .contains("@{/planned} + '#settimana'");
        assertThat(read(Path.of("src/main/resources/messages_it.properties")))
                .contains("next.planned.edit=Modifica, elimina o sposta attività");

        // E di la' quella seduta nasce aperta, invece del radio "nessuno". Resa, dal taglio 3: il
        // pannello e' un frammento, e quello che conta e' il radio che la pagina scrive.
        app.myono.dto.PlannedSessionView giovedi = AgendaPages.corsa(AgendaPages.LUNEDI.plusDays(3));
        String agenda = AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(giovedi));
            model.put("openSession", giovedi.id());
        });
        assertThat(agenda)
                .containsPattern("<input[^>]*id=\"manage-" + giovedi.id() + "\"[^>]*checked")
                .as("e il «nessuno» si fa da parte quando si arriva con una seduta")
                .doesNotContainPattern("<input[^>]*id=\"agenda-open-none\"[^>]*checked");
        assertThat(read(Path.of(
                        "src/main/java/app/myono/controller/PlannedSessionController.java")))
                .contains("@RequestParam(required = false) UUID seduta")
                .contains("model.addAttribute(\"openSession\", seduta);");
    }

    /**
     * I riquadri stanno <b>dentro</b> il frammento che li genera, e il frammento si chiude dove deve.
     *
     * <p>Non è pignoleria: spostandoli lì dentro la prima volta il taglio ha mangiato il
     * {@code </th:block>} che chiudeva {@code strip}, e con quello tutto il resto del file —
     * {@code cycleLabel}, {@code eventRow}, {@code days} — è finito <b>dentro</b> il frammento.
     * Dentro un frammento un elemento non è solo una definizione: è anche markup che si rende, con i
     * suoi parametri mai passati. La pagina si ferma a metà con stato 200, la risposta arriva
     * troncata e con essa sparisce lo script in fondo al layout — il difetto contro cui il commento
     * in cima a {@code days} mette in guardia da prima di questo commit.
     */
    @Test
    @DisplayName("il frammento della striscia si chiude prima delle definizioni che seguono")
    void theStripFragmentClosesBeforeTheOtherFragments() throws IOException {
        String markup = read(STRIP).replaceAll("(?s)<!--.*?-->", "");
        String[] lines = markup.split("\n");

        int depth = 0;
        int closesAt = -1;
        boolean inside = false;
        for (int i = 0; i < lines.length && closesAt < 0; i++) {
            long opens = lines[i].split("<th:block\\b", -1).length - 1;
            long shuts = lines[i].split("</th:block>", -1).length - 1;
            if (!inside && lines[i].contains("th:fragment=\"strip\"")) {
                inside = true;
                depth = (int) (opens - shuts);
                continue;
            }
            if (inside) {
                depth += (int) (opens - shuts);
                if (depth == 0) {
                    closesAt = i;
                }
            }
        }

        assertThat(closesAt).as("il frammento si chiude").isGreaterThan(0);
        for (String other : new String[] { "cycleLabel(cycle)", "eventRow(event, from)", "days(week)" }) {
            int at = -1;
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].contains("th:fragment=\"" + other + "\"")) {
                    at = i;
                }
            }
            assertThat(at).as(other + " esiste").isGreaterThan(0);
            assertThat(at)
                    .as(other + " sta fuori da «strip», se no si rende da solo con i parametri nulli")
                    .isGreaterThan(closesAt);
        }
    }
}
