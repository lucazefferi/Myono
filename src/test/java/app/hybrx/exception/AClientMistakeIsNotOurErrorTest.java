package app.hybrx.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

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
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Api(), new Page())
            .setControllerAdvice(new GlobalApiExceptionHandler(), new GlobalMvcExceptionHandler(app.hybrx.controller.LayoutModels.anonymous()))
            .build();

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
}
