package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.model.Activity;

/**
 * Da dove arriva un allenamento ha un nome, in tutte e due le lingue.
 *
 * <p>Sulla carta dell'ultima sessione la targhetta diceva
 * <b>{@code ??SOURCE.HEALTH_CONNECT_IT??}</b>, larga il doppio del titolo e sopra al titolo. Le
 * attività che arrivano dal telefono portano {@code HEALTH_CONNECT} o {@code HEALTHKIT} come
 * sorgente, e nessuna delle due aveva una riga nei pacchetti: <b>la chiave è costruita a runtime
 * dal dato</b> ({@code #{'source.' + source}}), quindi nessun controllo che legga i template può
 * accorgersene — e {@code UnusedMessageKeyTest}, che guarda l'altra direzione, nemmeno.
 *
 * <p>Quindi le sorgenti se le fa dire dal codice, non da un elenco scritto qui: le costanti di
 * {@link Activity}, i due provider del telefono presi dal <i>pattern</i> che li valida sul DTO, e
 * quella di Strava. Aggiungere un provider senza la sua riga manda rossa questa prova invece di
 * mandare a schermo un punto interrogativo.
 */
class EverySourceHasANameTest {

    private static final Path[] BUNDLES = {
        Path.of("src/main/resources/messages.properties"),
        Path.of("src/main/resources/messages_it.properties"),
    };

    /** Ogni valore che la colonna {@code activities.source} può contenere, chiesto al codice. */
    private static List<String> everySource() throws Exception {
        List<String> sources = new ArrayList<>();

        // Le costanti dichiarate: FIT_UPLOAD, IN_APP, MANUAL.
        for (var field : Activity.class.getDeclaredFields()) {
            if (field.getName().startsWith("SOURCE_") && field.getType() == String.class) {
                field.setAccessible(true);
                sources.add((String) field.get(null));
            }
        }

        // I due provider del telefono, letti dal pattern che li valida: è l'unico posto che decide
        // quali sono, e una terza piattaforma passa di lì prima che da qualunque altra parte.
        //
        // Dal CAMPO e non dal componente del record: `@Pattern` non dichiara
        // `ElementType.RECORD_COMPONENT` fra i propri bersagli, quindi a runtime sta sul campo
        // (e sull'accessore) e `getRecordComponents()` non la vede. Costava un `isNotNull` rosso su
        // un'annotazione che c'è.
        var pattern = HealthWorkoutUpload.class.getDeclaredField("provider")
                .getAnnotation(jakarta.validation.constraints.Pattern.class);
        assertThat(pattern).as("il provider e' validato contro un elenco chiuso").isNotNull();
        sources.addAll(List.of(pattern.regexp().split("\\|")));

        // E Strava, che la sua la tiene per sé.
        var strava = Class.forName("app.hybrx.service.strava.StravaSyncService")
                .getDeclaredField("SOURCE");
        strava.setAccessible(true);
        sources.add((String) strava.get(null));

        return sources;
    }

    @Test
    @DisplayName("ogni sorgente di un allenamento ha una targhetta, in tutte e due le lingue")
    void everySourceIsNamed() throws Exception {
        List<String> sources = everySource();
        assertThat(sources)
                .as("le sorgenti trovate")
                .contains("STRAVA", "HEALTH_CONNECT", "HEALTHKIT", "FIT_UPLOAD");

        for (Path bundle : BUNDLES) {
            String testo = Files.readString(bundle, StandardCharsets.UTF_8);
            for (String source : sources) {
                String key = "source." + source.toLowerCase(Locale.ROOT);
                assertThat(testo)
                        .as("%s: manca %s, e a schermo si legge ??%s_%s??",
                                bundle.getFileName(), key, key.toUpperCase(Locale.ROOT),
                                bundle.getFileName().toString().contains("_it") ? "IT" : "EN")
                        .contains(key + "=");
            }
        }
    }

    /**
     * La targhetta è corta, perché sta accanto al titolo e non sotto.
     *
     * <p>Quella mancante era lunga ventotto caratteri e finiva sopra alla parola «Corsa». Un nome
     * di provider vero ne ha quattordici; venti è il tetto che tiene la riga.
     */
    @Test
    @DisplayName("nessuna targhetta e' lunga quanto una frase")
    void theLabelsAreShort() throws IOException {
        for (Path bundle : BUNDLES) {
            for (String line : Files.readAllLines(bundle, StandardCharsets.UTF_8)) {
                if (line.startsWith("source.")) {
                    String value = line.substring(line.indexOf('=') + 1);
                    assertThat(value.length())
                            .as("%s: «%s» sta accanto al titolo, non al posto suo",
                                    bundle.getFileName(), value)
                            .isLessThanOrEqualTo(20);
                }
            }
        }
    }
}
