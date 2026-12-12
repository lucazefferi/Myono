package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.GymPlace;

/**
 * <b>Dove si allena l'atleta, nel profilo</b> (V253, 25/11, Luca: <i>«Aggiungi le domande dove si allena l'atleta al
 * profilo adesso»</i>).
 *
 * <p>Il piano sceglie gli allenamenti di Hyrox e di CrossFit che si fanno dove l'atleta si allena, e il luogo lo chiedeva
 * solo la creazione delle schede di palestra, per quella scheda. Le regole che questa prova tiene: i quattro luoghi che il
 * codice scrive sono quelli che il vincolo accetta; la riga «Dove ti alleni» dice il luogo, o «Non detto»; il foglio ha
 * «Non l'ho detto» per primo e una pastiglia per luogo, e senza script si apre con {@code ?luogo}.
 */
class WhereTheAthleteTrainsTest {

    @Test
    @DisplayName("ogni luogo che il codice scrive è uno che il vincolo accetta, e viceversa")
    void theEnumAndTheConstraintAgree() throws Exception {
        // il vincolo nasce in V253 e si riscrive quando arriva un luogo (V284, il calisthenics): vale l'ultima migrazione
        String migration = lastMigrationWith("chk_users_training_place");
        Matcher check = Pattern.compile("(?is)chk_users_training_place\\s+CHECK\\s*\\([^)]*IN\\s*\\(([^)]*)\\)")
                .matcher(migration);
        assertThat(check.find()).isTrue();
        assertThat(Arrays.stream(check.group(1).split(",")).map(v -> v.strip().replace("'", "")).sorted().toList())
                .isEqualTo(Arrays.stream(GymPlace.values()).map(Enum::name).sorted().toList());
    }

    @Test
    @DisplayName("la riga «Dove ti alleni» dice il luogo, o «Non detto»; il foglio ha una pastiglia per luogo")
    void theRowAndTheSheet() {
        AccountPages.Profile unsaid = new AccountPages.Profile();
        String page = unsaid.page(Map.of());
        assertThat(state(page, "Dove ti alleni")).isEqualTo("Non detto");
        assertThat(TemplatePages.element(page, "id=\"luogo\"")).contains("action=\"/profile/luogo\"")
                .containsPattern("name=\"trainingPlace\" value=\"\"[^>]*checked")
                .contains("value=\"home_dumbbells\"").contains("Casa con manubri").contains("Solo manubri e una panca.");

        AccountPages.Profile home = new AccountPages.Profile();
        when(home.users.trainingPlaceOf(AccountPages.ATHLETE)).thenReturn(GymPlace.HOME_DUMBBELLS);
        String homePage = home.page(Map.of());
        assertThat(state(homePage, "Dove ti alleni")).isEqualTo("Casa con manubri");
        assertThat(TemplatePages.element(homePage, "id=\"luogo\""))
                .containsPattern("value=\"home_dumbbells\"[^>]*checked");

        String opened = new AccountPages.Profile().page(Map.of(), "luogo", "true");
        assertThat(TemplatePages.element(opened, "id=\"luogo\"")).containsPattern("<dialog[^>]*\\sopen[\\s=>]");
        assertThat(app.myono.controller.ProfileSheet.of("luogo").orElseThrow().fields()).containsExactly("trainingPlace");
    }

    private static String state(String page, String name) {
        int at = page.indexOf(">" + name + "<");
        assertThat(at).as("la riga «" + name + "»").isPositive();
        String row = TemplatePages.whole(page, page.lastIndexOf("<li class=\"record-tile", at));
        Matcher state = Pattern.compile("class=\"record-state[^\"]*\">([^<]*)</span>").matcher(row);
        assertThat(state.find()).isTrue();
        return state.group(1).strip();
    }


    /** L'ultima migrazione, in ordine di versione, che scrive {@code constraint}. */
    private static String lastMigrationWith(String constraint) throws java.io.IOException {
        String last = null;
        int version = -1;
        try (java.util.stream.Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path file : files.toList()) {
                Matcher v = Pattern.compile("^V(\\d+)__").matcher(file.getFileName().toString());
                String sql = Files.readString(file, StandardCharsets.UTF_8);
                if (v.find() && sql.contains(constraint) && Integer.parseInt(v.group(1)) > version) {
                    version = Integer.parseInt(v.group(1));
                    last = sql;
                }
            }
        }
        return last;
    }
}
