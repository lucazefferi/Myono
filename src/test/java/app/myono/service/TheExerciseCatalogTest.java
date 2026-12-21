package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Level;
import app.myono.dto.CatalogExercise.Pattern;

/**
 * <b>Il catalogo degli esercizi</b> (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md`): il file si legge, ogni riga ha le sue
 * regole, un id pubblicato non sparisce mai, e la ricerca trova un esercizio in tutte e due le lingue.
 *
 * <p>Il file si controlla qui prima del push: all'avvio un file sbagliato non fa partire l'applicazione, come una
 * migrazione sbagliata.
 */
class TheExerciseCatalogTest {

    private static final Path PUBLISHED = Path.of("src/test/resources/catalogo-id-pubblicati.txt");

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private static CatalogExercise row(String id, String it, String en, List<String> aliases) {
        return CatalogRows.row(id, it, en, aliases, List.of(), false);
    }

    @Test
    @DisplayName("il file si legge: centinaia di esercizi, ognuno con due nomi, e ogni schema ne ha")
    void theFileReads() {
        assertThat(CATALOG.all()).hasSizeGreaterThan(150);
        Set<Pattern> patterns = EnumSet.noneOf(Pattern.class);
        for (CatalogExercise exercise : CATALOG.all()) {
            assertThat(exercise.nameIt()).as(exercise.id()).isNotBlank();
            assertThat(exercise.nameEn()).as(exercise.id()).isNotBlank();
            assertThat(exercise.id()).matches(ExerciseCatalog.ID);
            patterns.add(exercise.pattern());
        }
        assertThat(patterns).as("ogni schema di movimento ha i suoi esercizi").isEqualTo(EnumSet.allOf(Pattern.class));
    }

    /**
     * Gli id pubblicati possono solo crescere: un id può essere citato da una scheda, e il caricamento all'avvio non
     * ritira mai un id perché manca dal file (un rollback ritirerebbe gli id nuovi). Un esercizio tolto si segna
     * {@code retired} nel file. Un id nuovo va aggiunto all'elenco: la prova lo stampa. L'unica eccezione è dei 35 id di
     * prima degli esercizi di casa, usciti dal file e dall'elenco il 14/11 con V228 (Luca: <i>«Sì, cancellali»</i>).
     */
    @Test
    @DisplayName("un id pubblicato non sparisce mai dal file, e un id nuovo entra nell'elenco")
    void thePublishedIdsOnlyGrow() throws IOException {
        Set<String> published = new TreeSet<>(Files.readAllLines(PUBLISHED, StandardCharsets.UTF_8).stream()
                .map(String::strip).filter(line -> !line.isEmpty()).toList());
        Set<String> inTheFile = new TreeSet<>(CATALOG.all().stream().map(CatalogExercise::id).toList());
        Set<String> gone = new TreeSet<>(published);
        gone.removeAll(inTheFile);
        assertThat(gone).as("id pubblicati spariti dal file: rimetterli, con retired se vanno tolti").isEmpty();
        Set<String> fresh = new TreeSet<>(inTheFile);
        fresh.removeAll(published);
        assertThat(fresh).as("id nuovi da aggiungere a " + PUBLISHED).isEmpty();
    }

    /**
     * I 35 esercizi di casa hanno l'id {@code own_…} dal 12/11 (Luca: <i>«Rinomina con un nome che non contiene
     * myono»</i>), e dal 14/11 quelli di prima non ci sono più, nemmeno ritirati (<i>«Sì, cancellali»</i>, V228): è
     * l'eccezione scritta alla regola che un id pubblicato resta. Le fonti del file sono tre: quella importata, la casa
     * e, dal 24/11 (<i>«Aggiungi gli 80 di CrossFit»</i>), RepDB, con l'id della sorgente, che è anche quello del suo
     * disegno.
     */
    @Test
    @DisplayName("gli esercizi di casa sono i 35 own_, aperti; le fonti del file sono tre, e uno di RepDB ha il suo disegno")
    void theHouseExercisesAreOwn() {
        List<CatalogExercise> ours = CATALOG.all().stream().filter(e -> e.id().startsWith("own_")).toList();
        assertThat(ours).hasSize(35).noneMatch(CatalogExercise::retired);
        assertThat(CATALOG.all()).extracting(CatalogExercise::source).containsOnly("free-exercise-db", "own", "repdb");
        assertThat(CATALOG.all()).filteredOn(e -> "own".equals(e.source())).allMatch(e -> e.id().startsWith("own_"));
        assertThat(CATALOG.all()).filteredOn(e -> "repdb".equals(e.source())).isNotEmpty()
                .allMatch(e -> e.illustration() != null && e.id().equals(e.illustration().repdb()));
    }

    /**
     * Gli esercizi di RepDB entrano senza discipline (24/11) finché Davide non le approva: con le discipline proposte il
     * costruttore delle schede cambiava il primo esercizio in 1042 spazi su 6921, e per chi fa OCR la sedia al muro
     * prendeva il posto dello squat con il bilanciere. Senza, contano solo per schema, ruolo e tecnica, dopo quelli che
     * c'erano. Chi dà loro una disciplina toglie questa prova con il sì di Davide, e guarda di nuovo cosa cambia.
     */
    @Test
    @DisplayName("gli esercizi di RepDB non servono ancora nessuna disciplina: le decide Davide")
    void theRepDbExercisesWaitForTheirDisciplines() {
        assertThat(CATALOG.all()).filteredOn(e -> "repdb".equals(e.source())).isNotEmpty()
                .allMatch(e -> e.serves().isEmpty());
    }

    @Test
    @DisplayName("un sinonimo porta a un esercizio solo, in tutte e due le lingue insieme")
    void anAliasLeadsToOneExercise() {
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(
                row("a", "Panca piana", "Bench press", List.of()),
                row("b", "Panca con manubri", "Dumbbell bench", List.of("bench press")))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("bench press");
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(
                row("a", "Uno", "One", List.of()), row("a", "Due", "Two", List.of()))))
                .hasMessageContaining("id doppio");
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(row("a b", "Uno", "One", List.of()))))
                .hasMessageContaining("forma");
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(row("a", "<b>Uno</b>", "One", List.of()))))
                .hasMessageContaining("markup");
    }

    /** Dal 10/10 ogni voce ha i suoi muscoli: almeno un principale, e nessuno ripetuto né nelle due liste. */
    @Test
    @DisplayName("una voce senza muscoli principali, o con un muscolo ripetuto, non si carica")
    void everyEntryHasItsMuscles() {
        CatalogExercise plain = row("a", "Uno", "One", List.of());
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(withMuscles(plain, List.of(), List.of()))))
                .hasMessageContaining("muscoli");
        assertThatThrownBy(() -> ExerciseCatalog.of(List.of(withMuscles(plain,
                List.of(CatalogExercise.Muscle.QUADRICEPS), List.of(CatalogExercise.Muscle.QUADRICEPS)))))
                .hasMessageContaining("muscoli");
        assertThat(CATALOG.all()).allMatch(exercise -> !exercise.primaryMuscles().isEmpty());
    }

    private static CatalogExercise withMuscles(CatalogExercise row, List<CatalogExercise.Muscle> primary,
            List<CatalogExercise.Muscle> secondary) {
        return new CatalogExercise(row.id(), row.source(), row.nameIt(), row.nameEn(), row.aliases(), row.searchWords(),
                row.pattern(), row.equipment(), row.level(), row.role(), row.technique(), row.unilateral(), row.load(),
                row.minPlace(), row.serves(), row.dose(), row.cueIt(), row.cueEn(), primary, secondary, row.retired(),
                row.illustration(), row.limb());
    }

    /** Luca, 04/10: «la ricerca deve funzionare a prescindere dalla lingua». */
    @Test
    @DisplayName("ogni esercizio si trova con il suo nome italiano e con quello inglese")
    void everyExerciseIsFoundInBothLanguages() {
        List<String> missed = new ArrayList<>();
        for (CatalogExercise exercise : CATALOG.all()) {
            for (String name : List.of(exercise.nameIt(), exercise.nameEn())) {
                // Un ritirato non si propone: dal 12/11 il file ne ha (i 35 id di prima), e la ricerca non li da'.
                if (exercise.retired()) {
                    assertThat(CATALOG.search(name, 6)).as(exercise.id()).doesNotContain(exercise);
                } else if (!CATALOG.search(name, 6).contains(exercise)) {
                    missed.add(exercise.id() + " con «" + name + "»");
                }
            }
        }
        assertThat(missed).isEmpty();
    }

    @Test
    @DisplayName("«bench», «pan», «panca» e «Panca piana» trovano la panca piana, in tutte e due le lingue")
    void theSearchFindsTheBench() {
        String bench = "Barbell_Bench_Press_-_Medium_Grip";
        assertThat(CATALOG.search("bench", 6).get(0).id()).isEqualTo(bench);
        assertThat(CATALOG.search("Panca piana", 6).get(0).id()).isEqualTo(bench);
        assertThat(CATALOG.search("pan", 6)).extracting(CatalogExercise::id).contains(bench);
        assertThat(CATALOG.search("panca", 6)).extracting(CatalogExercise::id).contains(bench)
                .contains("Dumbbell_Bench_Press");
        assertThat(CATALOG.search("ALZATE làterali", 6).get(0).nameIt()).isEqualTo("Alzate laterali");
        assertThat(CATALOG.search("p", 6)).as("una lettera sola trova mezzo catalogo").isEmpty();
        assertThat(CATALOG.search("panca", 2)).hasSize(2);
    }

    /**
     * Collega un nome solo quando non ci sono dubbi: un nome o un sinonimo, mai una parola di ricerca. «Panca» da solo
     * sta su più esercizi, e collegarlo legherebbe la panca con manubri a quella con il bilanciere (l'architetto).
     */
    @Test
    @DisplayName("collega «bench press» e «panca piana», non «panca» da solo")
    void onlyAnUnambiguousNameLinks() {
        assertThat(CATALOG.named("Bench Press")).map(CatalogExercise::id)
                .contains("Barbell_Bench_Press_-_Medium_Grip");
        assertThat(CATALOG.named("panca piana")).map(CatalogExercise::id)
                .contains("Barbell_Bench_Press_-_Medium_Grip");
        assertThat(CATALOG.named("Lat Machine")).map(CatalogExercise::id).contains("Wide-Grip_Lat_Pulldown");
        assertThat(CATALOG.named("panca")).isEmpty();
        assertThat(CATALOG.named("croci")).isEmpty();
        assertThat(CATALOG.named("panca personal")).isEmpty();
    }

    @Test
    @DisplayName("un esercizio ritirato non si propone e non si collega, ma si ritrova per id")
    void aRetiredExerciseStaysFindable() {
        CatalogExercise old = CatalogRows.row("old", "Vecchio", "Old", List.of("vecchio esercizio"),
                List.of("vecchio"), true);
        ExerciseCatalog catalog = ExerciseCatalog.of(List.of(old));
        assertThat(catalog.search("vecchio", 6)).isEmpty();
        assertThat(catalog.named("vecchio esercizio")).isEmpty();
        assertThat(catalog.find("old")).contains(old);
    }

    @Test
    @DisplayName("il nome si confronta senza accenti, maiuscole e punteggiatura")
    void namesCompareWithoutAccents() {
        assertThat(ExerciseCatalog.normalize("  Panca piana - con Bilanciere ")).isEqualTo("panca piana con bilanciere");
        assertThat(ExerciseCatalog.normalize("Più'")).isEqualTo("piu");
        assertThat(ExerciseCatalog.normalize(null)).isEmpty();
    }

    @Test
    @DisplayName("il nome nella lingua dell'atleta")
    void theNameFollowsTheLanguage() {
        CatalogExercise bench = CATALOG.find("Barbell_Bench_Press_-_Medium_Grip").orElseThrow();
        assertThat(bench.name("en")).isEqualTo("Barbell bench press");
        assertThat(bench.name("it")).isEqualTo("Panca piana con bilanciere");
    }

    @Test
    @DisplayName("le parole dell'atleta nominano gli esercizi: una lista per esercizio, con tutte le sue varianti (21/12)")
    void theWordsNameTheExercises() {
        List<List<String>> named = CATALOG.namedIn("leg curl, adduzioni e abduzioni");

        assertThat(named).hasSize(3);
        assertThat(named.get(0)).contains("Lying_Leg_Curls", "Seated_Leg_Curl").doesNotContain("hip-adduction");
        assertThat(named.get(1)).containsExactly("hip-adduction");
        assertThat(named.get(2)).contains("hip-abduction", "standing-hip-abduction");
        assertThat(CATALOG.namedIn("metti affondi")).hasSize(1);
    }

    @Test
    @DisplayName("un rifiuto, una corsa e una parola sola dentro una frase non nominano niente")
    void notEveryWordIsAnExercise() {
        assertThat(CATALOG.namedIn("niente squat e affondi")).isEmpty();
        assertThat(CATALOG.namedIn("faccio corsa il martedì")).isEmpty();
        assertThat(CATALOG.namedIn("vorrei fare anche un po' di plank alla fine")).isEmpty();
        assertThat(CATALOG.namedIn(null)).isEmpty();
    }
}
