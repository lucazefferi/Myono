package app.hybrx.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.PlanSaveForm;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Scan S-016: una richiesta malformata è un errore di chi la manda, non nostro.
 *
 * <p>I due gestori globali prendevano {@code Exception}: JSON illeggibile, {@code Content-Type}
 * sbagliato, un parametro obbligatorio mancante diventavano un 500 con una traccia ERROR nei log -
 * anche sul webhook pubblico di Strava. Chiunque poteva riempire i log e alzare il tasso di 5xx, che
 * è il numero che si guarda per sapere se l'applicazione sta bene. Provato attraverso la catena vera
 * di Spring MVC, con i gestori veri: il difetto era nel modo in cui Spring li sceglie, non in un
 * metodo.
 *
 * <p><b>Scan S-110.</b> Il binding di un modulo ({@code @ModelAttribute} senza {@code BindingResult})
 * era rimasto fuori: un numero illeggibile in un campo tipato - {@code kcal=abc} sui bersagli della
 * nutrizione - era ancora un 500 con la traccia.
 *
 * <p><b>Scan S-258.</b> E ne restavano due forme: un indice di lista oltre 255 in un modulo con le
 * liste ({@code goals[300].goal} sugli obiettivi e nel benvenuto, {@code exercises[300].name} e
 * {@code exercises[0].sets[5000].reps} sulle schede: il tetto con cui il binder di Spring fa crescere
 * una lista, che lancia {@code InvalidPropertyException} fuori dal {@code BindingResult}), e un id che
 * non è un UUID sull'API della telemetria. Sette richieste, sette 500 con la traccia ERROR. Qui con i
 * moduli veri, e senza nessuna riga ERROR nel registro.
 *
 * <p><b>E un rifiuto con il suo stato</b> (25/10): {@code ResponseStatusException} da una pagina - una lettura che non
 * c'è in «I tuoi consensi» o nell'andamento del telefono, la spesa del modello per chi non è amministratore - finiva nel
 * gestore di {@code Exception}: 500 con la traccia ERROR, dove il controller voleva dire 404 o 400.
 */
class AClientMistakeIsNotOurErrorTest {

    record Payload(String name) {
    }

    @RestController
    static class Api {
        @PostMapping("/api/test")
        String take(@RequestBody Payload payload) {
            return "ok";
        }

        /** Like {@code GET /api/activities/{id}/telemetry}. */
        @GetMapping("/api/things/{id}")
        String thing(@PathVariable UUID id) {
            return "ok";
        }
    }

    /** A form with a typed field, like the nutrition targets. */
    public static class Form {
        private Integer kcal;

        public Integer getKcal() {
            return kcal;
        }

        public void setKcal(Integer kcal) {
            this.kcal = kcal;
        }
    }

    @Controller
    static class Page {
        @PostMapping("/page/test")
        @ResponseBody
        String take(@RequestParam String required) {
            return "ok";
        }

        @PostMapping("/page/form")
        @ResponseBody
        String form(@ModelAttribute Form form) {
            return "ok";
        }

        /** The goals page and the two welcome steps bind this one, with a {@code BindingResult} after it. */
        @PostMapping("/page/goals")
        @ResponseBody
        String goals(@ModelAttribute("form") GoalsForm form, BindingResult binding) {
            return "ok";
        }

        /**
         * Like «I tuoi consensi» ({@code POST /consensi/{lettura}}), the phone's history ({@code /salute/{lettura}}) and the
         * model's spend for whoever is not an admin: a page that refuses with the status it means.
         */
        @PostMapping("/page/status/{code}")
        @ResponseBody
        String refuse(@PathVariable int code) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatusCode.valueOf(code));
        }

        /** The plan builder: {@code /plans/new} and {@code /plans/{id}/save}. */
        @PostMapping("/page/plan")
        @ResponseBody
        String plan(@ModelAttribute PlanSaveForm form) {
            return "ok";
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Api(), new Page())
            .setControllerAdvice(new GlobalApiExceptionHandler(), new GlobalMvcExceptionHandler(app.hybrx.controller.LayoutModels.anonymous()))
            .build();

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    @BeforeEach
    void listen() {
        logged.start();
        loggerOf(GlobalMvcExceptionHandler.class).addAppender(logged);
        loggerOf(GlobalApiExceptionHandler.class).addAppender(logged);
    }

    @AfterEach
    void stopListening() {
        loggerOf(GlobalMvcExceptionHandler.class).detachAppender(logged);
        loggerOf(GlobalApiExceptionHandler.class).detachAppender(logged);
    }

    private static Logger loggerOf(Class<?> type) {
        return (Logger) LoggerFactory.getLogger(type);
    }

    @Test
    @DisplayName("JSON illeggibile: 400")
    void unreadableJsonIsABadRequest() throws Exception {
        mvc.perform(post("/api/test").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("un Content-Type che l'endpoint non legge: 415")
    void theWrongContentTypeIsUnsupported() throws Exception {
        mvc.perform(post("/api/test").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("un parametro obbligatorio mancante su una pagina: 400")
    void aMissingParameterIsABadRequest() throws Exception {
        mvc.perform(post("/page/test")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("un numero illeggibile in un modulo: 400, non 500")
    void anUnreadableNumberInAFormIsABadRequest() throws Exception {
        mvc.perform(post("/page/form").param("kcal", "abc")).andExpect(status().isBadRequest());
        mvc.perform(post("/page/form").param("kcal", "2000.5")).andExpect(status().isBadRequest());
        mvc.perform(post("/page/form").param("kcal", "2000")).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{1}: 400")
    @CsvSource({
            "/page/goals, goals[300].goal, MARATHON",
            "/page/goals, disciplines[300].sport, RUNNING",
            "/page/plan, exercises[300].name, Panca",
            "/page/plan, exercises[0].sets[5000].reps, 8"})
    @DisplayName("un indice di lista oltre il tetto del binder: 400, e nessuna traccia ERROR")
    void anIndexPastTheBindersCeilingIsABadRequest(String path, String field, String value) throws Exception {
        mvc.perform(post(path).param(field, value)).andExpect(status().isBadRequest());
        assertThat(logged.list).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("un indice sotto il tetto passa ancora")
    void anIndexUnderTheCeilingStillBinds() throws Exception {
        mvc.perform(post("/page/plan").param("exercises[3].sets[2].reps", "8")).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"404", "400"})
    @DisplayName("una pagina che rifiuta con il suo stato: quello stato, la pagina «non trovato», e nessuna traccia ERROR")
    void aPageRefusalKeepsItsStatus(int code) throws Exception {
        mvc.perform(post("/page/status/" + code)).andExpect(status().is(code));
        assertThat(logged.list).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("un rifiuto 5xx resta un guasto nostro: il suo stato, e la riga ERROR")
    void aServerRefusalIsStillOurs() throws Exception {
        mvc.perform(post("/page/status/503")).andExpect(status().isServiceUnavailable());
        assertThat(logged.list).anyMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("un id che non è un UUID sull'API: 400 in JSON, e nessuna traccia ERROR")
    void anIdThatIsNotAUuidOnTheApiIsABadRequest() throws Exception {
        mvc.perform(get("/api/things/zzz")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/things/" + UUID.randomUUID())).andExpect(status().isOk());
        assertThat(logged.list).noneMatch(event -> event.getLevel() == Level.ERROR);
    }
}
