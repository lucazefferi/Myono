package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Scan S-094: quello che Dependabot non vede non lo propone, e niente lo dice.
 *
 * <p>I pin di sicurezza del {@code pom.xml} erano proprietà lette solo dal BOM del genitore: nessuna
 * dipendenza del progetto le usava, quindi Tomcat 10.1.60 era uscita senza una pull request. Le due
 * librerie in {@code static/vendor} non avevano un manifesto, né una riga che dicesse da dove
 * venivano. Tre fatti sui file, e leggere i file è il modo giusto di guardarli.
 */
class DependabotSeesEveryPinTest {

    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    @Test
    @DisplayName("ogni pin di sicurezza del pom è usato dal nostro dependencyManagement")
    void everySecurityPinIsNamedWhereDependabotLooks() throws IOException {
        String pom = Files.readString(Path.of("pom.xml"), StandardCharsets.UTF_8);
        // The block of pins starts at its own comment, which says why they are pinned. Empty since Boot 4.1.2 (13/11),
        // when the last one, Jackson 2, became the parent's own value: the rule stays for the next fix the parent
        // does not carry yet.
        int block = pom.indexOf("SECURITY PINS");
        assertThat(block).as("il blocco dei pin di sicurezza, anche vuoto, sta nelle proprietà").isPositive();
        String pins = COMMENT.matcher(pom.substring(block, pom.indexOf("</properties>"))).replaceAll("");
        List<String> names = Pattern.compile("<([\\w.-]+\\.version)>").matcher(pins).results()
                .map(match -> match.group(1)).toList();
        String managed = COMMENT.matcher(pom.substring(pom.indexOf("<dependencyManagement>"),
                pom.indexOf("</dependencyManagement>"))).replaceAll("");

        assertThat(names).allSatisfy(name -> assertThat(managed)
                .as("%s è letto solo dal genitore: Dependabot non lo aggiornerà mai", name)
                .contains("<version>${" + name + "}</version>"));
    }

    @Test
    @DisplayName("ogni file in static/vendor è la versione e l'impronta che il manifesto dice")
    void theVendoredFilesAreWhatTheManifestNames() throws IOException, NoSuchAlgorithmException {
        JsonNode manifest = app.myono.TestJson.mapper().readTree(Path.of("tools/vendor/package.json").toFile());
        List<String> onDisk;
        try (var files = Files.list(Path.of("src/main/resources/static/vendor"))) {
            onDisk = files.map(Path::toString).sorted().toList();
        }

        List<String> named = manifest.get("vendored").properties().stream()
                .map(entry -> Path.of(entry.getValue().get("file").asString("")).toString())
                .sorted().toList();
        assertThat(named).as("un file in static/vendor che il manifesto non nomina").isEqualTo(onDisk);

        for (Map.Entry<String, JsonNode> entry : manifest.get("vendored").properties()) {
            String library = entry.getKey();
            String version = manifest.get("dependencies").get(library).asString("");
            byte[] file = Files.readAllBytes(Path.of(entry.getValue().get("file").asString("")));

            // A version Dependabot raised is red here until the file itself is replaced.
            Matcher written = Pattern.compile("(?<![\\d.])" + Pattern.quote(version) + "(?![\\d.])")
                    .matcher(new String(file, StandardCharsets.UTF_8));
            assertThat(written.find())
                    .as("%s: il manifesto dice %s, il file è un'altra versione", library, version)
                    .isTrue();
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file)))
                    .as("%s: il file non è quello registrato nel manifesto", library)
                    .isEqualTo(entry.getValue().get("sha256").asString(""));
        }
    }

    @Test
    @DisplayName("Dependabot guarda il manifesto delle librerie e il Gradle del plugin nativo")
    @SuppressWarnings("unchecked")
    void dependabotWatchesWhatNothingElseCovers() throws IOException {
        Map<String, Object> config = new Yaml().load(
                Files.readString(Path.of(".github/dependabot.yml"), StandardCharsets.UTF_8));
        List<String> watched = ((List<Map<String, Object>>) config.get("updates")).stream()
                .map(update -> update.get("package-ecosystem") + " " + update.get("directory"))
                .toList();

        assertThat(watched).contains("maven /", "npm /mobile", "npm /tools/vendor",
                "gradle /mobile/health-plugin/android");
    }
}
