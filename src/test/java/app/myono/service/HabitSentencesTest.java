package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.model.SorenessArea;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;

/**
 * Le frasi delle abitudini le scrive Java, in tutte e due le lingue, senza una cifra.
 *
 * <p>Deciso il 03/10 (Luca: <i>«le note devono diventare delle abitudini che il coach ha capito da
 * te, una derivata calcolata dai dati strutturati»</i>). Due cose da tenere ferme: ogni chiave di
 * frase che una {@code *Evidence} può produrre ha il suo testo in {@code messages.properties} e in
 * {@code messages_it.properties}, altrimenti la notte scrive la chiave al posto della frase; e
 * nessuna frase ha dentro un numero, perché letta fra un mese una cifra è una fotografia che mente
 * (era la regola di {@code NightlyJobs.isDurable}, che guardava la frase del modello: ora la frase è
 * nostra e la regola sta sul testo).
 */
class HabitSentencesTest {

    private static final Path MESSAGES = Path.of("src/main/resources");

    private static HabitSentences sentences() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + MESSAGES.resolve("messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return new HabitSentences(source);
    }

    @Test
    @DisplayName("un fatto con la disciplina la scrive per esteso, nella lingua dell'atleta")
    void theSubjectIsWrittenOut() {
        HabitFact fact = HabitFact.about("adherence.running.all", "habit.adherence.all", SportType.RUNNING);

        assertThat(sentences().of(fact, SupportedLanguage.ITALIAN))
                .isEqualTo("Tendi a fare tutte le sedute di corsa che metti in agenda.");
        assertThat(sentences().of(fact, SupportedLanguage.ENGLISH))
                .isEqualTo("You tend to do every running session you put on the calendar.");
    }

    @Test
    @DisplayName("una zona del corpo entra in minuscolo, dalla sua chiave del check-up")
    void theAreaComesFromTheCheckUpKey() {
        HabitFact fact = HabitFact.about("checkin.sore.calves", "habit.checkin.sore", SorenessArea.CALVES);

        assertThat(sentences().of(fact, SupportedLanguage.ITALIAN)).contains("polpacci");
        assertThat(sentences().of(fact, SupportedLanguage.ENGLISH)).contains("calves");
    }

    /**
     * I numeri che reggono il fatto, nella lingua dell'atleta, con il soggetto per ultimo (Luca, 03/10:
     * «cosi' il modello e l'atleta vedono quanto e' forte e quanto e' fresco»); un fatto senza numeri
     * non ne ha.
     */
    @Test
    @DisplayName("il dettaglio porta i numeri e il soggetto, nella lingua dell'atleta; senza numeri e' null")
    void theDetailCarriesTheNumbers() {
        HabitFact fact = HabitFact.about("adherence.strength.missed", "habit.adherence.missed", SportType.STRENGTH)
                .withDetail("habit.detail.adherence.missed", 7, 12, 4);

        assertThat(sentences().detailOf(fact, SupportedLanguage.ITALIAN))
                .isEqualTo("7 sedute di palestra saltate su 12 in agenda, ultime 4 settimane");
        assertThat(sentences().detailOf(fact, SupportedLanguage.ENGLISH))
                .isEqualTo("7 gym sessions skipped out of 12 booked, last 4 weeks");
        assertThat(sentences().detailOf(HabitFact.of("weight.falling", "habit.weight.falling"), SupportedLanguage.ITALIAN))
                .isNull();
    }

    @Test
    @DisplayName("lo stesso fatto da' la stessa frase, una notte dopo l'altra")
    void theSameFactGivesTheSameSentence() {
        HabitFact fact = HabitFact.of("weight.falling", "habit.weight.falling");
        assertThat(sentences().of(fact, SupportedLanguage.ITALIAN))
                .isEqualTo(sentences().of(fact, SupportedLanguage.ITALIAN));
    }

    /**
     * Ogni chiave {@code habit.*} esiste in tutte e due le lingue, e nessuna frase ha una cifra. Le
     * chiavi si leggono dai file e non da un elenco qui, così una frase aggiunta in una lingua sola
     * diventa rossa senza che nessuno debba aggiornare la prova.
     */
    @Test
    @DisplayName("ogni frase esiste in tutte e due le lingue e non contiene cifre")
    void everySentenceExistsTwiceAndHasNoFigure() throws IOException {
        Properties english = load("messages.properties");
        Properties italian = load("messages_it.properties");
        List<String> keys = english.stringPropertyNames().stream()
                .filter(key -> key.startsWith("habit.")).sorted().toList();

        assertThat(keys).as("le frasi delle abitudini esistono").isNotEmpty();
        for (String key : keys) {
            assertThat(italian.getProperty(key)).as("manca in italiano: " + key).isNotBlank();
            // {0} e' il soggetto, non una cifra: si toglie prima di cercare i numeri.
            assertThat(english.getProperty(key).replaceAll("\\{\\d\\}", ""))
                    .as("una cifra in " + key).doesNotMatch(".*\\d.*");
            assertThat(italian.getProperty(key).replaceAll("\\{\\d\\}", ""))
                    .as("una cifra in " + key).doesNotMatch(".*\\d.*");
        }
        assertThat(italian.stringPropertyNames().stream().filter(key -> key.startsWith("habit.")).toList())
                .as("niente frasi solo in italiano").containsExactlyInAnyOrderElementsOf(keys);
    }

    @Test
    @DisplayName("una chiave e' corta e una frase e' una habit.*: il resto non si costruisce")
    void aFactIsWellFormed() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> HabitFact.of("x".repeat(HabitFact.LONGEST_KEY + 1), "habit.weight.falling"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> HabitFact.of("weight.falling", "memory.title"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Properties load(String file) throws IOException {
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(MESSAGES.resolve(file), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }
}
