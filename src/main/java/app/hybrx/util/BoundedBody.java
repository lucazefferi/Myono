package app.hybrx.util;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Il corpo di una richiesta letto con un tetto, prima di Jackson: un {@code @RequestBody} leggerebbe tutto quello che
 * arriva. Uno solo per chi ne ha bisogno - il caricamento della salute ({@code HealthRequestFilter}) e il salvataggio della
 * corsa dal vivo ({@code LiveWorkoutController}) -, perche' erano due copie dello stesso controllo (revisione
 * dell'architetto del lotto 1, 10/10).
 */
public final class BoundedBody {

    private BoundedBody() {
    }

    /**
     * Il corpo, o null quando supera {@code max} byte. Prima la lunghezza dichiarata, che costa niente; poi i byte, perche'
     * una richiesta a pezzi non ne dichiara nessuna, e se ne leggono al piu' {@code max + 1}.
     */
    public static byte[] read(HttpServletRequest request, int max) throws IOException {
        if (request.getContentLengthLong() > max) {
            return null;
        }
        byte[] body = request.getInputStream().readNBytes(max + 1);
        return body.length > max ? null : body;
    }
}
