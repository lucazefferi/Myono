package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Che atleta è: l'elenco è uno solo, e sta in tre posti che devono dire la stessa cosa.
 *
 * <p>Chiesto così: <i>«l'utente nel profilo deve poter selezionare anche il tipo di atleta che è:
 * se si definisce un atleta ibrido, se si definisce un powerlifter, se si definisce un bodybuilder,
 * se si definisce un corridore, eccetera»</i>, e poi <i>«ovviamente aggiungi anche il campo
 * all'onboarding»</i>.
 *
 * <p>I tre posti sono l'enum, il {@code CHECK} della migrazione e i due menu. È la forma di
 * {@code EveryConsentScopeIsAcceptedByTheDatabaseTest}, e per la stessa ragione: quel difetto —
 * codice e vincolo d'accordo ciascuno con se stesso — è già costato un 500 in produzione che la
 * suite non poteva vedere, perché tutto ciò che apre un database si salta dove il database non c'è.
 */
class WhatKindOfAthleteTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V105__what_kind_of_athlete.sql");
    private static final Path PROFILE =
            Path.of("src/main/resources/templates/user/profile.html");
    private static final Path ONBOARDING =
            Path.of("src/main/resources/templates/onboarding/body.html");
    private static final Path IT = Path.of("src/main/resources/messages_it.properties");
    private static final Path EN = Path.of("src/main/resources/messages.properties");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("ogni tipo che il codice sa scrivere e' uno che il vincolo accetta, e viceversa")
    void theEnumAndTheConstraintAgree() throws IOException {
        Matcher constraint = Pattern.compile("(?is)chk_users_athlete_type\\s+CHECK\\s*\\("
                        + "[^)]*athlete_type\\s+IN\\s*\\(([^)]*)\\)")
                .matcher(read(MIGRATION));
        assertThat(constraint.find()).as("il vincolo esiste").isTrue();

        List<String> accettati = Arrays.stream(constraint.group(1).split(","))
                .map(value -> value.strip().replace("'", ""))
                .filter(value -> !value.isEmpty())
                .sorted()
                .toList();
        List<String> scritti = Arrays.stream(AthleteType.values())
                .map(AthleteType::id)
                .sorted()
                .toList();

        assertThat(accettati)
                .as("un tipo in piu' nell'enum e non nel vincolo e' un profilo che non si salva,"
                        + " e l'errore arriva come un 500 su una schermata che dice"
                        + " «controlla la connessione»")
                .isEqualTo(scritti);
    }

    @Test
    @DisplayName("quello che non e' dell'elenco diventa «non l'ha detto», non un valore inventato")
    void anythingElseIsNothing() {
        assertThat(AthleteType.fromId("powerlifter")).contains(AthleteType.POWERLIFTER);
        assertThat(AthleteType.fromId(" POWERLIFTER ")).contains(AthleteType.POWERLIFTER);
        assertThat(AthleteType.fromId("campione del mondo")).isEmpty();
        assertThat(AthleteType.fromId("")).isEmpty();
        assertThat(AthleteType.fromId(null)).isEmpty();
    }

    /**
     * Il campo è nei due posti, e in tutte e due con la voce «non l'ho deciso» davanti.
     *
     * <p>Facoltativo davvero: chi non si riconosce in nessuna voce non deve inventarsi
     * un'etichetta per salvare il profilo o per passare oltre la schermata. Nell'onboarding è un menu;
     * nel profilo, dal taglio 9 (27/09), è il foglio «Che atleta sei» con una pastiglia per tipo, e si
     * guarda sulla pagina resa: una pastiglia per ogni tipo dell'enum, la vuota per prima.
     */
    @Test
    @DisplayName("il menu sta nel profilo e nell'onboarding, e si puo' non rispondere")
    void itIsOnBothScreens() throws IOException {
        String onboarding = read(ONBOARDING).replaceAll("(?s)<!--.*?-->", "");
        assertThat(onboarding)
                .as("onboarding: il menu")
                .contains("th:field=\"*{athleteType}\"")
                .contains("${athleteTypes}")
                .as("onboarding: e la voce vuota, prima di tutte")
                .contains("<option value=\"\" th:text=\"#{field.athleteType.unset}\">");

        String sheet = app.hybrx.view.TemplatePages.element(
                new app.hybrx.view.AccountPages.Profile().page(java.util.Map.of()), "id=\"tipo\"");
        Matcher choice = Pattern.compile("name=\"athleteType\" value=\"([a-z]*)\"").matcher(sheet);
        List<String> offered = new java.util.ArrayList<>();
        while (choice.find()) {
            offered.add(choice.group(1));
        }
        List<String> expected = new java.util.ArrayList<>(List.of(""));
        Arrays.stream(AthleteType.values()).map(AthleteType::id).forEach(expected::add);
        assertThat(offered).as("profilo: la voce vuota, poi ogni tipo").isEqualTo(expected);
    }

    @Test
    @DisplayName("ogni tipo ha il suo nome, in tutte e due le lingue")
    void everyTypeIsNamed() throws IOException {
        for (Path bundle : List.of(IT, EN)) {
            String testo = read(bundle);
            for (AthleteType type : AthleteType.values()) {
                assertThat(testo)
                        .as("%s: manca athleteType.%s, e a schermo esce ??…??",
                                bundle.getFileName(), type.messageSuffix())
                        .contains("athleteType." + type.messageSuffix() + "=");
            }
        }
    }
}
