package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import app.myono.CountedStatements;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Un cookie «Mantieni l'accesso» inventato non costa al database niente sui file statici, e niente su una pagina se non
 * ha la forma dei nostri (14/11).
 *
 * <p>La catena della sicurezza gira su ogni richiesta, fogli di stile compresi, e chi non aveva una sessione ma mandava
 * il cookie andava al database a ogni richiesta: due letture della serie (la nostra in
 * {@link GracefulRememberMeServices} e quella di Spring) per un {@code /css/app.css}. In un ciclo, da uno sconosciuto,
 * su un pool di dieci connessioni. Qui con la catena vera (MockMvc con i filtri di Spring) e le istruzioni contate al
 * driver ({@link CountedStatements}): zero sullo statico, con le intestazioni di sicurezza ancora al loro posto; zero su
 * una pagina con un cookie che non è Base64 di sedici byte; una sola con una serie ben fatta che non c'è.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CountedStatements.class)
@RequiresDocker
class AForgedRememberedDeviceCostsNoQueryIT extends DatabaseIntegrationTestBase {

    @Autowired
    private MockMvc mvc;

    /** Il cookie come lo scrive Spring: Base64 di {@code serie:token}, ognuno codificato per l'indirizzo. */
    private static Cookie remembered(String series, String token) {
        String raw = java.net.URLEncoder.encode(series, StandardCharsets.UTF_8) + ":"
                + java.net.URLEncoder.encode(token, StandardCharsets.UTF_8);
        return new Cookie(GracefulRememberMeServices.COOKIE,
                Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
    }

    private static String sixteenBytes(char fill) {
        return Base64.getEncoder().encodeToString(String.valueOf(fill).repeat(16).getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("un cookie inventato su un foglio di stile: nessuna istruzione al database, e le intestazioni restano")
    void aStaticFileDoesNotAskTheDatabase() throws Exception {
        Cookie forged = remembered(sixteenBytes('s'), sixteenBytes('t'));
        mvc.perform(get("/css/app.css").cookie(forged)).andExpect(status().isOk());

        CountedStatements.startOnThisThread();
        mvc.perform(get("/css/app.css").cookie(forged))
                .andExpect(status().isOk())
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
        assertThat(CountedStatements.STATEMENTS.get()).as("istruzioni per un foglio di stile con un cookie inventato")
                .isZero();
    }

    @Test
    @DisplayName("un cookie che non ha la forma dei nostri, su una pagina: rifiutato senza chiedere al database")
    void aCookieOfAnotherShapeIsRefusedWithoutAQuery() throws Exception {
        for (Cookie forged : new Cookie[] {
                remembered("serie", "valore"),
                remembered(sixteenBytes('s') + "AAAA", sixteenBytes('t')),
                new Cookie(GracefulRememberMeServices.COOKIE, "non-base64-!!"),
                remembered("x".repeat(3000), "y")}) {
            CountedStatements.startOnThisThread();
            mvc.perform(get("/dashboard").cookie(forged)).andExpect(status().is3xxRedirection());
            assertThat(CountedStatements.STATEMENTS.get()).as("istruzioni per " + forged.getValue().length()
                    + " caratteri di cookie inventato").isZero();
        }
    }

    @Test
    @DisplayName("una serie ben fatta che non c'è: una lettura sola, non due")
    void aWellFormedSeriesThatIsNotThereIsReadOnce() throws Exception {
        CountedStatements.startOnThisThread();
        mvc.perform(get("/dashboard").cookie(remembered(sixteenBytes('q'), sixteenBytes('r'))))
                .andExpect(status().is3xxRedirection());
        assertThat(CountedStatements.STATEMENTS.get()).isEqualTo(1);
    }
}
