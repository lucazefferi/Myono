package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il nome che l'app aveva fino al 09/11 non c'è più da nessuna parte del repository: codice, prove, testi, documenti, nomi dei
 * file (Luca, 14/11: <i>«[il nome di prima] nella code base, nei documenti, non deve più apparire, deve essere solo myOno [...] Se tu puoi
 * modificarlo, in quel punto lo devi fare»</i>; DECISIONI 2026-11-14 (2)). È l'unica prova che lo scrive, come parola vietata:
 * <i>«Sì, una prova sola»</i>.
 *
 * <p><b>Cosa resta, e perché.</b> Due elenchi, e nient'altro:
 * <ul>
 * <li>{@link #KEPT_FOR_THE_BUILD}: i nomi che la build 55 installata sui telefoni porta scritti dentro, e che il server deve
 * riconoscere finché Luca non pubblica la build nuova con il bundle id nuovo (<i>«lo toccheremo insieme quando faccio la
 * build»</i>, <i>«l'app attualmente deve funzionare»</i>). Valgono solo nei file che li usano ({@link #WHERE_THE_BUILD_NAMES_LIVE})
 * e nei documenti, che li descrivono: altrove anche un nome della build è un residuo (la revisione del 14/11: un
 * {@code HYBRX_…} in un SQL, o il dominio in un collegamento, sarebbero passati). Con loro il progetto {@code mobile/} e i
 * due workflow, che fanno la build e leggono i segreti di GitHub che solo Luca può ricreare; di {@code mobile/scripts}
 * si guarda comunque che non scriva un indirizzo di prima ({@link #OLD_ADDRESS}). Vanno via tutti insieme (DA-FARE §89);</li>
 * <li>{@link #HISTORY}: le migrazioni già eseguite, immutabili (<i>«lo storico può anche rimanere»</i>); le tre nuove che
 * tolgono gli id e la colonna di prima (V228, V229, V230), che devono nominarli; le versioni 1 e 2 dell'accordo dei tester, che sono i testi
 * firmati (la pagina rende la 3); e le impronte di {@code .gitleaksignore}, che sono di commit vecchi e smettono di valere
 * se cambiano.</li>
 * </ul>
 * Fuori dal repository restano la storia di git e i dati degli atleti (le conversazioni e le note scritte prima del 09/11:
 * <i>«No, sono dati loro»</i>).
 *
 * <p>I file sono quelli che git conosce o conoscerebbe ({@code git ls-files}, anche i nuovi non ancora aggiunti): così le
 * copie degli agenti in {@code .claude/worktrees/}, {@code target/} e un {@code .env} locale non contano.
 */
class TheOldNameIsGoneTest {

    /**
     * Il nome di prima, in ogni grafia: maiuscole, minuscole, la «i» che la voce ci mette («Hybrix», «Hybris»), la «u» di un dito
     * veloce. «Hybrid» e «hubris» no: finiscono in un'altra lettera, o hanno la «u» e la «s» insieme.
     */
    private static final Pattern OLD = Pattern.compile("h(?:[iy]br(?:[iy]?x|is\\b)|ubr[iy]?x)", Pattern.CASE_INSENSITIVE);

    /** Un indirizzo con il nome di prima: la casella e l'account Instagram (DECISIONI 2026-11-12 (8)), anche come entità HTML. */
    private static final Pattern OLD_ADDRESS = Pattern.compile("(?:@|&#64;|&#x40;)hybrx(?!/health)", Pattern.CASE_INSENSITIVE);

    /** I nomi che la build installata usa ancora, scritti esatti: il dominio, il marcatore, il plugin, i cookie, i segreti. */
    static final List<Pattern> KEPT_FOR_THE_BUILD = List.of(
            Pattern.compile("www\\.hybrx\\.it"),
            Pattern.compile("HybrxApp\\b"),
            Pattern.compile("HybrxHealth"),
            Pattern.compile("hybrx-remember"),
            Pattern.compile("hybrx_look"),
            Pattern.compile("app\\.hybrx\\.(?:mobile|health)"),
            Pattern.compile("@hybrx/health"),
            Pattern.compile("HYBRX_[A-Z0-9_]*\\*?"));

    /** I file di codice che usano un nome della build: il server che li riconosce, gli script che li cercano, le loro prove. */
    static final Set<String> WHERE_THE_BUILD_NAMES_LIVE = Set.of(
            "src/main/java/app/myono/config/SecurityConfig.java",
            "src/main/java/app/myono/controller/NativeAppAdvice.java",
            "src/main/java/app/myono/security/GracefulRememberMeServices.java",
            "src/main/java/app/myono/util/LookCookie.java",
            "src/main/resources/application-prod.properties",
            "src/main/resources/static/js/app.js",
            "src/main/resources/static/js/health-sync.js",
            "src/main/resources/static/js/run.js",
            "src/test/java/app/myono/TheProductionFileHoldsNothingSecretTest.java",
            "src/test/java/app/myono/config/TheForwardedHeaderFiltersRunInOrderTest.java",
            "src/test/java/app/myono/config/TheRememberedDeviceSurvivesTheNewNameTest.java",
            "src/test/java/app/myono/security/ADeletedAccountLeavesNothingInTheBrowserTest.java",
            "src/test/java/app/myono/security/TheHostIsTheOneWeServeTest.java",
            "src/test/java/app/myono/util/TheLookSurvivesTheNewNameTest.java",
            "src/test/java/app/myono/view/AnErrorPageWearsTheAthletesLookTest.java",
            "src/test/java/app/myono/view/AvailableInTheAppTest.java");

    /** Le cartelle e i file della build, dove il nome resta per intero fino a lei. */
    static final List<String> BUILD_FILES = List.of("mobile/", ".github/workflows/ci.yml", ".github/workflows/mobile.yml");

    /** Lo storico che non si riscrive, e le tre migrazioni che tolgono quello che nominano. */
    static final Set<String> HISTORY = Set.of(
            ".gitleaksignore",
            "src/main/resources/db/migration/V82__macro_cycles.sql",
            "src/main/resources/db/migration/V85__plan_summary.sql",
            "src/main/resources/db/migration/V120__activity_laps.sql",
            "src/main/resources/db/migration/V134__what_an_answer_looked_at.sql",
            "src/main/resources/db/migration/V150__a_plan_made_of_schedules.sql",
            "src/main/resources/db/migration/V193__the_cards_of_a_plan.sql",
            "src/main/resources/db/migration/V195__a_lighter_week.sql",
            "src/main/resources/db/migration/V211__the_strength_test_has_its_card.sql",
            "src/main/resources/db/migration/V220__who_wrote_a_card.sql",
            "src/main/resources/db/migration/V225__the_house_exercises_change_their_id.sql",
            "src/main/resources/db/migration/V228__the_retired_house_ids_leave.sql",
            "src/main/resources/db/migration/V229__who_wrote_a_card_says_myono.sql",
            "src/main/resources/db/migration/V230__the_old_writer_column_leaves.sql",
            "src/main/resources/templates/fragments/tester-nda.html",
            "src/test/java/app/myono/TheOldNameIsGoneTest.java");

    /** Un documento descrive i nomi della build, e può scriverli. */
    static boolean describesTheBuild(String file) {
        return file.endsWith(".md") || file.startsWith("docs/");
    }

    /** Il nome di prima rimasto in un testo, fuori dai nomi della build, o {@code null}. */
    static String oldNameIn(String text) {
        return oldNameIn(text, true);
    }

    /** Il nome di prima rimasto in un testo, o {@code null}; i nomi della build passano solo se {@code buildNames}. */
    static String oldNameIn(String text, boolean buildNames) {
        String rest = text;
        if (buildNames) {
            for (Pattern kept : KEPT_FOR_THE_BUILD) {
                rest = kept.matcher(rest).replaceAll("");
            }
        }
        Matcher found = OLD.matcher(rest);
        if (!found.find()) {
            return null;
        }
        int from = Math.max(0, found.start() - 30);
        int to = Math.min(rest.length(), found.end() + 30);
        return rest.substring(from, to).replace('\n', ' ');
    }

    @Test
    @DisplayName("il nome di prima non c'è più, né nei file né nei loro nomi, fuori dalla build e dallo storico")
    void theOldNameIsGone() throws Exception {
        List<String> offenders = new ArrayList<>();
        for (String file : repositoryFiles()) {
            if (OLD.matcher(file).find() && BUILD_FILES.stream().noneMatch(file::startsWith)) {
                offenders.add(file + " (il nome del file)");
            }
            boolean build = BUILD_FILES.stream().anyMatch(file::startsWith);
            if (HISTORY.contains(file) || (build && !file.startsWith("mobile/scripts/"))) {
                continue;
            }
            Path path = Path.of(file);
            if (!Files.isRegularFile(path)) {
                continue;
            }
            String text;
            try {
                text = Files.readString(path, StandardCharsets.UTF_8);
            } catch (MalformedInputException binary) {
                continue;
            }
            if (build) {
                if (OLD_ADDRESS.matcher(text).find()) {
                    offenders.add(file + " (un indirizzo di prima)");
                }
                continue;
            }
            String found = oldNameIn(text, describesTheBuild(file) || WHERE_THE_BUILD_NAMES_LIVE.contains(file));
            if (found != null) {
                offenders.add(file + " -> «" + found + "»");
            }
        }
        assertThat(offenders).as("deve essere solo Myono (14/11)").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede ogni grafia, anche dentro un nome, e lascia passare solo i nomi della build")
    void theGuardSeesEverySpelling() {
        for (String spelling : List.of("Hybrx propone", "HYBRX DICE", "markWrittenByHybrx()", "app.hybrx.service",
                "hybrx_wrote", "info@hybrx.it", "hybrx-production.up.railway.app", "X-Hybrx-Ahead", "Hybrix", "Hybris nella code base", "hibrx", "hubrx deve", "hybrx.it/x",
                "HybrxAppleFanSite/1")) {
            assertThat(oldNameIn("a " + spelling + " b")).as(spelling).isNotNull();
        }
        for (String kept : List.of("https://www.hybrx.it", "HybrxApp/1", "(?:MyonoApp|HybrxApp)/", "Plugins.HybrxHealth",
                "hybrx-remember", "hybrx_look", "app.hybrx.mobile", "@hybrx/health", "HYBRX_KEYSTORE_PASSWORD", "HYBRX_*")) {
            assertThat(oldNameIn("a " + kept + " b")).as(kept).isNull();
            assertThat(oldNameIn("a " + kept + " b", false)).as(kept + " fuori dai file della build").isNotNull();
        }
        for (String other : List.of("hybrid athlete", "Hybrid", "hubris", "Myono")) {
            assertThat(oldNameIn("a " + other + " b", false)).as(other).isNull();
        }
    }

    /** I file di git, anche quelli nuovi non ancora aggiunti, senza gli ignorati. */
    private static List<String> repositoryFiles() throws IOException, InterruptedException {
        Process git = new ProcessBuilder("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard")
                .redirectErrorStream(false).start();
        String out = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(git.waitFor(60, TimeUnit.SECONDS)).as("git ls-files risponde").isTrue();
        assertThat(git.exitValue()).as("git ls-files").isZero();
        List<String> files = new ArrayList<>();
        for (String name : out.split("\0")) {
            if (!name.isEmpty()) {
                files.add(name);
            }
        }
        assertThat(files).as("il repository ha dei file").hasSizeGreaterThan(1000);
        return files;
    }
}
