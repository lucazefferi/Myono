package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.StartChoice;
import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.RunningWorkout;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca), resa con i template e i messaggi veri: al posto di «Che
 * allenamento fai?» e delle pagine a cui portava. La seduta di oggi in cima, le discipline in pastiglie, le schede con
 * quella che tocca a lei. Dal 26/10 una carta apre la sua scheda, dove si esegue, e INIZIA con la penna accanto non c'e'
 * piu' (Luca: «Voglio un mock per togliere il bottone modifica, al click della card devo entrare e poterla eseguire», e
 * dai mock la A). Dal 14/12 la disciplina si sceglie prima, dalle tessere di «Avvia un'attività». Dal 27/12 (mock B) ogni
 * scheda ha di nuovo «Inizia», con condividi, modifica e il cestino.
 */
class TheStartPageTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 23);
    private static final AthleteNow NOW = new AthleteNow(ROME, TODAY, LocalTime.of(18, 0));

    private static TrainingPlanView gym(String name) {
        TrainingPlanView shape = GymPages.forzaA();
        return new TrainingPlanView(UUID.randomUUID(), name, null, shape.exercises(), shape.totalSets());
    }

    private static Instant daysAgo(int days) {
        return ZonedDateTime.of(TODAY.minusDays(days), LocalTime.of(20, 0), ROME).toInstant();
    }

    private static PlannedSessionView gymToday() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null, (short) 75, null, null,
                null, PlannedStatus.PLANNED, null, null, null);
    }

    private static String page(StartChoice choice, PlannedSessionView today, Map<String, Object> more) {
        Map<String, Object> model = new HashMap<>(more);
        model.put("footerHidden", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("todaySession", today);
        model.put("todayPhoto", today == null ? null : "gym");
        model.put("todayVariant", null);
        model.put("choice", choice);
        model.putIfAbsent("pickSport", false);
        model.putIfAbsent("startScope", StartChoice.Scope.ALL);
        return TemplatePages.main("training/start", model);
    }

    /**
     * Luca, 08/11, con la pagina delle sue schede: <i>«Nuova scheda deve essere la prima voce e metti una separazione tra le
     * schede create dall'utente e le schede create da Myono»</i>. Dal 06/12 la separazione è il filtro in cima e l'etichetta
     * sulla carta (<i>«Le scritte create da te ecc non mi piace, fai tutto in stile più mobile»</i>, poi <i>«Entrambe filtro in
     * cima ed etichetta sulla carta»</i>): niente titoli fra i gruppi, l'ordine resta.
     */
    @Test
    @DisplayName("il filtro in cima, poi le tue, quelle di Myono e le importate, con la loro etichetta")
    void newFirstThenTheFilterThenMineThenMyonoThenImported() {
        TrainingPlanView shape = GymPages.forzaA();
        TrainingPlanView mine = gym("Spinta");
        TrainingPlanView written = new TrainingPlanView(UUID.randomUUID(), "Test di forza", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), true);
        TrainingPlanView photographed = new TrainingPlanView(UUID.randomUUID(), "Dalla palestra", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), false, true, null);
        String gym = TemplatePages.element(page(StartChoice.of(List.of(photographed, written, mine), Map.of(), NOW, null,
                null), null, Map.of()), "data-start-panel=\"STRENGTH\"");

        int filtro = gym.indexOf("class=\"start-filter\"");
        int spinta = gym.indexOf(">Spinta<");
        int test = gym.indexOf(">Test di forza<");
        int foto = gym.indexOf(">Dalla palestra<");
        assertThat(List.of(filtro, spinta, test, foto)).as("in quest'ordine").isSorted().doesNotContain(-1);
        assertThat(gym).as("i titoli fra i gruppi non ci sono più").doesNotContain("start-group")
                .doesNotContain(">Create da te<");
        assertThat(gym).as("il filtro: tutte, e ogni origine con quante")
                .containsPattern("value=\"all\" checked[^>]*>\\s*<span>Tutte</span>")
                .containsPattern("value=\"mine\"[^>]*><span>Mie</span><small>1</small>")
                .containsPattern("value=\"app\"[^>]*><span>Myono</span><small>1</small>")
                .containsPattern("value=\"imported\"[^>]*><span>Importate</span><small>1</small>");
        assertThat(gym.substring(spinta, test)).as("le tue senza etichetta").doesNotContain("start-origin");
        assertThat(gym.substring(test, foto)).as("quella di Myono").contains("start-origin is-app\">Myono<");
        assertThat(gym.substring(foto)).as("l'importata").contains(">Importata<");
    }

    /**
     * «Crea una nuova scheda» e «Importa da foto o screen» (27/12, Davide con l'elenco delle schede di un'altra app: <i>«Sezione
     * elenco schede ecc le voglio simile a questa»</i>; mock B), al posto di «Le tue schede» e del «+» del 06/12: sotto
     * «Palestra libera» e il filtro, sopra le schede. L'importazione è la strada della foto della creazione, già scelta, solo
     * dove le foto si leggono, con le stelline. Sulla bici, che schede non ne ha, niente.
     */
    @Test
    @DisplayName("palestra libera, il filtro, «Crea una nuova scheda» e «Importa da foto o screen», poi le schede")
    void freeGymThenTheFilterThenCreateAndImport() {
        TrainingPlanView shape = GymPages.forzaA();
        TrainingPlanView written = new TrainingPlanView(UUID.randomUUID(), "Test di forza", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), true);
        String page = page(StartChoice.of(List.of(written, gym("Spinta")), Map.of(), NOW, null, null), null,
                Map.of("scanAvailable", true));
        String gym = TemplatePages.element(page, "data-start-panel=\"STRENGTH\"");

        int libera = gym.indexOf("class=\"start-free-gym\"");
        int filtro = gym.indexOf("class=\"start-filter\"");
        int crea = gym.indexOf(">Crea una nuova scheda<");
        int importa = gym.indexOf(">Importa da foto o screen<");
        int prima = gym.indexOf(">Spinta<");
        assertThat(List.of(libera, filtro, crea, importa, prima)).as("in quest'ordine").isSorted().doesNotContain(-1);
        assertThat(TemplatePages.element(gym, "start-new")).startsWith("<a class=\"btn btn-primary start-new\" href=\"/plans/new?sport=STRENGTH\"");
        assertThat(TemplatePages.element(gym, "start-import").replaceAll("\\s+", " "))
                .startsWith("<a class=\"btn btn-secondary start-import\" href=\"/plans/new?sport=STRENGTH&amp;strada=foto#foto\"")
                .as("usa il modello: le stelline").contains("ico-ai");
        assertThat(gym).as("il titolo e il «+» non ci sono più").doesNotContain("Le tue schede").doesNotContain("start-plus");
        assertThat(page).as("niente segni nella testata").doesNotContain("page-top-signs");
        assertThat(TemplatePages.element(page(StartChoice.of(List.of(gym("Spinta")), Map.of(), NOW, null, null), null,
                Map.of()), "data-start-panel=\"STRENGTH\"")).as("senza la lettura delle foto niente importazione")
                .contains("start-new").doesNotContain("start-import");

        assertThat(page).as("la bici non c'e' piu' (12/12)").doesNotContain("data-start-panel=\"CYCLING\"");
    }

    @Test
    @DisplayName("con le schede di un'origine sola il filtro non c'è")
    void noFilterForOneOrigin() {
        String gym = TemplatePages.element(page(StartChoice.of(List.of(gym("Spinta"), gym("Tirata")), Map.of(), NOW, null,
                null), null, Map.of()), "data-start-panel=\"STRENGTH\"");
        assertThat(gym).contains(">Spinta<").doesNotContain("start-filter");
    }

    /**
     * Ogni scheda a due piani (27/12, mock B): sopra il nome, i conti e l'ultima volta, che aprono la scheda; sotto condividi
     * (il testo scritto dal server), modifica, il cestino che chiede prima, e «Inizia», che la fa partire come «Esegui». Una
     * scheda vuota non ha niente da far partire, e una a blocchi si modifica dove si legge. La data di creazione del 06/12 non
     * c'è più sulla riga (mock B).
     */
    @Test
    @DisplayName("ogni scheda: sopra cosa è, sotto condividi, modifica, cestino e «Inizia»")
    void eachScheduleHasItsCommands() {
        TrainingPlanView shape = GymPages.forzaA();
        TrainingPlanView push = new TrainingPlanView(UUID.randomUUID(), "Spinta", null, shape.exercises(),
                shape.totalSets(), SportType.STRENGTH, List.of(), false, false, Instant.parse("2026-12-06T00:08:00Z"));
        TrainingPlanView empty = new TrainingPlanView(UUID.randomUUID(), "Vuota", null, List.of(), 0);
        Map<String, Object> more = new HashMap<>();
        more.put("when", new RomeClock());
        more.put("shareTexts", Map.of(push.id(), "Spinta\n1. Panca piana: 3 × 10 · 40 kg"));
        String gym = TemplatePages.element(page(StartChoice.of(List.of(push, empty), Map.of(), NOW, null, null), null, more),
                "data-start-panel=\"STRENGTH\"");

        String row = TemplatePages.element(gym, "data-origin=\"mine\"");
        assertThat(row).startsWith("<article class=\"card start-row\"")
                .contains("<a class=\"start-row-open\" href=\"/plans/" + push.id() + "\"").contains(">Spinta<")
                .contains("5 esercizi · 15 serie").contains("Mai fatta")
                .as("la data di creazione non c'è più").doesNotContain("Creata il");
        String foot = TemplatePages.element(row, "class=\"start-row-foot\"");
        assertThat(foot).contains("data-share-text").contains("data-share-words=\"Spinta\n1. Panca piana: 3 × 10 · 40 kg\"")
                .contains("data-share-done=\"Copiata\"").contains("aria-label=\"Condividi la scheda\"")
                .contains("href=\"/plans/" + push.id() + "?modifica=1#plan-read\"").contains("aria-label=\"Modifica la scheda\"")
                .contains("action=\"/plans/" + push.id() + "/delete\"")
                .as("va nel Cestino, e lo dice").contains("data-confirm=\"Sei sicuro di voler eliminare questa scheda? "
                        + "Va nel Cestino con i suoi esercizi e le sue serie: per 30 giorni puoi rimetterla.\"")
                .contains("action=\"/plans/" + push.id() + "/execute\"").contains(">Inizia<");
        assertThat(List.of(foot.indexOf("data-share-text"), foot.indexOf("aria-label=\"Modifica la scheda\""),
                foot.indexOf("/delete\""), foot.indexOf("/execute\""))).as("condividi, modifica, cestino, Inizia").isSorted();

        String nothing = gym.substring(gym.indexOf(">Vuota<"));
        assertThat(nothing).as("una scheda vuota non parte e non si condivide").doesNotContain("/execute")
                .doesNotContain("data-share-text").contains("href=\"/plans/" + empty.id() + "\" aria-label=\"Modifica la scheda\"");
    }

    /** Il {@code when} delle pagine, per l'atleta a Roma e in italiano ({@code AthleteTimeFormat} non si costruisce da qui). */
    public record RomeClock() {
        public String format(Instant moment, String pattern) {
            return moment == null ? "" : java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ITALIAN)
                    .withZone(ROME).format(moment);
        }
    }

    /**
     * «Palestra libera» (14/11, mock m1 approvato da Luca; un tester: <i>«sarebbe bello avere la possibilità di scrivere
     * l'allenamento mentre lo faccio [...] ma senza la scheda già impostata»</i>): la carta dell'attività libera nella palestra,
     * sopra «Nuova scheda», anche quando di schede non ce n'è. Un invio e non un collegamento: una seduta nuova si scrive.
     */
    @Test
    @DisplayName("la palestra ha «Palestra libera» per prima, con il ▶, che apre una seduta senza scheda; le altre discipline no")
    void theFreeGymComesFirst() {
        String page = page(StartChoice.of(List.of(gym("Spinta")), Map.of(), NOW, null, null), null, Map.of());
        String gym = TemplatePages.element(page, "data-start-panel=\"STRENGTH\"");

        String free = TemplatePages.element(gym, "class=\"start-free-gym\"");
        assertThat(free).startsWith("<form").contains("method=\"post\"").contains("action=\"/allenamento/palestra-libera\"")
                .contains("<button class=\"plan-create-choice-card start-card\" type=\"submit\"")
                .contains(">Palestra libera<").contains("Senza scheda · a esercizi")
                .contains("Alla fine la tieni come scheda, se vuoi").contains("class=\"start-play\"");
        assertThat(gym.indexOf("class=\"start-free-gym\"")).as("sopra «Crea una nuova scheda»")
                .isLessThan(gym.indexOf(">Crea una nuova scheda<"));
        assertThat(TemplatePages.element(page(StartChoice.of(List.of(gym("Spinta")), Map.of(), NOW, null, "RUNNING"), null,
                Map.of()), "data-start-panel=\"RUNNING\"")).doesNotContain("palestra-libera");

        String none = TemplatePages.element(page(StartChoice.of(List.of(), Map.of(), NOW, null, "STRENGTH"), null,
                Map.of()), "data-start-panel=\"STRENGTH\"");
        assertThat(none).as("anche senza schede").contains("action=\"/allenamento/palestra-libera\"");
    }

    /**
     * Luca, 21/12, on «Scegli la scheda» of the menu with «Palestra libera» crossed out: <i>«Queste non deve esserci qua ma solo
     * in avvia allenamento. Ogni scheda memorizzata deve mostrare silouette dei muscoli allenati facendola tutta»</i>.
     */
    @Test
    @DisplayName("dal menu «Schede palestra» niente «Palestra libera», e ogni scheda ha le sue sagome dei muscoli")
    void theMenuListsTheCardsWithTheirMuscles() {
        TrainingPlanView spinta = gym("Spinta");
        app.myono.dto.MuscleMap map = new app.myono.dto.MuscleMap(false, 0, List.of(
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.CHEST, 0, 100, "#e81c24")));
        StartChoice choice = StartChoice.of(List.of(spinta, gym("Tirata")), Map.of(), NOW, null, null, StartChoice.Scope.GYM);
        String menu = page(choice, null, Map.of("startScope", StartChoice.Scope.GYM, "cardMuscles", Map.of(spinta.id(), map)));

        assertThat(menu).doesNotContain("start-free-gym").doesNotContain("palestra-libera");
        String card = TemplatePages.element(menu, "href=\"/plans/" + spinta.id() + "\"");
        assertThat(TemplatePages.element(card, "class=\"start-card-muscles\"").split("<svg", -1)).as("fronte e retro").hasSize(3);
        assertThat(TemplatePages.element(menu, "href=\"/plans/" + choice.opened().plans().get(1).plan().id() + "\""))
                .as("una scheda senza muscoli non ha le sagome").doesNotContain("start-card-muscles");

        assertThat(page(StartChoice.of(List.of(spinta), Map.of(), NOW, null, "STRENGTH"), null, Map.of()))
                .as("da «Avvia un'attività» c'è").contains("action=\"/allenamento/palestra-libera\"");
    }

    /**
     * Luca, 14/12: <i>«Omino apre selezione disciplina e poi le schede della relativa disciplina o esecuzione live»</i>, e
     * <i>«Le discipline devono venire scelte. In una pagina con i box con le immagini non con scelta in alto»</i>.
     */
    @Test
    @DisplayName("senza disciplina la pagina è «Avvia un'attività»: le tessere con la foto, che aprono la loro disciplina")
    void theTilesComeFirst() {
        StartChoice choice = StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, gymToday(), null);
        String page = page(choice, gymToday(), Map.of("pickSport", true));

        assertThat(page).contains(">Avvia un’attività<").contains(">Nuova sessione<")
                .contains("<a class=\"back-link\" href=\"/dashboard\">Indietro</a>")
                .as("niente schede, niente pastiglie").doesNotContain("start-form").doesNotContain("sport-chips")
                .doesNotContain("name=\"disciplina\"");
        assertThat(page).as("oggi resta in cima").contains("class=\"card week-plan live-today\"");
        String tiles = TemplatePages.element(page, "class=\"plan-tiles plan-create-tiles start-tiles\"");
        assertThat(tiles).contains("<a class=\"plan-tile\" href=\"/allenamento?sport=STRENGTH\" data-sport=\"strength\"")
                .contains("href=\"/allenamento?sport=RUNNING\" data-sport=\"running\"").contains(">Altro sport<")
                .as("nuoto e bici fuori dalle scelte (12/12)").doesNotContain(">Bici<").doesNotContain(">Nuoto<");
        assertThat(List.of(tiles.indexOf(">Palestra<"), tiles.indexOf(">Corsa<"), tiles.indexOf(">Hyrox<"),
                tiles.indexOf(">Altro sport<"))).as("l'ordine fisso del mock").isSorted().doesNotContain(-1);

        String others = page(StartChoice.of(List.of(), Map.of(), NOW, null, null, StartChoice.Scope.OTHERS), null,
                Map.of("pickSport", true, "startScope", StartChoice.Scope.OTHERS));
        assertThat(others).as("«Altre discipline» del menu tiene la voce").contains("href=\"/allenamento?sport=RUNNING&amp;schede=altre\"")
                .doesNotContain(">Palestra<");
    }

    @Test
    @DisplayName("una disciplina scelta: il suo nome in alto, «Indietro» alle tessere, oggi in cima, le schede che aprono la loro pagina")
    void theChoiceAsInTheMock() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta"), arms = gym("Braccia");
        StartChoice choice = StartChoice.of(List.of(push, legs, arms),
                Map.of(legs.id(), daysAgo(8), push.id(), daysAgo(1), arms.id(), daysAgo(4)), NOW, gymToday(), "STRENGTH");
        String page = page(choice, gymToday(), Map.of());

        assertThat(page).contains(">Scegli la scheda<").containsPattern("class=\"eyebrow\">Palestra<")
                .as("«Indietro» torna alle tessere (14/12)")
                .contains("<a class=\"back-link\" href=\"/allenamento\">Indietro</a>").doesNotContain("orb-x live-close");
        assertThat(page.indexOf("class=\"back-link\"")).as("prima del titolo").isLessThan(page.indexOf(">Scegli la scheda<"));
        String today = TemplatePages.element(page, "class=\"card week-plan live-today\"");
        assertThat(today).as("il promemoria di oggi, con la foto della home").contains("In programma oggi")
                .contains("Palestra").contains("75 min").contains("data-photo=\"gym\"").contains("Venerdì 23/10");
        assertThat(page).as("le pastiglie in alto non ci sono più (14/12)").doesNotContain("sport-chips")
                .doesNotContain("name=\"disciplina\"").doesNotContain("start-tiles");
        assertThat(page.split("data-start-panel=", -1)).as("solo la disciplina scelta").hasSize(2);

        String gym = TemplatePages.element(page, "data-start-panel=\"STRENGTH\"");
        assertThat(gym).contains(">Tocca a lei<").contains("Ultima volta").contains(">8 giorni fa<").contains(">ieri<")
                .contains("5 esercizi · 15 serie").as("la riga non ripete lo sport").doesNotContain("Palestra · 5")
                .as("«Crea una nuova scheda» al posto del «+» (27/12)")
                .contains("<a class=\"btn btn-primary start-new\" href=\"/plans/new?sport=STRENGTH\"");
        // Ogni scheda apre la sua pagina dalla parte di sopra, e sotto ha i suoi comandi (27/12, mock B).
        for (TrainingPlanView plan : List.of(legs, push, arms)) {
            String card = TemplatePages.element(gym, "href=\"/plans/" + plan.id() + "\"");
            assertThat(card).as(plan.name()).startsWith("<a class=\"start-row-open\"")
                    .contains(">" + plan.name() + "<").doesNotContain("<input");
        }
        assertThat(gym).as("la palestra non si fa col GPS").doesNotContain("/allenamento/corsa");
        // «Inizia» torna sulla riga (27/12, mock B): un modulo per scheda verso la sua esecuzione, nessuno che sceglie una
        // scheda fra tante.
        assertThat(page.split("/execute\"", -1)).as("un «Inizia» per scheda").hasSize(4);
        assertThat(page).doesNotContain("live-foot").doesNotContain("name=\"scelta\"");
        assertThat(page).as("la corsa non salvata la scrive run.js, e nasce nascosta").contains("data-live-draft hidden");
    }

    @Test
    @DisplayName("nella corsa la prima carta e' l'attivita' libera, che parte da li'; un CrossFit senza schede dice cosa fare")
    void theFreeRunAndAnEmptyDiscipline() {
        StartChoice choice = StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, null, "RUNNING");
        String page = page(choice, null, Map.of());

        assertThat(page).as("niente seduta oggi, niente carta").doesNotContain("live-today\"")
                .doesNotContain("name=\"seduta\"");
        String run = TemplatePages.element(page, "data-start-panel=\"RUNNING\"");
        // Non ha una scheda da aprire: la carta porta alla corsa dal vivo, e lo dice con il ▶ al posto della freccia.
        String free = TemplatePages.element(run, "data-start-free");
        assertThat(free).startsWith("<a class=\"plan-create-choice-card start-card\"")
                .contains("href=\"/allenamento/corsa?sport=RUNNING\"").contains(">Corsa libera<")
                .contains("Senza scheda · col GPS").contains("Tempo, distanza e passo").contains("class=\"start-play\"")
                .doesNotContain("start-open");
        assertThat(run).as("la corsa la crea «Crea una nuova scheda»")
                .contains("<a class=\"btn btn-primary start-new\" href=\"/plans/new?sport=RUNNING\"");
        assertThat(page).as("la bici non si sceglie piu' (12/12)").doesNotContain("data-start-panel=\"CYCLING\"")
                .doesNotContain("data-start-panel=\"SWIMMING\"");
        String swim = TemplatePages.element(page(StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, null, "CROSSFIT"), null,
                Map.of()), "data-start-panel=\"CROSSFIT\"");
        // Luca, 24/10: «Migliora la schermata quando non ci sono ancora schede»: una carta con la sagoma, il titolo, le tre
        // strade e il comando pieno, al posto della riga grigia e del tratteggio.
        String empty = TemplatePages.element(swim, "class=\"card start-empty\"");
        assertThat(empty).contains(">Ancora nessuna scheda<").contains("la scrivi tu, te la scrive Myono o la fotografi")
                .contains("class=\"btn btn-primary start-empty-go\"").contains("Nuova scheda di CrossFit")
                .contains("start-empty-ico");
        assertThat(swim).as("niente «Crea» sotto: il comando e' nella carta").doesNotContain("start-new")
                .contains("href=\"/plans/new?sport=CROSSFIT\"").doesNotContain("start-card");
    }

    /**
     * Con il GPS spento in «I tuoi consensi» (23/10) la corsa misura solo il tempo: la carta dell'attivita' libera non
     * promette il GPS.
     */
    @Test
    @DisplayName("col GPS spento in «I tuoi consensi» la corsa libera dice che misura solo il tempo")
    void theFreeRunWithTheGpsOff() {
        StartChoice choice = StartChoice.of(List.of(), Map.of(), NOW, null, "RUNNING");
        String page = page(choice, null, Map.of("gpsOff", true));
        String run = TemplatePages.element(page, "data-start-panel=\"RUNNING\"");
        assertThat(run).contains("Senza scheda · GPS spento").contains("Solo il tempo: i km li scrivi alla fine")
                .doesNotContain("col GPS").doesNotContain("Tempo, distanza e passo");
    }

    @Test
    @DisplayName("«hai gia' un allenamento in corso», tornato da «Esegui» di una scheda, dice quale e porta li'")
    void aWorkoutAlreadyOpen() {
        StartChoice nothing = StartChoice.of(List.of(), Map.of(), NOW, null, "SWIMMING");
        UUID open = UUID.randomUUID();
        String page = page(nothing, null, Map.of("workoutAlreadyRunning",
                new RunningWorkout(open, "Gambe", Instant.parse("2026-10-23T16:00:00Z"), true)));

        assertThat(TemplatePages.element(page, "class=\"alert alert-error running-blocked\""))
                .contains("href=\"/sessions/" + open + "\"").contains("Gambe").contains("data-arrive-here");
    }

    @Test
    @DisplayName("la seduta di oggi viaggia con la corsa libera, che la chiude")
    void todaysSessionTravels() {
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("8.0"), null, null, null, null, PlannedStatus.PLANNED, null, null,
                app.myono.model.SessionKind.EASY_RUN);
        String page = page(StartChoice.of(List.of(), Map.of(), NOW, run, null), run, Map.of());
        assertThat(TemplatePages.element(page, "data-start-panel=\"RUNNING\""))
                .contains("href=\"/allenamento/corsa?sport=RUNNING&amp;seduta=" + run.id() + "\"");
        String walking = page(StartChoice.of(List.of(), Map.of(), NOW, run, "WALKING"), run, Map.of());
        assertThat(TemplatePages.element(walking, "data-start-panel=\"WALKING\""))
                .contains("href=\"/allenamento/corsa?sport=WALKING&amp;seduta=" + run.id() + "\"");
        assertThat(page).contains("8 km");
    }

    /**
     * Luca, 24/10: <i>«Il footer non si deve vedere»</i>. Senza INIZIA (26/10) le carte arrivano fino in fondo, e senza il
     * pie' di pagina sotto l'ultima - «+ Nuova scheda» - finiva 24 punti sotto alla barra in basso (misurato a 360): la
     * pagina lascia sotto lo spazio della barra, come lo lasciava INIZIA. Chiesto alla cascata dei due fogli.
     */
    @Test
    @DisplayName("il pie' di pagina non si vede, e l'ultima carta non finisce sotto alla barra in basso")
    void theLastCardClearsTheBar() throws IOException {
        StringBuilder sheets = new StringBuilder();
        for (String sheet : List.of("app.css", "live.css")) {
            sheets.append(Files.readString(Path.of("src/main/resources/static/css", sheet),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        Cascade css = Cascade.ofText(sheets.toString());
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> page = Cascade.chain("html", "body", "main.app-shell.live-shell.start");
        assertThat(css.winner(page, "padding-bottom", phone).value()).as("lo spazio della barra in basso, sotto all'ultima")
                .contains("var(--bar-h)").contains("safe-area-inset-bottom");
        assertThat(css.winner(Cascade.chain("html", "body", "footer.site-footer.is-bare"), "display", phone).value())
                .as("il pie' di pagina non si vede").isEqualTo("none");
    }

    /** Una carta e' un collegamento, ma si legge come la carta: il testo non e' sottolineato ne' nell'accento. */
    @Test
    @DisplayName("una carta che apre la scheda non e' sottolineata ne' colorata come un collegamento")
    void aCardIsNotALinkToLookAt() throws IOException {
        StringBuilder sheets = new StringBuilder();
        for (String sheet : List.of("app.css", "live.css")) {
            sheets.append(Files.readString(Path.of("src/main/resources/static/css", sheet),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        Cascade css = Cascade.ofText(sheets.toString());
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell.live-shell.start",
                "div.start-form", "div.start-panels", "section.start-panel",
                "a.plan-create-choice-card.start-card");
        assertThat(css.winner(card, "text-decoration", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(card, "color", Cascade.Context.PHONE).value()).isEqualTo("inherit");
    }
}
