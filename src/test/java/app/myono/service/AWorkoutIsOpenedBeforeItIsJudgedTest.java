package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il coach apre un allenamento prima di commentarlo (12/11, Luca, sulla proposta che diceva ancora «non so cosa carica» del
 * test di forza: <i>«nuova regola: OGNI VOLTA che deve commentare o analizzare un allenamento deve cercarlo aprirlo leggerlo
 * e interpretarlo»</i>).
 *
 * <p>La regola è nel prompt della chat, e nomina gli strumenti con cui si apre un allenamento: la prova guarda che ci sia, e
 * che ogni strumento nominato esista davvero fra quelli del coach - uno rinominato lascerebbe al modello un nome che non può
 * chiamare, e la regola sarebbe una frase.
 */
class AWorkoutIsOpenedBeforeItIsJudgedTest {

    private static final Pattern RULE = Pattern.compile(
            "EVERY TIME YOU COMMENT ON OR ANALYSE A WORKOUT, OPEN IT FIRST\\..*?(?=\\n\\s*A\\. )", Pattern.DOTALL);

    @Test
    @DisplayName("il prompt della chat dice di aprire ogni allenamento prima di commentarlo, con strumenti che esistono")
    void theRuleNamesRealTools() {
        Matcher rule = RULE.matcher(new SecureCoachPrompt().rules());
        assertThat(rule.find()).as("la regola è nel prompt").isTrue();
        String text = rule.group().replaceAll("\\s+", " ");
        assertThat(text).contains("Never say you do not know what a workout contains or loads before opening it");

        Set<String> tools = Arrays.stream(AiCoachToolCatalog.class.getMethods())
                .filter(method -> method.isAnnotationPresent(org.springframework.ai.tool.annotation.Tool.class))
                .map(java.lang.reflect.Method::getName).collect(Collectors.toSet());
        Set<String> named = Pattern.compile("\\bget[A-Z]\\w+").matcher(text).results().map(m -> m.group())
                .collect(Collectors.toSet());
        assertThat(named).as("apre gli allenamenti fatti, le sedute in programma e le schede")
                .contains("getWorkoutAnalysis", "getPlannedTraining", "getSchedule", "getGymPlans");
        assertThat(tools).as("ogni strumento che la regola nomina è uno strumento del coach").containsAll(named);
    }
}
