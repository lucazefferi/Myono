package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.model.SupportedLanguage;
import app.hybrx.service.ExerciseLookup.Found;
import app.hybrx.service.ExerciseLookup.Match;

/**
 * <b>La chat trova un esercizio in tutte e due le lingue, e quando trova solo un simile lo dice</b> (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §4.5). Luca: <i>«se al modello chiedo il record di panca piana, lo deve trovare
 * sia se lo scrivo in inglese o in italiano»</i>; e con una sola «panca personal», <i>«se non lo trova con match
 * esatto deve dirlo e proporre il record con il nome esercizio simile»</i>. Gli esempi sono quelli del piano.
 */
class TheChatFindsAnExerciseInBothLanguagesTest {

    private final UUID athlete = UUID.randomUUID();
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final ExerciseLookup lookup =
            new ExerciseLookup(new ExerciseCatalog(app.hybrx.TestJson.mapper()), messages(), language);

    {
        when(language.of(any())).thenReturn(SupportedLanguage.ITALIAN);
    }

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Test
    @DisplayName("«Panca piana» della scheda si trova con «panca piana», «Panca», «bench press» e «Barbell bench press»")
    void theBenchIsFoundInBothLanguages() {
        List<String> theirs = List.of("Squat", "Panca piana", "Lat machine");
        for (String asked : List.of("panca piana", "Panca", "bench press", "Barbell bench press",
                "record panca piana")) {
            assertThat(lookup.find(athlete, asked, theirs)).as(asked)
                    .isEqualTo(new Found(Match.EXACT, List.of("Panca piana"), null));
        }
    }

    @Test
    @DisplayName("con la sola «panca personal», «record panca» è un simile, con la frase del server da dire prima")
    void aSimilarOneIsSaidToBeSimilar() {
        Found found = lookup.find(athlete, "record panca", List.of("Squat", "Panca personal"));

        assertThat(found.match()).isEqualTo(Match.SIMILAR);
        assertThat(found.names()).containsExactly("Panca personal");
        assertThat(found.sayFirst())
                .isEqualTo("Non ho un esercizio che si chiama «record panca»; il più simile è «Panca personal».");

        when(language.of(any())).thenReturn(SupportedLanguage.ENGLISH);
        assertThat(lookup.find(athlete, "panca", List.of("Panca personal", "Panca 2")).sayFirst())
                .isEqualTo("I have no exercise called «panca»; the closest are «Panca 2», «Panca personal».");
    }

    @Test
    @DisplayName("un record scritto «Bench press 1RM» si trova chiedendo «panca», come simile")
    void aNameWithTheExerciseInsideIsTheClosest() {
        Found found = lookup.find(athlete, "panca", List.of("Squat", "Trazioni", "Bench press 1RM"));

        assertThat(found.match()).isEqualTo(Match.SIMILAR);
        assertThat(found.names()).first().isEqualTo("Bench press 1RM");
    }

    @Test
    @DisplayName("con la sola «chest press», «distensioni» non trova niente: l'ultimo gradino è del modello")
    void nothingIsLeftToTheModel() {
        assertThat(lookup.find(athlete, "distensioni", List.of("Chest press", "Squat")))
                .isEqualTo(new Found(Match.NONE, List.of(), null));
        assertThat(lookup.find(athlete, "  ", List.of("Squat")).match()).isEqualTo(Match.NONE);
    }

    @Test
    @DisplayName("al più tre simili, i più vicini prima")
    void atMostThreeSimilar() {
        Found found = lookup.find(athlete, "curl bilanciere",
                List.of("Curl con manubri", "Curl al cavo", "Curl bilanciere EZ stretto", "Curl concentrato", "Squat"));

        assertThat(found.names()).hasSize(ExerciseLookup.MOST_SIMILAR).first().isEqualTo("Curl bilanciere EZ stretto");
    }

    @Test
    @DisplayName("i nomi per il modello: senza doppioni, con un tetto")
    void theNamesForTheModelHaveACeiling() {
        assertThat(ExerciseLookup.namesFor(List.of("Squat", "squat ", "Panca", "Stacco"), 2))
                .containsExactly("Squat", "Panca");
    }
}
