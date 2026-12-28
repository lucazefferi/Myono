package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessuna dieta, nessun farmaco, nessuna diagnosi: su ogni superficie che scrive per l'atleta.
 *
 * <p>Chiesto come «importantissimo»: <i>«il modello non deve formulare per nessun motivo diete di
 * nessun tipo o fare consigli su farmaci o diagnosi mediche, sulle diete deve dare solo consigli
 * generici e indirizzare ad un medico nutrizionista»</i>, e sugli infortuni <i>«consigli generici
 * sì, ma non del tipo prendi Oki o cortisone»</i>.
 *
 * <p>La regola sta nel perimetro ({@link SecureCoachPrompt#HEALTH_BOUNDARY}), che però avvolge solo
 * la chat: la home, i generatori di piani, la stima dei pasti, le foto e l'analisi notturna scrivono
 * il loro prompt da sé. Il difetto che questa prova chiude è la superficie nuova che chiama il modello
 * e si dimentica il confine - la forma di «un blocco del prompt scritto come metodo privato arriva a
 * una superficie sola», già pagata con le date segnate e con le note.
 */
class EveryCoachKeepsTheHealthBoundaryTest {

    /**
     * Chi chiama il modello senza il confine, e perché può. Ogni voce ha la sua ragione: una nuova
     * si aggiunge solo dicendo perché quello che scrive non arriva all'atleta come consiglio.
     */
    private static final Map<String, String> EXEMPT = Map.of(
            "ChatService.java", "il prompt e' SecureCoachPrompt.systemPrompt, provato qui sotto dal vivo",
            "SelfReportNotes.java", "estrae una nota da cio' che l'atleta ha scritto, non consiglia",
            "ExerciseReader.java", "classifica il carico di un esercizio, risponde in JSON",
            "GoalTextReader.java", "legge l'obiettivo scritto dall'atleta, risponde in JSON",
            "ScheduleVisionService.java", "trascrive una scheda fotografata, di palestra o a blocchi, in JSON",
            "PlanNoteReader.java", "traduce il riquadro di «Nuovo piano» in giorni della settimana e discipline del piano,"
                    + " in JSON",
            "SportNameReader.java", "classifica cosa carica uno sport dal nome scritto dall'atleta, con valori di un"
                    + " elenco chiuso, in JSON",
            "InjuryCadenceReader.java", "dice ogni quanti giorni chiedere com'e' adesso un infortunio (un intero da 2 a 30),"
                    + " che cos'e' e dove sta sul corpo (elenchi chiusi), in JSON: decide quando si chiede, per quanti"
                    + " giorni limita e dove si disegna, non cosa fare",
            "PlanReviewer.java", "rilegge il piano e risponde con giorni, tipi di corsa ed esercizi del catalogo, in JSON:"
                    + " ogni correzione la controlla e la scrive Java (28/12)");

    @Test
    @DisplayName("le regole della chat finiscono con il confine sulla salute, e dopo viene solo il tono")
    void theChatCarriesIt() {
        SecureCoachPrompt prompt = new SecureCoachPrompt();

        // Last of the rules, and the rules first. After it, since the 25/09, only the tone - three
        // fixed texts that say they relax nothing - so that the start of every chat request is the
        // same for every athlete and the provider's cache can serve it (contesto del coach, passo 2).
        assertThat(prompt.rules()).endsWith(SecureCoachPrompt.HEALTH_BOUNDARY);
        assertThat(prompt.systemPrompt(null)).startsWith(prompt.rules())
                .contains("Neither tone relaxes any rule above");
        // «Il modello deve identificarsi come Myono»: il nome, nello stesso prompt.
        assertThat(prompt.systemPrompt(null)).contains(SecureCoachPrompt.IDENTITY)
                .contains("You are Myono").doesNotContain("You are \"Coach\"");
    }

    /**
     * <b>Per chiamata, non per file</b> (scan, giro 3, S-184): guardava se nel file c'era il confine
     * in un punto qualunque, e una seconda chiamata senza, nello stesso file, passava verde - la
     * falla che S-128 aveva chiuso per la prova sotto e non per questa.
     */
    @Test
    @DisplayName("ogni altra chiamata al modello aggiunge il confine, o dice perché no")
    void everyOtherSurfaceCarriesIt() throws IOException {
        List<String> missing;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            missing = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !EXEMPT.containsKey(path.getFileName().toString()))
                    .flatMap(path -> callsWithout(path, BOUNDARY).stream())
                    .toList();
        }
        assertThat(missing)
                .as("aggiungi SecureCoachPrompt.HEALTH_BOUNDARY al prompt di sistema, o una voce in"
                        + " EXEMPT che dica perche' quello che scrive non e' un consiglio")
                .isEmpty();
    }

    /**
     * Un'esenzione vale per il nome di un file, e copre la chiamata che c'era quando è stata scritta:
     * una seconda chiamata al modello in {@code ChatService} o in {@code GoalTextReader} non la
     * guardava nessuno (S-184). Ogni file esente ne ha una sola; chi ne aggiunge un'altra decide per
     * quella, qui.
     */
    @Test
    @DisplayName("un'esenzione copre una chiamata sola")
    void anExemptionCoversOneCall() {
        List<String> exempt = Stream.of(EXEMPT, UNCHECKED, CHECKED_OUTSIDE_THE_CALL, DOES_NOT_ADVISE)
                .flatMap(map -> map.keySet().stream()).distinct().toList();
        for (String name : exempt) {
            Path file;
            try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
                file = files.filter(path -> path.getFileName().toString().equals(name)).findFirst()
                        .orElseThrow(() -> new AssertionError(name + ": esente, ma il file non c'e' piu'"));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            assertThat(read(file).split("\\.system\\(", -1).length - 1)
                    .as(name + ": un'esenzione copre una chiamata al modello, e qui ce n'e' piu' d'una")
                    .isEqualTo(1);
        }
    }

    private static final java.util.regex.Pattern BOUNDARY =
            java.util.regex.Pattern.compile("SecureCoachPrompt\\.HEALTH_BOUNDARY");

    /**
     * Chi chiama il modello e non controlla la risposta con {@link CoachTopicPolicy}, e perché può.
     * Più corto dell'elenco sopra: la chat e le due trascrizioni il controllo lo fanno.
     *
     * <p>Fino al 24/09 c'era anche il riassunto notturno della chat, «già passato dal controllo» e
     * «l'atleta non lo legge»: falso tutte e due le volte - riassume risposte di prima che il
     * controllo esistesse, e la nota si legge nella pagina delle note (scan S-107). E il lettore
     * degli esercizi, «un'etichetta da un elenco chiuso»: la sua alternativa più leggera è testo
     * libero, e diventa un bottone (scan S-127).
     */
    private static final Map<String, String> UNCHECKED = Map.of(
            "SelfReportNotes.java", "trascrive parole dell'atleta: «prendo l'Oki per il ginocchio»"
                    + " e' un fatto suo, e va ricordato",
            "GoalTextReader.java", "risponde con un'etichetta da un elenco chiuso, in JSON",
            "PlanNoteReader.java", "risponde con giorni della settimana e discipline del piano, in JSON: il resto si"
                    + " butta, e l'atleta legge solo la riga che ne scrive Java sotto «Piano creato»",
            "SportNameReader.java", "risponde con valori di un elenco chiuso e due caselle, in JSON: un valore fuori"
                    + " elenco butta la lettura, e l'atleta non la legge mai",
            "InjuryCadenceReader.java", "risponde con un intero e valori di elenchi chiusi, in JSON: fuori da 2-30 o"
                    + " dall'elenco si butta, e l'atleta non lo legge mai (la domanda della carta la scrive Java)",
            "SecondCheck.java", "e' il controllo: risponde con una parola, OK o il motivo per"
                    + " trattenere, che l'atleta non legge mai (SecondCheckTest)",
            "PlanReviewer.java", "risponde con giorni, tipi di corsa ed esercizi per il loro id, in JSON: quello che non e'"
                    + " in un elenco chiuso si butta, e i nomi vengono dal catalogo (TheCoachReadsThePlanTest)");

    /**
     * Chi controlla la risposta, ma non nel metodo che fa la chiamata: dove, e la prova che lo esegue.
     */
    private static final Map<String, String> CHECKED_OUTSIDE_THE_CALL = Map.of(
            "WeekRequestReader.java", "read fa la chiamata; dal 29/11 l'unico testo libero, il perche', si controlla in"
                    + " said con topicPolicy.screen prima che vada nella richiesta, e se non passa non si mostra",
            "ChatService.java", "callModel prepara la chiamata; il turno che la chiama controlla la"
                    + " risposta prima di salvarla (NoDietLeavesTheChatTest)",
            "ExerciseReader.java", "il carico e' un'etichetta da un elenco chiuso; l'alternativa piu'"
                    + " leggera, l'unico testo libero, si controlla in parse"
                    + " (TheModelsFreeTextIsCheckedTest)",
            "SafeRewrite.java", "rewrite fa la chiamata; withinTheBoundary controlla ogni riscrittura con le"
                    + " regole e il secondo controllo, mealWithinTheBoundary con la regola della descrizione del"
                    + " pasto, prima di restituirla (SafeRewriteTest, TheModelsFreeTextIsCheckedTest)",
            "NoteMerger.java", "asked fa la chiamata, una per l'unione e la divisione (09/11); merge e split"
                    + " controllano ogni nota che ne esce con topicPolicy.passes prima di restituirla",
            "GymDesigner.java", "ask fa la chiamata, una per il progetto e le sostituzioni (28/11); design controlla"
                    + " il nome, il perche' e le note di ogni scheda finita con topicPolicy.passes e il secondo"
                    + " controllo, prima di restituirle",
            "RunDesigner.java", "ask fa la chiamata (12/12); la risposta e' JSON di valori da elenchi chiusi e numeri con"
                    + " i loro limiti, che read e faults controllano in design prima di restituirla: nessun testo libero"
                    + " del modello arriva all'atleta, il nome e i passi li scrive Java (RunDesignerTest)",
            "SportCardDesigner.java", "ask fa la chiamata (12/12); design controlla il perche', il nome e il testo di"
                    + " ogni blocco con topicPolicy.passes e il secondo controllo prima di restituirli, e un blocco che"
                    + " non passa si richiede (SportCardDesignerTest)");

    /**
     * Chiesto il 23/09: <i>«le regole devono essere generali, ovunque c'è interazione AI ci deve
     * essere un layer che controlla»</i>. Il layer esisteva - {@link CoachTopicPolicy} - e lo
     * chiamava solo la chat. Una prova sulla forma del sorgente, perché è un fatto del sorgente:
     * che la risposta passi davvero dal controllo lo esegue {@code GymCoachServiceTest}.
     *
     * <p><b>Per chiamata, non per file</b> (scan S-128): guardava se nel file c'era un controllo, e
     * una seconda chiamata al modello in un file che ne controllava già una passava verde. Adesso ogni
     * {@code .system(} deve avere il controllo nel metodo in cui sta.
     */
    @Test
    @DisplayName("ogni chiamata al modello controlla la risposta, o dice dove e perché")
    void everyAnswerIsChecked() throws IOException {
        List<String> unchecked;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            unchecked = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !UNCHECKED.containsKey(path.getFileName().toString()))
                    .filter(path -> !CHECKED_OUTSIDE_THE_CALL.containsKey(path.getFileName().toString()))
                    .flatMap(path -> callsWithout(path, CHECKS).stream())
                    .toList();
        }
        assertThat(unchecked)
                .as("controlla la risposta con topicPolicy.passes, transcriptPasses o mealToldBack, o aggiungi una"
                        + " voce in UNCHECKED che dica perche' quello che scrive non arriva all'atleta")
                .isEmpty();
    }

    // mealToldBack: la stima del pasto, che dal 02/10 non scrive piu' un parere e controlla solo la descrizione
    // (CoachTopicPolicy, S-217). Fino ad allora la riconosceva il topicPolicy.passes sul parere.
    private static final java.util.regex.Pattern CHECKS = java.util.regex.Pattern.compile(
            "topicPolicy\\.(passes|transcriptPasses|mealToldBack|screen)\\(");

    /** The first line of a method or constructor, at the indentation of a class member. */
    private static final java.util.regex.Pattern MEMBER_START = java.util.regex.Pattern.compile(
            "^    (?:(?:public|private|protected|static|final|synchronized)\\s+)*"
            + "[\\w<>\\[\\], .?]+\\s+\\w+\\([^;]*$");

    /** "File.java:line" for every call to the model whose method does not contain {@code needed}. */
    private static List<String> callsWithout(Path file, java.util.regex.Pattern needed) {
        return calls(file).entrySet().stream().filter(call -> !needed.matcher(call.getValue()).find())
                .map(Map.Entry::getKey).toList();
    }

    /**
     * Come decide Myono resta dentro, su ogni superficie che consiglia l'atleta (Luca, 02/11: <i>«li considero segreti
     * industriali»</i>). Chi chiama il modello con il confine sulla salute scrive per l'atleta, e porta anche questa regola,
     * prima del confine - o è qui sotto, con il perché non consiglia.
     */
    private static final Map<String, String> DOES_NOT_ADVISE = Map.of(
            "SafeRewrite.java", "riscrive una risposta gia' scritta sotto la regola, togliendo solo quello che ha passato il"
                    + " confine",
            "SecondCheck.java", "e' il controllo: risponde con una parola, che l'atleta non legge",
            "DietVisionService.java", "trascrive il piano alimentare fotografato",
            "MedicalPaperReader.java", "trascrive un referto di laboratorio o un referto medico fotografato, senza un"
                    + " parere, in JSON",
            "MealEstimateService.java", "stima calorie e macro di un pasto e ne descrive il contenuto, senza un parere",
            "NoteMerger.java", "unisce due note dell'atleta",
            "NotesSpeakToYou.java", "riscrive al tu le note gia' scritte, senza aggiungere niente (15/12)",
            "ChatCompactionService.java", "riassume conversazioni gia' scritte sotto la regola");

    private static final java.util.regex.Pattern RULES_INSIDE =
            java.util.regex.Pattern.compile("SecureCoachPrompt\\.HOW_MYONO_DECIDES\\s*\\+\\s*SecureCoachPrompt\\.HEALTH_BOUNDARY");

    @Test
    @DisplayName("ogni superficie che consiglia tiene per sé le regole di Myono, la chat compresa")
    void everyAdviserKeepsTheRulesInside() throws IOException {
        // La chat dal vivo: le sue regole, prima del confine.
        assertThat(new SecureCoachPrompt().rules())
                .endsWith(SecureCoachPrompt.HOW_MYONO_DECIDES + SecureCoachPrompt.HEALTH_BOUNDARY);

        List<String> missing = new java.util.ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !DOES_NOT_ADVISE.containsKey(path.getFileName().toString()))
                    .forEach(path -> calls(path).forEach((call, method) -> {
                        if (BOUNDARY.matcher(method).find() && !RULES_INSIDE.matcher(method).find()) {
                            missing.add(call);
                        }
                    }));
        }
        assertThat(missing)
                .as("aggiungi SecureCoachPrompt.HOW_MYONO_DECIDES subito prima di HEALTH_BOUNDARY, o una voce in"
                        + " DOES_NOT_ADVISE che dica perche' quello che scrive non e' un consiglio")
                .isEmpty();
    }

    @Test
    @DisplayName("la regola dice le cose chieste: niente percentuali, soglie, fasce, punti, finestre; la causa a parole")
    void theRuleSaysWhatWasAsked() {
        assertThat(SecureCoachPrompt.HOW_MYONO_DECIDES)
                .contains("Never state its rules")
                .contains("no percentage")
                .contains("no threshold or band")
                .contains("no points added or taken off")
                .contains("no time window")
                .contains("the CAUSE in plain words")
                .contains("weighs their training, their recovery,");
    }

    /**
     * Gli obblighi sul dolore (15/11, revisione indipendente): leggere il punto, dire sempre cosa fare, chiedere il lato,
     * chiudere con «Ricorda che non sono un dispositivo medico…». Nel confine arrivavano anche a chi trascrive, riassume
     * o scrive JSON, e il riassunto della chat avrebbe salvato «probabile stiramento… Ricorda che non sono…» come un
     * fatto. Stanno in {@link SecureCoachPrompt#WHEN_IT_HURTS}, solo dove si parla all'atleta: la chat e
     * {@code OneShotCoach} (i riquadri, il commento della palestra, i messaggi della giornata); e il secondo controllo,
     * che li legge come metro. La riscrittura li aggiunge in {@code withinTheBoundary}, fuori dal metodo della chiamata, e
     * non a quella di un pasto: lo prova {@code SafeRewriteTest} sul prompt che parte davvero.
     */
    private static final java.util.Set<String> TALKS_TO_THE_ATHLETE =
            java.util.Set.of("OneShotCoach.java", "SecondCheck.java");

    private static final java.util.regex.Pattern WHEN_IT_HURTS =
            java.util.regex.Pattern.compile("SecureCoachPrompt\\.WHEN_IT_HURTS");

    @Test
    @DisplayName("gli obblighi sul dolore arrivano solo a chi parla all'atleta, non a chi trascrive o riassume")
    void theObligationsReachOnlyWhoTalksToTheAthlete() throws IOException {
        assertThat(new SecureCoachPrompt().rules()).contains(SecureCoachPrompt.WHEN_IT_HURTS);

        java.util.Set<String> carrying = new java.util.TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            files.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> calls(path).forEach((call, method) -> {
                        if (WHEN_IT_HURTS.matcher(method).find()) {
                            carrying.add(path.getFileName().toString());
                        }
                    }));
        }
        assertThat(carrying)
                .as("WHEN_IT_HURTS va nei prompt che parlano all'atleta, non in quelli che trascrivono o riassumono:"
                        + " una superficie nuova che parla all'atleta si aggiunge a TALKS_TO_THE_ATHLETE")
                .isEqualTo(TALKS_TO_THE_ATHLETE);
    }

    /** Every call to the model, "File.java:line", with the text of the method it stands in. */
    private static Map<String, String> calls(Path file) {
        List<String> lines = List.of(read(file).split("\n", -1));
        List<Integer> starts = new java.util.ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String code = line.strip();
            if (MEMBER_START.matcher(line).matches() && !code.startsWith("return")
                    && !code.startsWith("if") && !code.startsWith("//") && !code.startsWith("*")) {
                starts.add(i);
            }
        }
        Map<String, String> calls = new java.util.LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).contains(".system(")) {
                continue;
            }
            int call = i;
            int from = starts.stream().filter(start -> start <= call).reduce((a, b) -> b).orElse(0);
            int to = starts.stream().filter(start -> start > call).findFirst().orElse(lines.size());
            calls.put(file.getFileName() + ":" + (i + 1), String.join("\n", lines.subList(from, to)));
        }
        return calls;
    }

    @Test
    @DisplayName("il confine dice le cose chieste: il cibo in numeri e senza ricette, nutrizionista, farmaci, diagnosi")
    void itSaysWhatWasAsked() {
        // Il cibo dal 02/10 (Luca): calorie e macro sì e si risponde sempre, ricette, cibi e diete con un nome no.
        assertThat(SecureCoachPrompt.HEALTH_BOUNDARY)
                .contains("Talk about food the way a coach does, and always answer")
                .contains("Never write a recipe, a list of foods or ingredients, a menu")
                .contains("a named diet or an")
                .contains("medico nutrizionista")
                .contains("Oki")
                .contains("cortisone")
                // La diagnosi dal 15/11 (Luca): un'ipotesi sul dolore come possibilità, con la chiusura fissa; mai una
                // certezza.
                .satisfies(text -> assertThat(text.replaceAll("\\s+", " "))
                        .contains("never as a certainty")
                        // Dopo la revisione (15/11): il confine va anche a chi riassume e unisce le note.
                        .contains("a possibility the coach raised is not a fact"))
                .as("gli obblighi sul dolore, la chiusura compresa, stanno in WHEN_IT_HURTS e non qui")
                .doesNotContain(CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE)
                .contains("coach around");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
