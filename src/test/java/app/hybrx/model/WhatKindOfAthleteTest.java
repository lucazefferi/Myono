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
 * <p>I tre posti sono l'enum, il {@code CHECK} della migrazione e le due schermate. Dal 03/10 le risposte possono
 * essere più di una (Luca: <i>«la possibilità di spuntare più discipline contemporaneamente»</i>), e il vincolo che
 * conta è quello dell'array, V128. È la forma di
 * {@code EveryConsentScopeIsAcceptedByTheDatabaseTest}, e per la stessa ragione: quel difetto —
 * codice e vincolo d'accordo ciascuno con se stesso — è già costato un 500 in produzione che la
 * suite non poteva vedere, perché tutto ciò che apre un database si salta dove il database non c'è.
 */
class WhatKindOfAthleteTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V128__more_than_one_kind_of_athlete.sql");
    private static final Path IT = Path.of("src/main/resources/messages_it.properties");
    private static final Path EN = Path.of("src/main/resources/messages.properties");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("ogni tipo che il codice sa scrivere e' uno che il vincolo accetta, e viceversa")
    void theEnumAndTheConstraintAgree() throws IOException {
        Matcher constraint = Pattern.compile("(?is)chk_users_athlete_types\\s+CHECK\\s*\\("
                        + "\\s*athlete_types\\s*<@\\s*ARRAY\\s*\\[([^\\]]*)\\]")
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
     * Le spunte, da quello che arriva: una parola sconosciuta si lascia cadere come una sola, una ripetuta conta
     * una volta, e l'ordine è quello dell'elenco - la riga del profilo e il prompt le dicono così.
     */
    @Test
    @DisplayName("più spunte: solo parole dell'elenco, una volta ciascuna, nell'ordine dell'elenco")
    void ticksAreReadOneByOne() {
        assertThat(AthleteType.fromIds("runner", "hybrid")).containsExactly(AthleteType.HYBRID, AthleteType.RUNNER);
        assertThat(AthleteType.fromIds("", "runner", " RUNNER ", "campione del mondo", null))
                .containsExactly(AthleteType.RUNNER);
        assertThat(AthleteType.fromJoined(",powerlifter,hybrid")).containsExactly(AthleteType.HYBRID,
                AthleteType.POWERLIFTER);
        assertThat(AthleteType.fromJoined("")).isEmpty();
        assertThat(AthleteType.fromJoined(null)).isEmpty();
        assertThat(AthleteType.joined(List.of(AthleteType.RUNNER, AthleteType.HYBRID))).isEqualTo("hybrid,runner");
        assertThat(AthleteType.joined(List.of())).isEmpty();
    }

    /**
     * Il campo è nei due posti, con una casella per tipo e nessuna voce «non l'ho deciso».
     *
     * <p>Facoltativo davvero: chi non si riconosce in nessuna voce non deve inventarsi un'etichetta per salvare il
     * profilo o per passare oltre la schermata, e dal 03/10 «non deciso» è nessuna spunta. Nel profilo è il foglio
     * «Che atleta sei», nell'onboarding «Parlami di te»: le stesse pastiglie, e in tutti e due il campo nascosto
     * vuoto che dice al server che le caselle c'erano. Si guarda sulle pagine rese.
     */
    @Test
    @DisplayName("le caselle stanno nel profilo e nell'onboarding, una per tipo, e si puo' non spuntarne nessuna")
    void itIsOnBothScreens() {
        String sheet = app.hybrx.view.TemplatePages.element(
                new app.hybrx.view.AccountPages.Profile().page(java.util.Map.of()), "id=\"tipo\"");
        String body = new app.hybrx.view.OnboardingPages().page(OnboardingStep.BODY);
        List<String> expected = Arrays.stream(AthleteType.values()).map(AthleteType::id).toList();
        for (String page : List.of(sheet, body)) {
            Matcher choice = Pattern.compile("type=\"checkbox\" name=\"athleteTypes\" value=\"([a-z]+)\"")
                    .matcher(page);
            List<String> offered = new java.util.ArrayList<>();
            while (choice.find()) {
                offered.add(choice.group(1));
            }
            assertThat(offered).as("una casella per ogni tipo, e nessun'altra").isEqualTo(expected);
            assertThat(page).as("il campo nascosto: «nessuna spunta» non è «non chiesto»")
                    .contains("<input type=\"hidden\" name=\"athleteTypes\" value=\"\">")
                    .doesNotContain("type=\"radio\" name=\"athleteTypes\"")
                    .doesNotContain("name=\"athleteType\"");
        }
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
