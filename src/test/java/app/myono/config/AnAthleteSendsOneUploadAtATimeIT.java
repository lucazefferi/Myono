package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Le pagine del cancello dei caricamenti, su un Tomcat vero e con un atleta entrato davvero (14/11).
 *
 * <p>{@link UploadGate} rifiuta prima che il corpo sia letto, e la pagina che lo dice si disegna con un forward di una
 * richiesta che non è più un multipart: un forward MockMvc non lo esegue, quindi qui il contenitore vero, con una
 * connessione a mano. L'atleta entra dal modulo di accesso; un suo primo caricamento resta a metà (le intestazioni e un
 * pezzo del corpo), e un secondo, nello stesso momento, prende il 503 con {@code Retry-After} e la frase di casa. Uno più
 * grande dello spool intero prende la pagina delle foto troppo grandi, senza che un byte sia letto.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RequiresDocker
class AnAthleteSendsOneUploadAtATimeIT extends DatabaseIntegrationTestBase {

    private static final String BOUNDARY = "----confine";
    private static final String PASSWORD = "una-password-di-prova-lunga";

    @Autowired
    private ServletWebServerApplicationContext context;
    @Autowired
    private JdbcTemplate jdbc;

    private record Answer(String head, String body) {
        /** Lo stato, o -1 quando la risposta non è arrivata (il server sta ancora leggendo il corpo). */
        int status() {
            return head.length() < 12 ? -1 : Integer.parseInt(head.substring(9, 12));
        }

        String header(String name) {
            Matcher found = Pattern.compile("(?im)^" + Pattern.quote(name) + ":\\s*(.*?)\\s*$").matcher(head);
            return found.find() ? found.group(1) : null;
        }
    }

    @Test
    @DisplayName("un secondo caricamento dello stesso atleta: 503 con la frase; uno più grande dello spool: 413")
    void theSecondWaitsAndTheHugeOneIsTooLarge() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "un-caricamento");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?",
                "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD), athlete);
        String session = signIn(email);

        try (Socket first = open()) {
            // Il primo caricamento: passa il cancello e resta lì, a metà del corpo.
            send(first, uploadHead("/nutrition", 1024 * 1024, session));
            first.getOutputStream().write(new byte[1024]);
            first.getOutputStream().flush();
            Thread.sleep(500);

            Answer second;
            try (Socket socket = open()) {
                send(socket, uploadHead("/nutrition", 1024 * 1024, session));
                second = read(socket);
            }
            assertThat(second.status()).as("il secondo caricamento dello stesso atleta").isEqualTo(503);
            assertThat(second.header("Retry-After")).isEqualTo(String.valueOf(UploadGate.RETRY_AFTER_SECONDS));
            assertThat(second.body()).as("la pagina di casa, disegnata intera")
                    .containsAnyOf("Troppe richieste in questo momento", "Too many requests right now")
                    .contains("</html>");

            Answer huge;
            try (Socket socket = open()) {
                send(socket, uploadHead("/nutrition", UploadGate.SPOOL_BUDGET_KB * 1024L + 1, session));
                huge = read(socket);
            }
            assertThat(huge.status()).isEqualTo(413);
            assertThat(huge.body()).containsAnyOf("Foto troppo grandi", "Photos too large").contains("</html>");
        }
    }

    /** Entra dal modulo vero: la pagina con il gettone, poi il modulo. Il cookie della sessione dopo l'accesso. */
    private String signIn(String email) throws IOException {
        Answer page;
        try (Socket socket = open()) {
            send(socket, "GET /login HTTP/1.1\r\nHost: localhost\r\nAccept-Language: it\r\nConnection: close\r\n\r\n");
            page = read(socket);
        }
        // Chi non è entrato non ha una sessione: il gettone sta nel cookie __Host-XSRF, e torna con il modulo.
        String cookie = cookieNamed(page, "__Host-XSRF");
        Matcher token = Pattern.compile("name=\"_csrf\"\\s+(?:value|content)=\"([^\"]+)\"").matcher(page.body());
        assertThat(token.find()).as("il gettone del modulo di accesso").isTrue();
        String form = "username=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(PASSWORD, StandardCharsets.UTF_8)
                + "&_csrf=" + URLEncoder.encode(token.group(1), StandardCharsets.UTF_8);
        Answer signedIn;
        try (Socket socket = open()) {
            send(socket, "POST /login HTTP/1.1\r\nHost: localhost\r\nCookie: " + cookie + "\r\n"
                    + "Content-Type: application/x-www-form-urlencoded\r\n"
                    + "Content-Length: " + form.getBytes(StandardCharsets.UTF_8).length + "\r\n"
                    + "Connection: close\r\n\r\n" + form);
            signedIn = read(socket);
        }
        assertThat(signedIn.status()).as("l'accesso").isEqualTo(302);
        assertThat(signedIn.header("Location")).doesNotContain("error");
        return sessionCookie(signedIn);
    }

    private static String sessionCookie(Answer answer) {
        return cookieNamed(answer, "JSESSIONID");
    }

    /** Il cookie {@code name=valore} che la risposta scrive, per rimandarlo nella richiesta dopo. */
    private static String cookieNamed(Answer answer, String name) {
        Matcher cookie = Pattern.compile("(?im)^Set-Cookie:\\s*(" + Pattern.quote(name) + "=[^;\\s]+)")
                .matcher(answer.head());
        assertThat(cookie.find()).as("il cookie " + name).isTrue();
        return cookie.group(1);
    }

    private static String uploadHead(String path, long length, String session) {
        return "POST " + path + " HTTP/1.1\r\nHost: localhost\r\nCookie: " + session + "\r\n"
                + "Accept-Language: it\r\n"
                + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                + "Content-Length: " + length + "\r\n\r\n"
                + "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"pasto.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n";
    }

    private Socket open() throws IOException {
        Socket socket = new Socket("localhost", context.getWebServer().getPort());
        socket.setSoTimeout(10_000);
        return socket;
    }

    private static void send(Socket socket, String text) throws IOException {
        OutputStream out = socket.getOutputStream();
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /**
     * La risposta, fino alla fine della pagina o della connessione: il server la scrive tutta prima di scartare il resto
     * del corpo, che qui non arriva mai.
     */
    private static Answer read(Socket socket) throws IOException {
        InputStream in = socket.getInputStream();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        try {
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                all.write(buffer, 0, n);
                String text = all.toString(StandardCharsets.UTF_8);
                int split = text.indexOf("\r\n\r\n");
                if (split >= 0 && (text.indexOf("</html>", split) >= 0 || endsWithoutABody(text.substring(0, split)))) {
                    break;
                }
            }
        } catch (SocketTimeoutException | java.net.SocketException stopped) {
            // la connessione chiusa o ferma: si legge quello che è arrivato
        }
        String text = all.toString(StandardCharsets.UTF_8);
        int split = text.indexOf("\r\n\r\n");
        return split < 0 ? new Answer(text, "") : new Answer(text.substring(0, split), text.substring(split + 4));
    }

    private static boolean endsWithoutABody(String head) {
        return head.matches("(?is).*\\bContent-Length:\\s*0\\b.*") || head.startsWith("HTTP/1.1 302");
    }
}
