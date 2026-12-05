package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ActivitySummary;
import app.myono.dto.WatchCard;
import app.myono.model.DeviceBrand;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La marca di un allenamento del telefono (05/12, Luca: «Etichetta myono+salute o myono+garmin, myono+suunto ecc») è un
 * elenco chiuso scritto in cinque posti: l'enum e la sua espressione sul corpo, il CHECK di V274, lo script della pagina e i
 * due plugin. Una marca aggiunta in uno solo è una marca che il telefono manda e il server rifiuta - un lotto intero di
 * allenamenti in 400 - o una che nessun telefono manda mai. Le chiavi si leggono dai file (un fatto del sorgente), e la
 * targhetta che ne viene si chiede ai due record e ai due pacchetti dei messaggi.
 */
class TheBrandsAreOneListTest {

    private static final List<String> IDS = Arrays.stream(DeviceBrand.values()).map(DeviceBrand::id).toList();

    @Test
    @DisplayName("l'espressione del corpo, il CHECK, lo script e i due plugin dicono le stesse marche")
    void everyPlaceSaysTheSameBrands() throws IOException {
        assertThat(DeviceBrand.PATTERN.split("\\|")).containsExactlyElementsOf(IDS);
        assertThat(quoted(between(read("src/main/resources/db/migration/V274__the_brand_of_a_phone_workout.sql"),
                "CHECK (device_brand IN (", ")"))).containsExactlyElementsOf(IDS);
        assertThat(quoted(between(read("src/main/resources/static/js/health-sync.js"), "var BRANDS = [", "]")))
                .containsExactlyElementsOf(IDS);
        // Sul telefono l'Apple Watch si riconosce dal prodotto, non dal nome dell'app; su Android non c'è.
        List<String> byName = IDS.stream().filter(id -> !id.equals("apple_watch")).toList();
        String swift = read("mobile/health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift");
        assertThat(quoted(between(swift, "brandMarks: [String] = [", "]"))).containsExactlyElementsOf(byName);
        assertThat(swift).contains("return \"apple_watch\"");
        assertThat(quoted(between(read("mobile/health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt"),
                "BRAND_MARKS = listOf(", ")"))).containsExactlyElementsOf(byName);
    }

    @Test
    @DisplayName("la targhetta: «Myono+Garmin», «Myono+Salute», «Garmin», e il resto come prima")
    void theLabelSaysTheBrand() throws IOException {
        assertThat(summary("IN_APP", "HEALTHKIT", "garmin").sourceKey()).isEqualTo("source.myono.garmin");
        assertThat(summary("IN_APP", "HEALTHKIT", null).sourceKey()).isEqualTo("source.myono.healthkit");
        assertThat(summary("IN_APP", "HEALTH_CONNECT", null).sourceKey()).isEqualTo("source.myono.health_connect");
        assertThat(summary("HEALTHKIT", "HEALTHKIT", "suunto").sourceKey()).isEqualTo("source.brand.suunto");
        assertThat(summary("HEALTHKIT", "HEALTHKIT", null).sourceKey()).isEqualTo("source.healthkit");
        assertThat(summary("IN_APP", null, null).sourceKey()).isEqualTo("source.in_app");
        assertThat(summary("FIT_UPLOAD", null, null).sourceKey()).isEqualTo("source.fit_upload");
        // Una marca che non è nell'elenco non diventa una chiave che il pacchetto non ha.
        assertThat(summary("IN_APP", "HEALTHKIT", "nike").sourceKey()).isEqualTo("source.myono.healthkit");

        assertThat(new WatchCard(null, "HEALTH_CONNECT", null, 0, 0, 0, List.of(), "garmin").sourceKey())
                .isEqualTo("source.brand.garmin");
        assertThat(new WatchCard(null, "HEALTH_CONNECT", null, 0, 0, 0, List.of()).sourceKey())
                .isEqualTo("source.health_connect");

        for (String bundle : List.of("src/main/resources/messages.properties",
                "src/main/resources/messages_it.properties")) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(Path.of(bundle))) {
                messages.load(in);
            }
            for (String id : IDS) {
                assertThat(messages.getProperty("source.brand." + id)).as(bundle + " " + id).isNotBlank();
                assertThat(messages.getProperty("source.myono." + id)).as(bundle + " " + id).startsWith("Myono+");
            }
            assertThat(messages.getProperty("source.myono.healthkit")).startsWith("Myono+");
            assertThat(messages.getProperty("source.myono.health_connect")).isEqualTo("Myono+Health Connect");
        }
        Properties italian = new Properties();
        try (var in = Files.newBufferedReader(Path.of("src/main/resources/messages_it.properties"))) {
            italian.load(in);
        }
        assertThat(italian.getProperty("source.myono.healthkit")).isEqualTo("Myono+Salute");
        assertThat(italian.getProperty("source.myono.garmin")).isEqualTo("Myono+Garmin");
    }

    private static ActivitySummary summary(String source, String phone, String brand) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-12-05T17:00:00Z"), "RUNNING", null, 3600, null,
                null, null, null, null, null, null, null, source, null, null, null, null, null, phone, brand);
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path)).replace("\r\n", "\n");
    }

    private static String between(String text, String from, String to) {
        int start = text.indexOf(from);
        assertThat(start).as("«" + from + "»").isNotNegative();
        int end = text.indexOf(to, start + from.length());
        return text.substring(start + from.length(), end);
    }

    private static List<String> quoted(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = Pattern.compile("['\"]([a-z_]+)['\"]").matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        return found;
    }
}
