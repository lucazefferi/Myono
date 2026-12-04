package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import app.myono.controller.ExerciseCatalogController;
import app.myono.dto.CatalogExercise;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.TrainingPlanView;
import app.myono.dto.TypedSheet;
import app.myono.model.Role;
import app.myono.repository.TrainingPlanExerciseRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteLanguage;
import app.myono.service.CatalogLink;
import app.myono.service.ExerciseCatalog;
import app.myono.service.TrainingPlanService;

/**
 * <b>Dove si scrive il nome di un esercizio c'è il menu a tendina del catalogo</b> (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §7.2). Luca: <i>«quando scrivo un nome a mano, devo avere una lista a tendina
 * per scegliere l'esercizio»</i>, e <i>«mettere un consiglio sotto alla input di preferire il nome che trova nella
 * lista»</i>. Qui: i campi portano il segno per lo script e l'id nascosto con il nome giusto, la carta della scheda
 * rimette l'id salvato e quello scritto, il consiglio ha il suo «?», e il catalogo per il browser è quello del server
 * con le stesse chiavi.
 */
class ANameFieldOffersTheCatalogueTest {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    @Test
    @DisplayName("la scheda nuova: il nome ha il menu, l'id nascosto accanto, e il consiglio con il «?»")
    void theNewCardOffersTheList() {
        String page = GymPages.newPage(new GymPages.Server().newPlan(null));

        assertThat(page)
                .contains("data-catalog-field")
                .contains("data-catalog-suggest=\"Intendevi «%s»?\"")
                .containsPattern("<input type=\"hidden\" data-catalog-id\\s+name=\"exercises\\[0\\]\\.catalogId\" value=\"\">")
                .contains("class=\"explain catalog-hint\"").contains("Meglio un nome della lista")
                .contains("lo storico, i record e il coach lo riconoscono in tutte e due le lingue")
                .as("lo stampo che lo script clona ha il campo nascosto senza nome: lo rinumera reindex")
                .containsPattern("<input type=\"hidden\" data-catalog-id value=\"\">");
    }

    @Test
    @DisplayName("la carta della scheda: l'id salvato torna nel campo nascosto accanto al nome")
    void theCardCarriesTheSavedChoice() {
        PlanExerciseView bench = new PlanExerciseView(UUID.randomUUID(), "Panca piana con bilanciere", null,
                List.of(GymPages.serie(1, "8", "80", 90)), BENCH);
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.scheda("Spinta", bench), null));
        // Dal 04/12 (DA-FARE §120) la carta della bozza, cioè quella della creazione.
        String card = TemplatePages.element(TemplatePages.element(page, "id=\"palestra\""), "class=\"catalog-browse-row\"");

        assertThat(card)
                .containsPattern("<input type=\"hidden\" data-catalog-id\\s+name=\"exercises\\[0\\]\\.catalogId\"\\s+"
                        + "value=\"" + BENCH + "\">")
                .contains("data-catalog-field");
        // Dal 26/10 il consiglio sta nel «?» accanto a «Esercizi», con la frase di cosa si tocca: una volta per la pagina.
        assertThat(TemplatePages.element(page, "class=\"plan-exercise-list-title\""))
                .as("il consiglio, una volta per la pagina").contains("Un esercizio scelto dalla lista");
    }

    /** Un «5000 kg» rifiutato rimanda il foglio com'era scritto: anche la scelta dalla lista (TypedSheet). */
    @Test
    @DisplayName("un foglio rifiutato tiene la scelta fatta dalla lista")
    void aRefusedSheetKeepsTheChoice() {
        UUID id = UUID.randomUUID();
        TrainingPlanView saved = GymPages.scheda("Spinta", new PlanExerciseView(id, "Squat", null, List.of(), null));
        PlanSaveForm typed = new PlanSaveForm();
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(id);
        row.setName("Panca piana con bilanciere");
        row.setCatalogId(BENCH);
        typed.setExercises(new ArrayList<>(List.of(row)));

        assertThat(TypedSheet.of(saved, typed).exercises()).singleElement()
                .satisfies(exercise -> assertThat(exercise.catalogId()).isEqualTo(BENCH));
    }

    /**
     * Il catalogo per il browser: ogni esercizio non ritirato, con le chiavi che il server usa per cercare, già
     * normalizzate. Tenuto un giorno dal browser, poi richiesto con l'impronta: un 304 senza corpo.
     */
    @Test
    @DisplayName("il catalogo per il browser: le chiavi del server, un giorno di cache, 304 con la stessa impronta")
    void theBrowserGetsTheServersKeys() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(mock(TrainingPlanExerciseRepository.class)))
                .build();

        MvcResult first = mvc.perform(get("/esercizi/catalogo.json"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andReturn();
        String etag = first.getResponse().getHeader("ETag");
        assertThat(etag).matches("\"[0-9a-f]{16}\"");
        mvc.perform(get("/esercizi/catalogo.json").header("If-None-Match", etag))
                .andExpect(status().isNotModified());

        List<Map<String, Object>> rows = app.myono.TestJson.mapper().readValue(
                first.getResponse().getContentAsString(StandardCharsets.UTF_8), new TypeReference<>() { });
        List<CatalogExercise> offered = CATALOG.all().stream().filter(exercise -> !exercise.retired()).toList();
        assertThat(rows).hasSize(offered.size());
        Map<String, Object> bench = rows.stream().filter(row -> BENCH.equals(row.get("id"))).findFirst().orElseThrow();
        assertThat(bench).containsEntry("it", "Panca piana con bilanciere").containsEntry("en", "Barbell bench press");
        assertThat(bench.get("names")).isEqualTo(CATALOG.namesOf(CATALOG.find(BENCH).orElseThrow()));
        assertThat(bench.get("words")).isEqualTo(CATALOG.wordsOf(CATALOG.find(BENCH).orElseThrow()));
    }

    private static ExerciseCatalogController controller(TrainingPlanExerciseRepository exercises) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(GymPages.ATHLETE, "a@b.c", "A", Role.USER));
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        CatalogLink links = new CatalogLink(CATALOG, mock(AthleteLanguage.class), exercises);
        return new ExerciseCatalogController(CATALOG, app.myono.TestJson.mapper(), links, current, messages);
    }

    /**
     * Luca, 09/10: <i>«se scrivo Pip anche se nel catalogo standard non c'è nessun esercizio deve comparire il nome
     * pescato dal catalogo custom dello user»</i>, e poi <i>«non massimo 3 nomi, tutti quelli che fanno match»</i>. I suoi nomi arrivano con la
     * chiave del server, una volta per esercizio come lo conta il trend, con la riga «Dai tuoi inserimenti», e mai da una cache: sono suoi.
     */
    @Test
    @DisplayName("i nomi suoi per il menu: la chiave del server, una volta sola, mai in cache")
    void theAthletesOwnNamesCome() throws Exception {
        TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
        when(exercises.ownNames(eq(GymPages.ATHLETE), eq(TrainingPlanService.NEW_EXERCISE_NAME), anyInt()))
                .thenReturn(List.of("Pippo", "pippo ", "Pippo-bulgaro", "Pippo bulgaro"));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(exercises)).build();
        MvcResult own = mvc.perform(get("/esercizi/miei.json").locale(Locale.ITALIAN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        Map<String, Object> answer = app.myono.TestJson.mapper().readValue(
                own.getResponse().getContentAsString(StandardCharsets.UTF_8), new TypeReference<>() { });
        assertThat(answer).containsEntry("label", "Dai tuoi inserimenti");
        assertThat(answer.get("names")).as("uno per esercizio come lo conta il trend: il trattino fa un altro storico")
                .isEqualTo(List.of(Map.of("name", "Pippo", "key", "pippo"),
                        Map.of("name", "Pippo-bulgaro", "key", "pippo bulgaro"),
                        Map.of("name", "Pippo bulgaro", "key", "pippo bulgaro")));

        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String module = js.substring(js.indexOf("Il menu a tendina degli esercizi (04/10"));
        assertThat(module).as("dopo il catalogo, tutti i suoi che corrispondono")
                .contains("var OWN = '/esercizi/miei.json';").contains("return fromCatalogue.concat(fromMine);")
                .doesNotContain("MOST_OWN");
    }

    /**
     * Lo script cerca come il server: la stessa normalizzazione, gli stessi punteggi, la stessa soglia. È un fatto
     * del sorgente - le due copie della regola - e si guarda sul sorgente; come cerca davvero lo dicono le catture.
     */
    @Test
    @DisplayName("app.js normalizza e ordina come ExerciseCatalog")
    void theScriptSearchesLikeTheServer() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String module = js.substring(js.indexOf("Il menu a tendina degli esercizi (04/10"));
        assertThat(module)
                .contains(".normalize('NFD').replace(/\\p{M}/gu, '').toLowerCase()")
                .contains(".replace(/[^a-z0-9]+/g, ' ').trim()")
                .contains("best = Math.max(best, 100 + weight)")
                .contains("best = Math.max(best, 50 + weight)")
                .contains("best = Math.max(best, 20 + weight)")
                .contains("score(row.names || [], wanted, words, 2), score(row.words || [], wanted, words, 1)")
                .contains("var FROM = " + ExerciseCatalog.SEARCH_FROM + ";")
                .contains("var ADDRESS = '/esercizi/catalogo.json';");
        assertThat(ExerciseCatalog.normalize("Àlzate  LATERALI-con manubri")).isEqualTo("alzate laterali con manubri");
        assertThat(js).as("la rinumerazione della scheda nuova porta anche l'id")
                .contains("catalog.name = 'exercises[' + exerciseIndex + '].catalogId';");
    }

    /**
     * Un nome scelto dall'elenco col dito arriva intero anche su iPhone (12/10, Luca, nel foglio «Sostituisci per oggi»:
     * <i>«seleziono un esercizio consigliato dopo solo una parte di inserimento del nome [...] appare solo la porzione
     * scritta da me»</i>). Su WebKit il tocco toglie il fuoco al campo prima del click, e l'uscita dal campo chiudeva
     * l'elenco - e azzerava {@code open} - sotto al dito: la scelta non arrivava. Chromium non lo fa (il pointerdown
     * fermato sopprime il mousedown), quindi la prova a runtime è il banco di Playwright che rifà l'ordine di WebKit
     * (DECISIONI 2026-10-12 (5)); qui i due fatti del sorgente che la tengono: l'uscita aspetta il click se il dito è
     * sull'elenco, e la scelta legge l'elenco suo, non {@code open}.
     */
    @Test
    @DisplayName("il dito sull'elenco: l'uscita dal campo aspetta il click, e la scelta non legge open")
    void aTouchOnTheListIsNotLostToTheFieldLeft() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String module = js.substring(js.indexOf("Il menu a tendina degli esercizi (04/10"));
        int click = module.indexOf("list.addEventListener('click'");
        String onClick = module.substring(click, module.indexOf("});", click));
        assertThat(onClick).as("la scelta legge l'elenco toccato").contains("pick(state.field, state.hits[")
                .doesNotContain("open");
        assertThat(module).as("il dito sull'elenco lo segna").contains("state.pressed = true;");
        int out = module.indexOf("document.addEventListener('focusout'");
        String onLeave = module.substring(out, module.indexOf("\n  });", out));
        assertThat(onLeave).as("l'uscita dal campo non chiude l'elenco sotto al dito")
                .contains("if (open && open.field === field && open.pressed) {");
    }
}
