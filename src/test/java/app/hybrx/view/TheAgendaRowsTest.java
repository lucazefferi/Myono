package app.hybrx.view;

import static app.hybrx.view.AgendaPages.LUNEDI;
import static app.hybrx.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.AppSection;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.service.PlannedSessionService.AgendaDay;
import app.hybrx.service.PlannedSessionService.RecordedActivity;

/**
 * <b>Gli elenchi dell'agenda sono righe come quelle della home</b> (mock 03, taglio 3, 26/09).
 *
 * <p>Una riga di elenco si fa sempre allo stesso modo ({@code src/main/resources/CLAUDE.md}): a
 * sinistra il segno da 40 punti, il nome, sotto la riga piccola, a destra il numero o lo stato, la X
 * fuori dal collegamento. Qui ce ne sono quattro famiglie, e ognuna tiene una richiesta scritta:
 * <ul>
 *   <li>gli allenamenti registrati con la X — <i>«se in homepage inserisco un'attività manualmente,
 *       nella schermata del calendario non risulta e non posso eliminarla»</i> (il mock la toglieva,
 *       vince la richiesta);</li>
 *   <li>le sedute fuori da questa settimana, con giorno e mese nella casella;</li>
 *   <li>«Come organizzi la settimana», che dice da dove viene la regola — <i>«dal tuo storico» non è
 *       «l'hai scelto tu»</i> — e si apre anche senza script;</li>
 *   <li>i piani che si sommano, da due in su, e «Chiedi una settimana a Hybrx», che porta alla
 *       proposta vera su {@code /programmazione}.</li>
 * </ul>
 */
class TheAgendaRowsTest {

    private static final RecordedActivity MANO = new RecordedActivity(UUID.randomUUID(), "running",
            8200, 44, true);
    private static final RecordedActivity ALTRO = new RecordedActivity(UUID.randomUUID(), "training",
            null, 30, false);

    private static List<AgendaDay> settimanaConRegistrati() {
        return IntStream.range(0, 7).mapToObj(LUNEDI::plusDays)
                .map(day -> new AgendaDay(day, List.of(), List.of(), List.of(),
                        day.equals(OGGI) ? List.of(MANO, ALTRO) : List.of()))
                .toList();
    }

    @Test
    @DisplayName("un allenamento registrato è una riga: la sagoma, il giorno, i numeri, e la X per toglierlo")
    void aRecordedWorkoutIsARowWithItsCross() {
        String page = AgendaPages.planned(model -> {
            model.put("agendaWeek", settimanaConRegistrati());
            model.put("agendaHasRecorded", true);
        });

        String row = AgendaPages.element(page, "href=\"/activities/" + MANO.id() + "\"");
        String tile = AgendaPages.whole(page, page.lastIndexOf("<li", page.indexOf(row)));
        assertThat(tile).contains("record-tile").contains("record-ico")
                .contains(">Corsa<").contains("8,2 km").contains("44 min").contains("scritto a mano");
        int link = tile.indexOf("class=\"record-open\"");
        int erase = tile.indexOf("class=\"record-erase\"");
        assertThat(erase).as("la X fuori dal collegamento").isGreaterThan(tile.indexOf("</a>"));
        String form = AgendaPages.element(tile, "class=\"record-erase\"");
        assertThat(form).contains("action=\"/activities/" + MANO.id() + "/delete\"")
                .contains("name=\"back\" value=\"/planned\"")
                .contains("data-confirm=\"Sei sicuro di voler eliminare questa attività")
                .contains("class=\"orb-x\"");
        assertThat(link).isPositive();

        String other = AgendaPages.whole(page,
                page.lastIndexOf("<li", page.indexOf("href=\"/activities/" + ALTRO.id() + "\"")));
        assertThat(other).as("una disciplina senza sagoma sua ha la sagoma di una seduta, non il vuoto")
                .contains("ico-training");
    }

    @Test
    @DisplayName("fuori da questa settimana: giorno e mese nella casella, lo stato, e la X che chiede prima")
    void theSessionsOutsideTheWeekAreRows() {
        PlannedSessionView avanti = AgendaPages.corsa(LocalDate.of(2026, 10, 20));
        PlannedSessionView mancata = AgendaPages.seduta(LocalDate.of(2026, 9, 29), SportType.STRENGTH,
                null, (short) 60, null, PlannedStatus.PLANNED);
        PlannedSessionView lontana = AgendaPages.corsa(LocalDate.of(2027, 1, 12));
        String page = AgendaPages.planned(model -> model.put("planned", List.of(mancata, avanti, lontana)));

        assertThat(page).contains("Fuori da questa settimana");
        String row = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("for=\"manage-" + avanti.id() + "\"")));
        assertThat(row).containsPattern("record-ico-day\">\\s*<b[^>]*>20</b>\\s*<span[^>]*>OTT</span>")
                .contains("8 km")
                .as("la riga si apre toccandola: il pannello della seduta, sotto di lei")
                .contains("id=\"seduta-" + avanti.id() + "\"");
        String cross = AgendaPages.element(row, "class=\"record-erase\"");
        assertThat(cross).contains("action=\"/planned/" + avanti.id() + "/delete\"")
                .contains("data-confirm=\"Sei sicuro di voler eliminare questa seduta in programma?");

        String missed = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("for=\"manage-" + mancata.id() + "\"")));
        assertThat(missed).as("la seduta rimasta indietro lo dice").contains("Non registrata");
        String missedLabel = AgendaPages.element(missed, "class=\"record-open\"");
        assertThat(AgendaPages.element(missedLabel, "class=\"record-sub"))
                .as("nella riga piccola, in coda, come «Modifica» nella home: a destra una colonna"
                        + " di stato si prendeva il nome («Forza…» a 360 punti)")
                .containsPattern("agenda-row-end[^\"]*\"[^>]*>Non registrata<");
        assertThat(missedLabel)
                .as("e a destra del nome niente colonna di stato: il numero dove c'e', altrimenti la sola X")
                .doesNotContainPattern("class=\"[^\"]*\\brecord-state\\b");
        assertThat(AgendaPages.element(row, "class=\"record-open\""))
                .as("«in programma» non si scrive: e' quello che una seduta e' finche' non e' altro")
                .doesNotContain("In programma");

        String far = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("for=\"manage-" + lontana.id() + "\"")));
        assertThat(far).as("l'anno sotto il mese, quando non è quest'anno").contains(">2027<");
        assertThat(row).doesNotContain(">2026<");

        assertThat(AgendaPages.planned(model -> { }))
                .as("senza niente fuori settimana la carta non si disegna")
                .doesNotContain("Fuori da questa settimana");
    }

    /**
     * Aperto il pannello di una seduta fuori settimana, la riga aveva due X una sopra l'altra: quella
     * della riga, che elimina, e 60 punti sotto quella del pannello, che chiude (verifica nel browser,
     * 26/09). Due segni uguali con due significati: col pannello aperto resta quella che chiude, e
     * «Elimina» sta nella fila dei comandi. Senza {@code :has()} restano le due, come prima.
     */
    @Test
    @DisplayName("col pannello aperto la riga fuori settimana ha una X sola, quella che chiude")
    void anOpenRowHasOneCross() throws java.io.IOException {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).containsPattern(
                "\\.agenda-row:has\\(> \\.agenda-manage-toggle:checked\\) > \\.record-erase\\s*\\{[^}]*display: none");
    }

    @Test
    @DisplayName("«Come organizzi la settimana» è una riga che dice da dove viene la regola, e apre il foglio")
    void theHabitsAreARowThatSaysWhereTheRuleComesFrom() {
        java.util.Map<String, String> said = java.util.Map.of(
                "statedApart", "Diversi · scelto da te",
                "statedTogether", "Insieme · scelto da te",
                "learnedApart", "Diversi · dal tuo storico",
                "learnedTogether", "Insieme · dal tuo storico",
                "unknown", "Non ancora scelto");
        for (String apart : said.keySet()) {
            String page = AgendaPages.planned(model -> model.put("habitsApart", apart));
            String row = AgendaPages.element(page, "id=\"abitudini\"");
            assertThat(row).as(apart).contains("Come organizzi la settimana")
                    .contains("data-sheet-open=\"week-habits\"")
                    .as(apart + ": senza script ricarica l'agenda con il foglio aperto, e senza"
                            + " ancora - la pagina che torna dov'era non la vuole (ThePageComesBackWhereItWasTest)")
                    .containsPattern("href=\"/planned\\?abitudini=[^\"#]*\"");
            assertThat(row)
                    .as(apart + ": la riga piccola dice la SUA frase - una regola scelta dall'atleta che"
                            + " si legge «dal tuo storico» passava, con una frase qualunque delle tre")
                    .containsPattern("record-sub[^>]*>\\s*" + java.util.regex.Pattern.quote(said.get(apart))
                            + "\\s*<");
        }
    }

    @Test
    @DisplayName("i piani si sommano: la riga c'è da due in su, e porta all'elenco dei piani")
    void thePlansRowFromTwoUp() {
        assertThat(AgendaPages.planned(model -> model.put("plansInAgenda", 1L)))
                .doesNotContain("href=\"/programma#piani\"");
        String page = AgendaPages.planned(model -> model.put("plansInAgenda", 2L));
        String row = AgendaPages.whole(page, page.lastIndexOf("<li", page.indexOf("href=\"/programma#piani\"")));
        assertThat(row).contains("Gestisci i piani").contains("2 piani si sommano");
    }

    @Test
    @DisplayName("«Chiedi una settimana a Hybrx» porta alla proposta vera, e dice quando una proposta aspetta")
    void askingForAWeekLeadsToTheProposal() {
        assertThat(AgendaPages.planned(model -> model.put("canPropose", false)))
                .doesNotContain("href=\"/programmazione#propose\"");
        String page = AgendaPages.planned(model -> model.put("canPropose", true));
        String row = AgendaPages.whole(page,
                page.lastIndexOf("<li", page.indexOf("href=\"/programmazione#propose\"")));
        assertThat(row).contains("Chiedi una settimana a Hybrx").contains("Decidi tu cosa entra")
                .doesNotContain("Proposta in attesa");
        String waiting = AgendaPages.planned(model -> {
            model.put("canPropose", true);
            model.put("proposal", new Object());
        });
        assertThat(AgendaPages.whole(waiting,
                        waiting.lastIndexOf("<li", waiting.indexOf("href=\"/programmazione#propose\""))))
                .as("con una proposta in attesa lo dice la riga piccola, nell'accento")
                .containsPattern("agenda-state-on\"?[^>]*>Proposta in attesa<");
        assertThat(page).as("l'ancora è sulla pagina della proposta, non qui").doesNotContain("id=\"propose\"");
        assertThat(AppSection.AI_PLAN.path())
                .as("e la chat, «Piano di allenamento AI», atterra dove sta la proposta")
                .isEqualTo("/programmazione#propose");
    }

    @Test
    @DisplayName("la schermata vuota dice cosa fare e porta al foglio «Nuova seduta»")
    void anEmptyWeekSaysWhatToDo() {
        String empty = AgendaPages.planned(model -> { });
        assertThat(empty).contains("Non hai ancora niente in programma")
                .contains("href=\"/programmazione?nuova=#nuova-seduta\"");

        String full = AgendaPages.planned(model -> model.put("agendaWeek",
                AgendaPages.settimana(AgendaPages.corsa(OGGI.plusDays(1)))));
        assertThat(full).as("con una seduta in settimana non si dice che non c'è niente")
                .doesNotContain("Non hai ancora niente in programma");
        String outside = AgendaPages.planned(model -> model.put("planned",
                List.of(AgendaPages.corsa(LocalDate.of(2026, 10, 20)))));
        assertThat(outside).doesNotContain("Non hai ancora niente in programma");
    }

    @Test
    @DisplayName("gli elenchi dell'agenda non hanno una disciplina da un altro mondo: il nome della scheda vince")
    void aGymSessionIsNamedByItsSchedule() {
        PlannedSessionView palestra = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LocalDate.of(2026, 10, 21), null, null, (short) 50, UUID.randomUUID(), "Forza B",
                null, PlannedStatus.PLANNED, null, null);
        String page = AgendaPages.planned(model -> model.put("planned", List.of(palestra)));
        String row = AgendaPages.whole(page, page.lastIndexOf("<li",
                page.indexOf("for=\"manage-" + palestra.id() + "\"")));

        assertThat(row).containsPattern("record-what\">Forza B<").contains("50 min");
    }
}
