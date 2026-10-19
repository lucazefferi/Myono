package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.RunningWorkout;
import app.hybrx.dto.TrainingPlanView;

/**
 * <b>La libreria delle schede è una carta di righe, come nel mock 06</b> (taglio 4a, 26/09).
 *
 * <p>Prima ogni scheda era una carta a sé, con il collegamento esteso a velo ({@code ::after} con
 * {@code inset: 0}) e il bottone largo «Esegui scheda» sopra con uno {@code z-index}. Adesso è una
 * riga di elenco come quelle della home e dell'agenda ({@code li.record-tile}): <b>la presa a
 * sinistra</b> (<i>«l'icona per spostare le schede deve stare a sinistra»</i>, <i>«deve essere sempre
 * presente anche quando c'è solo una scheda»</i>), il collegamento con il nome e la riga piccola
 * («5 esercizi · 15 serie»), e in coda <b>«Esegui»</b>, un modulo <b>fratello</b> del collegamento -
 * un {@code <form>} dentro a un {@code <a>} non è markup valido. Il default del piano vince sul mock,
 * che toglieva «Esegui» dalla riga.
 *
 * <p>Le classi che lo script del trascinamento legge restano tutte ({@code .plan-cards},
 * {@code .plan-card-row}, {@code .plan-grip}, {@code .plan-place-field}, {@code .plan-move}):
 * nessuna riga di quello script è cambiata. Il modello è quello del controller vero.
 */
class TheLibraryRowsTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String page(GymPages.Server server, TrainingPlanView... library) {
        return GymPages.listPage(server.list(List.of(library)));
    }

    /** Le righe delle schede, intere. */
    private static List<String> rows(String page) {
        List<String> found = new ArrayList<>();
        Matcher li = Pattern.compile("<li class=\"[^\"]*\\bplan-row\\b[^\"]*\"").matcher(page);
        while (li.find()) {
            found.add(TemplatePages.whole(page, li.start()));
        }
        return found;
    }

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("la testata ha il titolo e una riga, e sotto il comando per crearne una")
    void theHeadAndTheCommand() {
        String page = page(new GymPages.Server(), GymPages.forzaA());
        String head = TemplatePages.element(page, "class=\"page-top\"");
        assertThat(head).contains("Allenamento").contains("<h1").contains(">I tuoi allenamenti<")
                .contains("Un allenamento è una seduta che ripeti: la scheda in palestra, l&#39;attività in pista o in vasca, il WOD, il circuito.");
        assertThat(page.split("<h1", -1)).as("un titolo solo").hasSize(2);
        assertThat(page).containsPattern("<a[^>]*class=\"btn btn-primary plan-new-bottom\"[^>]*href=\"/plans/new\"");
        assertThat(page).as("la foto non sta più qui: è la terza strada di /plans/new")
                .doesNotContain("/plans/import")
                .doesNotContain("plan-import");
    }

    /**
     * La voce del menu che porta qui ({@code /plans#schede}) trova la sua ancora anche quando le schede
     * sono zero: stava sulla carta dell'elenco (critiche P 13 e S E14). L'altra, {@code #nuova}, e' uscita
     * il 12/10: «Crea un allenamento» apre {@code /plans/new} direttamente.
     */
    @Test
    @DisplayName("l'ancora del menu c'è sempre, anche senza schede")
    void theMenuAnchorsAreAlwaysThere() {
        for (String page : List.of(page(new GymPages.Server()), page(new GymPages.Server(), GymPages.forzaA()))) {
            assertThat(page).contains("id=\"schede\"");
        }
        // Dal 12/10 il vuoto sono le carte delle discipline, ognuna con la sua voce per creare (Luca: «aggiungi voce crea un
        // nuovo allenamento per ogni disciplina»): la pagina dice cosa fare in ogni carta.
        assertThat(page(new GymPages.Server())).as("senza schede, ogni disciplina dice come crearne una")
                .contains("href=\"/plans/new?sport=STRENGTH\"").contains("Aggiungi scheda")
                .doesNotContain("plan-card-row");
    }

    /**
     * Le discipline chiuse, con la V a destra (Luca, 19/10: «tutte le discipline devono essere di base chiuse con la V a dx
     * per espanderle, e devono indicare "X schede" per palestra, "X attività" per le altre discipline, e sotto o affianco
     * "+ aggiungi attività/scheda". Se non c'è niente rimane solo "+ aggiungi attività"»).
     */
    @Test
    @DisplayName("una disciplina con allenamenti e' una piega chiusa con il conto e la V; una vuota ha solo «+ Aggiungi»")
    void theDisciplinesAreClosedFolds() {
        String page = page(new GymPages.Server(), GymPages.forzaA(), GymPages.lunga());
        String gym = TemplatePages.whole(page, page.indexOf("<section class=\"card plan-discipline\" id=\"sport-STRENGTH\""));
        assertThat(gym).as("chiusa: nessun open nel markup").containsPattern("<details class=\"plan-discipline-fold\"(?![^>]*\\bopen\\b)")
                .contains("2 schede").contains("session-detail-mark").contains("plan-card-row")
                .contains("Aggiungi scheda");
        assertThat(gym.indexOf("Aggiungi scheda")).as("«+ Aggiungi» fuori dalla piega: si vede anche chiusa")
                .isGreaterThan(gym.indexOf("</details>"));

        String run = TemplatePages.whole(page, page.indexOf("<section class=\"card plan-discipline\" id=\"sport-RUNNING\""));
        assertThat(run).as("vuota: niente piega, niente conto, niente V").doesNotContain("<details")
                .doesNotContain("plan-discipline-count").doesNotContain("session-detail-mark")
                .contains("Aggiungi attività");
    }

    /**
     * <b>E ci atterra sotto la barra, non dietro</b> (verifiche del taglio 4a, 26/09): lo scarto per
     * la barra appiccicata l'aveva solo {@code section[id]}, e l'ancora non sta più su una sezione.
     * Misurato con otto schede: l'ancora di allora finiva a 0, sotto una barra alta 69; con lo scarto a 90.
     */
    @Test
    @DisplayName("l'ancora ha lo scarto per la barra appiccicata")
    void theAnchorsLandBelowTheBar() throws IOException {
        for (String anchor : List.of("#schede")) {
            Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css());
            boolean found = false;
            while (rule.find()) {
                for (String one : rule.group(1).split(",")) {
                    if (one.strip().equals(anchor) && rule.group(2).matches("(?s).*scroll-margin-top:\\s*[1-9]\\d*px.*")) {
                        found = true;
                    }
                }
            }
            assertThat(found).as(anchor).isTrue();
        }
    }

    @Test
    @DisplayName("ogni scheda è una riga: la presa per prima, il collegamento, «Esegui» accanto e fuori")
    void everyPlanIsARow() {
        TrainingPlanView forza = GymPages.forzaA();
        TrainingPlanView lunga = GymPages.lunga();
        TrainingPlanView vuota = GymPages.vuota();
        String page = page(new GymPages.Server(), forza, lunga, vuota);
        assertThat(page).containsPattern("<div class=\"[^\"]*\\bplan-cards\\b")
                .containsPattern("<ul class=\"[^\"]*\\brecord-list\\b[^\"]*\\bplan-discipline-list\\b");

        List<String> rows = rows(page);
        assertThat(rows).hasSize(3);
        List<TrainingPlanView> plans = List.of(forza, lunga, vuota);
        for (int i = 0; i < 3; i++) {
            String row = rows.get(i);
            TrainingPlanView plan = plans.get(i);
            assertThat(row.substring(0, row.indexOf('>')))
                    .as("una tessera di elenco, e il gancio del trascinamento")
                    .containsPattern("\\brecord-tile\\b").containsPattern("\\bplan-card-row\\b");
            String inside = row.substring(row.indexOf('>') + 1).strip();
            assertThat(inside).as("la presa per prima, a sinistra: dal 09/10 e' la sagoma dello sport (mock A)")
                    .startsWith("<span class=\"record-ico plan-sport-ico plan-grip\"");

            Matcher opens = Pattern.compile("<a class=\"[^\"]*\\brecord-open\\b[^\"]*\"").matcher(row);
            assertThat(opens.find()).as("il collegamento della riga").isTrue();
            String link = TemplatePages.whole(row, opens.start());
            assertThat(link).startsWith("<a")
                    .contains("href=\"/plans/" + plan.id() + "\"")
                    .contains("<span class=\"record-what\">" + plan.name() + "</span>")
                    .contains("record-sub")
                    .as("nessun modulo dentro al collegamento").doesNotContain("<form")
                    .as("il nome è già nel collegamento: un'etichetta lo sostituirebbe, e «Modifica» mentirebbe")
                    .doesNotContain("aria-label");

            String run = TemplatePages.element(row, "/plans/" + plan.id() + "/execute");
            assertThat(run).as("«Esegui», un modulo suo, dopo il collegamento").startsWith("<form");
            // Un modulo che manda: POST e un bottone d'invio. «Esegui» type="button", o il modulo in
            // GET (un 405), restavano verdi (verifica delle prove del taglio 4a, V15 e V16).
            assertThat(run.substring(0, run.indexOf('>'))).containsPattern("\\smethod=\"post\"");
            assertThat(run).containsPattern("<button[^>]*\\stype=\"submit\"");
            assertThat(row.indexOf("/execute")).isGreaterThan(row.indexOf("</a>"));
            assertThat(run).contains(">Esegui</button>")
                    .contains("aria-label=\"Esegui " + plan.name() + "\"");
            assertThat(row).as("dove finirà salvando").contains("class=\"plan-place-field\"");
        }
        assertThat(TemplatePages.element(rows.get(0), "record-sub")).contains("Palestra · 5 esercizi · 15 serie");
        String empty = rows.get(2);
        assertThat(TemplatePages.element(empty, "/execute")).containsPattern("<button[^>]*\\bdisabled\\b");
        assertThat(TemplatePages.element(empty, "record-sub"))
                .as("la riga piccola dice cosa fare, corta perche' a 360 punti ci stia")
                .contains("Aggiungi esercizi");
    }

    @Test
    @DisplayName("le frecce di chi non ha lo script solo da due schede in su")
    void theArrowsOnlyWithTwo() {
        assertThat(page(new GymPages.Server(), GymPages.forzaA()))
                .contains("plan-sport-ico plan-grip")
                .doesNotContain("class=\"plan-move\"");
        String two = page(new GymPages.Server(), GymPages.forzaA(), GymPages.lunga());
        assertThat(two).contains("class=\"plan-move\"").contains("id=\"plan-order\"");
    }

    /**
     * «Me la scrive Hybrx» non e' piu' una riga della libreria (Luca, 09/10: <i>«togli me la scrive Hybrx come
     * scorciatoia»</i>): la strada sta in «+ Nuova scheda», al passo «Come» della palestra. La foto non ha mai avuto la
     * sua riga qui.
     */
    @Test
    @DisplayName("la libreria non ha la scorciatoia «Me la scrive Hybrx»: la strada e' in «Nuova scheda»")
    void noHybrxShortcut() {
        String with = page(new GymPages.Server(true, true), GymPages.forzaA());
        assertThat(with).doesNotContain("strada=hybrx").doesNotContain("strada=foto").doesNotContain("plan-way")
                .contains("href=\"/plans/new\"");
    }

    @Test
    @DisplayName("«Esegui» rifiutato: l'avviso nomina l'allenamento aperto e si porta in vista")
    void aRefusedRunIsSeen() {
        Map<String, Object> model = new GymPages.Server().list(List.of(GymPages.forzaA()));
        model.put("workoutAlreadyRunning",
                new RunningWorkout(UUID.randomUUID(), "Forza B", Instant.parse("2026-09-26T08:00:00Z"), true));
        String alert = TemplatePages.element(GymPages.listPage(model), "running-blocked");
        assertThat(alert).startsWith("<a").contains("data-arrive-here").contains("Forza B");
    }

    /**
     * <b>La presa sta a sinistra sullo schermo, non solo nel markup</b> (critiche P E1, S E13): la
     * regola di tutte le prese la mandava in fondo alla riga ({@code order: 9}), e in una riga flex
     * una prova sull'ordine del markup resta verde con la presa a destra. Nessuna regola che raggiunge
     * la presa della libreria le dà un {@code order} positivo; la misura vera è nel browser.
     */
    @Test
    @DisplayName("nessuna regola manda in fondo la presa della libreria")
    void theGripStaysOnTheLeft() throws IOException {
        assertThat(orderedGrips(css())).isEmpty();
    }

    @Test
    @DisplayName("la guardia vede la presa mandata in fondo, e lascia stare un order che non la sposta")
    void theGuardSeesAGripSentRight() {
        String sheet = String.join("\n",
                ".plan-grip { flex: 0 0 auto; order: 9; }",
                ".plan-row > .plan-grip { order: 2 }",
                ".plan-row > .plan-grip { order: -1; }",
                ".plan-row > .plan-grip { margin-left: 4px; }");
        assertThat(orderedGrips(sheet)).hasSize(2);
    }

    /**
     * <b>Niente velo, e la riga non torna la carta di prima</b> (critica P E2): con le regole di
     * {@code .plan-library-cards} ancora nel foglio la riga restava una griglia alta 92 con
     * {@code overflow: hidden}, cioè un contenitore che scorre nella catena della presa; con il
     * blocco a 520 punti si impilava, alta 189. Nessuna regola fuori da {@code .plan-row} dà alla
     * riga un {@code display} o una direzione, e nessuna stende il collegamento con un
     * {@code ::after}.
     */
    @Test
    @DisplayName("nessun velo sul collegamento, e nessuna regola vecchia sulla forma della riga")
    void noVeilAndNoOldCard() throws IOException {
        String css = css();
        assertThat(css).doesNotContain("plan-library-card");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1).strip();
            for (String one : selector.split(",")) {
                String part = one.strip();
                // ::after e ::before: il velo rimesso come ::before restava verde (V30). La presa
                // disegna i suoi punti con un ::before, ed e' la sola eccezione.
                if ((part.contains(".plan-row") || part.contains(".plan-cards")) && part.matches(".*::(?:after|before).*")
                        && !part.endsWith(".plan-grip::before")) {
                    throw new AssertionError("un velo sulla riga della libreria: " + selector);
                }
                // Le pseudo-classi con l'argomento tolte prima: «.plan-card-row:not(.plan-way)», la
                // forma del blocco vecchio a 520 punti, sfuggiva alla forma senza parentesi (V13b).
                String bare = part.replaceAll(":(?:not|is|where|has)\\([^()]*\\)", "");
                if (bare.matches(".*\\.plan-card-row(?:[.:][\\w-]+)*$") && !part.contains(".plan-row")
                        && rule.group(2).matches("(?s).*(?:^|[;\\s])(?:display|flex-direction|grid-template-columns)\\s*:.*")) {
                    throw new AssertionError("una regola che ridisegna la riga fuori da .plan-row: " + selector);
                }
            }
        }
    }

    /**
     * <b>La riga presa col dito è piena</b> (critica P E14): una tessera d'elenco non ha fondo, e la
     * riga in aria mostrava attraverso quella che stava scavalcando - «due nomi sovrapposti nello
     * stesso rettangolo». In aria e trasparente ai puntatori, perché {@code elementFromPoint} veda la
     * riga sotto.
     */
    @Test
    @DisplayName("la riga trascinata ha un fondo pieno, un'ombra e non prende il puntatore")
    void theLiftedRowIsOpaque() throws IOException {
        String css = css();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        String body = null;
        while (rule.find()) {
            if (rule.group(1).strip().equals(".plan-row.is-dragging")) {
                body = rule.group(2);
            }
        }
        assertThat(body).as("la regola della riga in aria").isNotNull()
                .contains("background: var(--surface-2)")
                .contains("pointer-events: none")
                .contains("box-shadow:");
        // E nessun'altra regola sulla riga in aria le toglie il fondo o le ridà il puntatore: una
        // regola dopo con un altro selettore restava verde (V23).
        Matcher later = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (later.find()) {
            for (String one : later.group(1).split(",")) {
                String part = one.strip();
                if (part.contains(".plan-row") && part.matches(".*\\.is-dragging$") && !part.equals(".plan-row.is-dragging")) {
                    assertThat(later.group(2)).as(part)
                            .doesNotContainPattern("(?:^|[;\\s])background(?:-color)?\\s*:")
                            .doesNotContainPattern("pointer-events\\s*:");
                }
            }
        }
    }

    /**
     * <b>La presa a sinistra, anche contro un fratello mandato davanti</b> (V31): un {@code order}
     * negativo sul collegamento o su «Esegui» li porta prima della presa. Solo le frecce di chi non
     * ha lo script ne hanno uno, perché prendono il posto della presa, che allora è nascosta.
     */
    @Test
    @DisplayName("nessun fratello della presa passa davanti a lei")
    void nothingGoesBeforeTheGrip() throws IOException {
        assertThat(siblingsBeforeTheGrip(css())).isEmpty();
        assertThat(siblingsBeforeTheGrip(".record-tile.plan-row > .record-open { order: -1; align-self: stretch; }"))
                .as("la guardia lo vede").hasSize(1);
    }

    private static List<String> siblingsBeforeTheGrip(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (!rule.group(2).matches("(?s).*(?:^|[;\\s])order\\s*:\\s*-.*")) {
                continue;
            }
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.contains(".plan-row") && !part.matches(".*\\.plan-(?:grip|move)$")) {
                    found.add(part);
                }
            }
        }
        return found;
    }

    /** I selettori che raggiungono la presa della libreria con un order positivo. */
    private static List<String> orderedGrips(String css) {
        List<String> found = new ArrayList<>();
        Pattern positive = Pattern.compile("(?:^|[;\\s])order\\s*:\\s*[1-9]");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.matches(".*\\.plan-grip(?:[.:][\\w-]+)*$") && positive.matcher(rule.group(2)).find()) {
                    found.add(part);
                }
            }
        }
        return found;
    }
}
