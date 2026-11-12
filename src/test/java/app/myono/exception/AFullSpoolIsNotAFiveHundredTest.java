package app.myono.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.io.IOException;
import java.util.Collection;

import jakarta.servlet.http.Part;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import app.myono.controller.LayoutModels;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Lo spool pieno risponde 413 con la frase delle foto, non 500 (scan S-241).
 *
 * <p>Tomcat appoggia ogni caricamento su {@code /dev/shm}, che in produzione ha 61 MB liberi. Una
 * richiesta che non ci sta - una sola fra 61 e 64 MB, o due grandi nello stesso secondo - fallisce
 * nella lettura delle parti con {@code No space left on device}, e Spring la consegna come
 * {@code MultipartException}: il gestore delle pagine prendeva solo la sottoclasse dei limiti, e il
 * resto cadeva nel generico. Visto su un'istanza locale con lo spool su un tmpfs da 8 MB: 500,
 * {@code ERROR … Unhandled exception while rendering a view} e la traccia intera, foto perse e pagina
 * «Qualcosa è andato storto».
 *
 * <p>Qui la strada di Spring è quella vera: una richiesta {@code multipart} la cui lettura delle parti
 * lancia l'{@code IOException} dello spool pieno, e il risolutore dell'argomento {@code MultipartFile}
 * che la trasforma in {@code MultipartException} come in produzione.
 */
class AFullSpoolIsNotAFiveHundredTest {

    @Controller
    static class Photos {
        @PostMapping("/page/photo")
        @ResponseBody
        String photo(@RequestParam("photo") MultipartFile photo) {
            return "ok";
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Photos())
            .setControllerAdvice(new GlobalMvcExceptionHandler(LayoutModels.anonymous()))
            .build();

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    @BeforeEach
    void listen() {
        logged.start();
        ((Logger) LoggerFactory.getLogger(GlobalMvcExceptionHandler.class)).addAppender(logged);
    }

    @AfterEach
    void stopListening() {
        ((Logger) LoggerFactory.getLogger(GlobalMvcExceptionHandler.class)).detachAppender(logged);
    }

    /** A multipart request whose parts cannot be written where Tomcat puts them. */
    private static MockHttpServletRequest spoolFull(MockHttpServletRequest request) {
        MockHttpServletRequest full = new MockHttpServletRequest(request.getServletContext(), "POST", "/page/photo") {
            @Override
            public Collection<Part> getParts() throws IOException {
                throw new IOException("No space left on device");
            }
        };
        full.setContentType("multipart/form-data; boundary=x");
        return full;
    }

    @Test
    @DisplayName("lo spool pieno: 413 con la pagina delle foto troppo grandi, e nessuna traccia ERROR")
    void aFullSpoolIsTooLarge() throws Exception {
        mvc.perform(post("/page/photo").with(AFullSpoolIsNotAFiveHundredTest::spoolFull))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(view().name("error/413"));

        assertThat(logged.list).noneMatch(event -> event.getLevel() == Level.ERROR);
        assertThat(logged.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .as("chi gestisce legge che lo spool può essere pieno, e la causa per classe")
                .contains("IOException").contains("UPLOAD_TMP_DIR"));
    }

    @Test
    @DisplayName("una richiesta che non è multipart dove serve una foto: 400, non «foto troppo grandi»")
    void aRequestThatIsNotMultipartIsABadRequest() throws Exception {
        mvc.perform(post("/page/photo")).andExpect(status().isBadRequest());

        assertThat(logged.list).noneMatch(event -> event.getLevel() == Level.ERROR);
    }
}
