package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import app.myono.dto.CatalogExercise;

/**
 * Decide se, alla prossima esecuzione di una scheda, un esercizio debba salire di carico — e di
 * quanto.
 *
 * <p><b>Doppia progressione</b>, che è il modo in cui si alza un carico in palestra: si sale quando
 * si sono completate <b>tutte le ripetizioni previste su tutte le serie previste</b> al carico
 * attuale. Non prima, e non perché è passato del tempo.
 *
 * <p>La regola di prima leggeva soltanto la cadenza degli aumenti passati — <i>"nelle ultime 9
 * volte sono salito in media ogni 5, perciò questa che è la decima deve consigliarmi di salire"</i>
 * — e aveva tre buchi che si vedono solo guardando una seduta vera:
 *
 * <ul>
 *   <li><b>Non guardava le ripetizioni.</b> Otto pulite e cinque sofferte, allo stesso carico, per
 *       lei erano la stessa seduta.</li>
 *   <li><b>Non guardava se la seduta era finita.</b> Il carico di una seduta è la serie più pesante
 *       spuntata: due serie su quattro valevano quanto quattro su quattro.</li>
 *   <li><b>Suggeriva perché era passato abbastanza tempo</b>, non perché l'atleta fosse pronto — e
 *       un consiglio che arriva per scadenza è un consiglio che si impara a ignorare.</li>
 * </ul>
 *
 * <p><b>Come l'atleta l'ha sempre alzato</b> (02/11). Luca: <i>«il coach consiglia quasi sempre di
 * aumentare il carico e quasi sempre di 2,5, deve guardare gli incrementi passati e consigliare lo
 * stesso range più o meno, e non ogni volta [...] i manubri devono sempre incrementare di 2kg, gli
 * altri in base allo storico incrementi e trend carichi, l'abbiamo fatto apposta il trend, usiamolo
 * anche noi»</i>. Bastava una seduta chiusa per salire, e il passo usciva quasi sempre dal
 * predefinito: arrotondato a mezzo chilo, su qualunque attrezzo. Adesso la doppia progressione è
 * la condizione necessaria, non quella sufficiente:
 *
 * <table>
 *   <caption>Quando si sale, e di quanto</caption>
 *   <tr><th>Domanda</th><th>Risposta</th><th>Dove</th></tr>
 *   <tr><td>Le ripetizioni previste sono chiuse?</td><td>Sì, nell'ultima seduta</td>
 *       <td>{@link #raise}</td></tr>
 *   <tr><td>È il momento?</td><td>Almeno {@value #FIRST_RAISE_AFTER} sedute di fila al carico di
 *       adesso, tutte e due chiuse; e almeno quante l'atleta ne fa di solito fra due aumenti di
 *       questo esercizio, al più {@value #LONGEST_WAIT}</td><td>{@link #itIsTime}</td></tr>
 *   <tr><td>L'andamento?</td><td>In calo ({@link ExerciseTrends}, quello che legge il coach): no</td>
 *       <td>{@link Exercise#falling}</td></tr>
 *   <tr><td>Di quanto?</td><td>Il suo salto abituale (la mediana dei salti fatti), sulla griglia
 *       dei suoi carichi</td><td>{@link #step}, {@link #grid}</td></tr>
 *   <tr><td>Manubri?</td><td>Sempre a passi di 2 kg: 2, o 4 se ha sempre saltato di più</td>
 *       <td>{@link Kit#DUMBBELL}</td></tr>
 *   <tr><td>Tetti?</td><td>Mai più di 5 kg né di un decimo del carico, ma mai meno di un passo
 *       della griglia: sotto, il disco non esiste</td><td>{@link #capped}</td></tr>
 * </table>
 *
 * <p><b>Il tempo frena, non spinge.</b> La regola a cadenza che c'era prima del 20/09 consigliava
 * perché il tempo era passato; qui il tempo fa solo aspettare chi ha chiuso le ripetizioni troppo
 * presto rispetto al suo ritmo, e chi non le chiude non sale mai, per quanto tempo passi.
 *
 * <p><b>Nessun ripiego.</b> Dove le ripetizioni non sono previste dalla scheda non si consiglia
 * niente: non c'è un bersaglio da centrare, quindi non c'è niente da cui dedurre che sia ora di
 * salire. Prima in quel caso rientrava la cadenza, e non c'è più — <i>"non tenere la regola di
 * fallback"</i>. Sparisce con lei anche lo sblocco dello stallo (stesso carico per quattro sedute
 * di fila): sotto questa regola un carico che non si muove vuol dire che le ripetizioni non si
 * chiudono, e consigliare lo stesso sarebbe dire il contrario di quello che i numeri dicono.
 *
 * <p>Deliberatamente aritmetica e non una chiamata al modello: è una regola che gli stessi numeri
 * rispondono sempre allo stesso modo, non costa niente, e gira alla fine di un allenamento invece
 * che all'inizio del successivo, così il consiglio è pronto e nessuno aspetta.
 *
 * <p>Funzione pura della storia dei carichi: prende, per ogni esercizio, cosa ha portato in ogni
 * seduta dalla più vecchia e se le ripetizioni previste sono state chiuse, l'attrezzo e se
 * l'andamento è in calo, e restituisce l'incremento per quelli che sono pronti. Tenerla libera
 * dalle entità dell'allenamento è ciò che permette a {@code LoadProgressionTest} di dichiarare una
 * storia come una tabella di numeri.
 */
@Service
public class LoadProgression {

    /** Il salto da suggerire quando l'atleta non ne ha ancora fatto nessuno da cui imparare. */
    static final BigDecimal DEFAULT_STEP = new BigDecimal("2.5");

    /**
     * La griglia più fine: mezzo chilo, il disco più piccolo che esista in palestra. È anche il
     * consiglio più piccolo per un attrezzo che non si conosce e di cui non si sa niente.
     */
    private static final BigDecimal MIN_STEP = new BigDecimal("0.5");

    /**
     * I manubri salgono di due chili: è il passo delle rastrelliere (8, 10, 12…). Luca, 02/11:
     * <i>«i manubri devono sempre incrementare di 2kg»</i>. Un consiglio di 2,5 su un manubrio è un
     * manubrio che non esiste.
     */
    private static final BigDecimal DUMBBELL_STEP = new BigDecimal("2");

    /** La coppia di dischi da 1,25: il passo più piccolo di un bilanciere, che esiste in ogni palestra. */
    private static final BigDecimal BARBELL_STEP = new BigDecimal("2.5");

    /** Il passo di una pila di macchina o di un cavo, quando i carichi dell'atleta sono tutti multipli di cinque. */
    private static final BigDecimal STACK_STEP = new BigDecimal("5");

    /** Il passo dei kettlebell: 8, 12, 16, 20, 24. */
    private static final BigDecimal KETTLEBELL_STEP = new BigDecimal("4");

    /**
     * Il salto più grande che questa regola possa suggerire, qualunque cosa dicano i numeri.
     *
     * <p><b>Segnalato in produzione:</b> <i>"come fa a consigliare di aumentare 138 kg... in base a
     * cosa sceglie il peso?"</i>, con lo schermo che diceva <i>"il coach consiglia di salire di
     * 138,5 kg qui, dalle tue volte precedenti"</i> su distensioni sopra la testa con manubri.
     *
     * <p>Il passo era la mediana dei salti già fatti <b>e nient'altro</b>: nessun tetto, in nessun
     * punto. Bastava che due sedute dello stesso esercizio portassero carichi lontanissimi — un
     * numero battuto male, una prova, un cambio di attrezzo — perché quella distanza diventasse «il
     * passo abituale dell'atleta» e ci restasse, perché la mediana la ricalcola ogni volta sugli
     * stessi dati.
     *
     * <p>Cinque chili e non di più: in una progressione lineare il salto più grande che abbia senso
     * è cinque chili sulla parte bassa e due e mezzo sull'alta, ed è il numero che un allenatore
     * scriverebbe. Sotto c'è anche il tetto relativo qui accanto, perché cinque chili su un carico
     * da venti sono un quarto del bilanciere.
     */
    private static final BigDecimal MAX_STEP = new BigDecimal("5");

    /**
     * E mai più di un decimo del carico appena sollevato — salvo quando un decimo è meno di un passo
     * della griglia dell'atleta.
     *
     * <p>Il tetto assoluto da solo non basta: cinque chili sono un passo ragionevole su cento e un
     * salto del venticinque per cento su venti. Il tetto che conta è sempre il più stretto dei due,
     * perché un incremento è una frazione di quello che si sta già facendo.
     *
     * <p><b>Ma sotto la griglia non si scende</b> (02/11): un decimo di dodici chili sono 1,2, e un
     * manubrio da 13,2 non c'è; una pressa con la pila da cinque a trenta chili sale di cinque o non
     * sale. Fermare il consiglio lì vorrebbe dire non far mai progredire un manubrio leggero o una
     * macchina con la pila grossa — e quel passo l'atleta l'ha già fatto, perché la griglia viene dai
     * suoi carichi. Il tetto assoluto invece resta: nessuna griglia supera i cinque chili.
     */
    private static final BigDecimal MAX_FRACTION = new BigDecimal("0.10");

    /**
     * Quanto può essere grande, rispetto al carico da cui parte, un salto da cui la regola impara.
     *
     * <p>Fino al 02/11 imparava solo i salti entro il tetto del consiglio (un decimo), e un manubrio
     * da 8 a 10 o una macchina da 30 a 35 non erano salti: chi alzava così non aveva mai un passo
     * suo. Un quarto tiene i passi veri dei carichi leggeri e lascia fuori i numeri battuti male; i
     * salti oltre i cinque chili restano fuori comunque ({@link #MAX_STEP}).
     */
    private static final BigDecimal MAX_LEARNED_FRACTION = new BigDecimal("0.25");

    /**
     * Quante sedute di fila al carico di adesso, tutte con le ripetizioni chiuse, prima di salire.
     *
     * <p>Due e non una: una seduta chiusa può essere una giornata buona, due di fila sono il carico
     * che si regge. È la risposta a <i>«e non ogni volta»</i>: con una sola bastava chiudere le
     * ripetizioni per salire ogni volta. Vale anche quando la storia dice che l'atleta saliva a ogni
     * seduta, perché quella storia l'ha scritta la regola vecchia: chi accettava i suoi consigli ha
     * salti uno dietro l'altro, e impararli vorrebbe dire rifare la stessa cosa.
     */
    static final int FIRST_RAISE_AFTER = 2;

    /**
     * L'attesa più lunga che la storia possa imporre, in sedute di quell'esercizio.
     *
     * <p>Un atleta che fra un aumento e l'altro ha passato sei sedute allo stesso carico di solito
     * non stava aspettando: non chiudeva le ripetizioni. Quella pausa non è un ritmo da copiare, e
     * chi le chiude quattro volte di fila il carico lo regge.
     */
    static final int LONGEST_WAIT = 4;

    /**
     * Da questo livello in su, affaticamento o indolenzimento fermano il consiglio.
     *
     * <p>La scala del check-up va da 1 a 5 e per queste due voci alto vuol dire peggio. Quattro e
     * non cinque: a cinque l'atleta lo sa da sé che non è giornata, e il consiglio che serve
     * trattenere è quello che arriva quando si è stanchi ma non a pezzi — è lì che si carica un
     * disco in più perché «lo dice l'applicazione».
     */
    static final int TOO_TIRED = 4;

    /**
     * Le parole che dicono «manubri» nel nome di un esercizio non collegato al catalogo.
     *
     * <p>Un elenco chiuso e non una ricerca larga: mettere un bilanciere sulla griglia da due chili
     * perché il nome contiene una sigla ambigua («DB», «m.») sarebbe peggio che lasciarlo
     * sull'attrezzo sconosciuto, che impara la griglia dai carichi. Un esercizio del catalogo non
     * passa da qui: l'attrezzo lo dice il catalogo.
     */
    private static final Pattern DUMBBELL_WORDS =
            Pattern.compile("\\b(manubri|manubrio|dumbbells?)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * L'attrezzo, per come sale: è quello che decide la griglia dei carichi.
     *
     * <p>Macchina e cavo sono uno solo, perché salgono tutti e due di una pila; bilanciere e bilanciere
     * EZ anche, perché si caricano con gli stessi dischi.
     */
    public enum Kit {
        /** Sempre a passi di due chili. */
        DUMBBELL,
        /** I dischi: la griglia dalla storia, mai più larga di 2,5. */
        BARBELL,
        /** Una pila: la griglia dalla storia, o cinque se i carichi sono tutti multipli di cinque. */
        MACHINE,
        /** Quattro chili, o la griglia della storia. */
        KETTLEBELL,
        /** Non si sa: la griglia dalla storia, o mezzo chilo. */
        OTHER
    }

    /**
     * Com'è andato un esercizio in una seduta.
     *
     * @param load  la serie più pesante effettivamente spuntata, o null dove non c'è un carico
     * @param allPlannedRepsDone se <b>tutte</b> le serie previste sono state spuntate e ognuna ha
     *                           raggiunto le ripetizioni che la scheda chiedeva. Falso anche quando
     *                           la scheda le ripetizioni non le prevede: senza bersaglio non si può
     *                           dire di averlo centrato
     */
    public record Run(BigDecimal load, boolean allPlannedRepsDone) {
    }

    /**
     * Un esercizio, con tutto quello che serve per decidere.
     *
     * @param runs    com'è andato in ogni seduta, dalla più vecchia, da ogni scheda
     * @param kit     l'attrezzo
     * @param falling se l'andamento dei carichi è in calo ({@link ExerciseTrends.Trend#isFalling}): Luca, 02/11,
     *                <i>«l'abbiamo fatto apposta il trend, usiamolo anche noi»</i>. Lo stesso verdetto che legge il
     *                coach, così la freccia del carico e la sua frase non si contraddicono
     */
    public record Exercise(List<Run> runs, Kit kit, boolean falling) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Exercise {
            runs = runs == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(runs));
        }
    }

    /**
     * La settimana di scarico con le schede dell'atleta: i carichi della scheda al 70% (Luca, 02/11: <i>«lo scarico con le
     * tue schede si può fare in modo che la tua scheda con lo scarico si porta i carichi al 70%»</i>; 03/11: <i>«la scheda
     * in esecuzione deve mettere da sola i carichi al 70%»</i>). Resta dentro: all'atleta si dice «carichi più leggeri»,
     * mai il numero ({@code SecureCoachPrompt.HOW_MYONO_DECIDES}).
     */
    static final BigDecimal LIGHTER_WEEK = new BigDecimal("0.70");

    /**
     * Il carico di una serie in una settimana di scarico: il 70% del carico della scheda ({@link #LIGHTER_WEEK}), arrotondato <b>per difetto</b> alla griglia dell'attrezzo - la stessa del consiglio di
     * salire ({@link #grid}): due chili i manubri, 2,5 il bilanciere, quattro il kettlebell, una macchina il passo dei suoi
     * carichi. Per difetto perché è una settimana per scaricare: 12 kg di manubri sono 8,4, e il manubrio da 10 sarebbe
     * l'83%. Mai sotto un passo della griglia, che è il disco più piccolo, e mai sopra il carico della scheda.
     *
     * @param load il carico della serie nella scheda; null o zero tornano come sono (corpo libero, niente da togliere)
     * @param kit  l'attrezzo ({@link #kitOf})
     * @param past i carichi dell'esercizio nelle sedute passate, dalla più vecchia: da qui la griglia di una macchina
     */
    public static BigDecimal lighter(BigDecimal load, Kit kit, List<BigDecimal> past) {
        if (load == null || load.signum() <= 0) {
            return load;
        }
        List<Run> runs = new ArrayList<>();
        past.stream().filter(kg -> kg != null && kg.signum() > 0).forEach(kg -> runs.add(new Run(kg, false)));
        runs.add(new Run(load, false));
        List<BigDecimal> jumps = raisedAt(runs).stream()
                .map(i -> runs.get(i).load().subtract(runs.get(i - 1).load()))
                .toList();
        BigDecimal grid = grid(jumps, kit, runs);
        BigDecimal down = onGrid(load.multiply(LIGHTER_WEEK), grid).max(grid);
        return down.min(load).stripTrailingZeros();
    }

    /**
     * Se il check-up di giornata basta a trattenere il consiglio.
     *
     * <p>La soglia sta qui e non nel servizio che la chiama, perché è parte della regola: chi legge
     * «quando si sale di carico» deve trovare scritto anche quando non si sale.
     */
    public static boolean tooTiredToProgress(int fatigueLevel, int sorenessLevel) {
        return fatigueLevel >= TOO_TIRED || sorenessLevel >= TOO_TIRED;
    }

    /**
     * L'attrezzo di un esercizio: quello del catalogo, e senza catalogo i manubri dal nome.
     *
     * @param equipment l'attrezzo del catalogo, o null per un esercizio scritto a mano
     * @param name      il nome dell'esercizio, letto solo quando il catalogo non c'è
     */
    public static Kit kitOf(CatalogExercise.Equipment equipment, String name) {
        if (equipment == null) {
            return name != null && DUMBBELL_WORDS.matcher(name).find() ? Kit.DUMBBELL : Kit.OTHER;
        }
        return switch (equipment) {
            case DUMBBELL -> Kit.DUMBBELL;
            case BARBELL, EZ_BAR -> Kit.BARBELL;
            case MACHINE, CABLE -> Kit.MACHINE;
            case KETTLEBELL -> Kit.KETTLEBELL;
            case BODY_ONLY, BANDS, MEDICINE_BALL, EXERCISE_BALL, OTHER, NONE, RINGS, SLED, ROPE, SANDBAG -> Kit.OTHER;
        };
    }

    /**
     * L'incremento da suggerire per ogni esercizio pronto a salire.
     *
     * @param exercises per chiave (l'esercizio, o la voce di scheda), la sua storia
     * @param heldBack  vero quando il check-up dice di lasciar stare: nessun consiglio, per
     *                  nessun esercizio
     * @return per chiave i chili da aggiungere; compaiono solo gli esercizi pronti
     */
    public <K> Map<K, BigDecimal> suggestions(Map<K, Exercise> exercises, boolean heldBack) {
        if (heldBack) {
            return Map.of();
        }
        Map<K, BigDecimal> due = new LinkedHashMap<>();
        exercises.forEach((key, exercise) -> {
            BigDecimal step = raise(exercise);
            if (step != null) {
                due.put(key, step);
            }
        });
        return due;
    }

    /**
     * L'incremento per un esercizio, o null quando non è ora di salire.
     *
     * <p>Guarda <b>l'ultima seduta</b>: la doppia progressione è una domanda sul presente — le
     * ripetizioni al carico di adesso le ho chiuse tutte? — e una seduta chiusa bene tre settimane
     * fa, seguita da due andate male, non è un motivo per caricare. Poi il ritmo e l'andamento, che
     * possono solo trattenere.
     */
    private BigDecimal raise(Exercise exercise) {
        // Solo le sedute con un carico: un esercizio a corpo libero non ha niente da far salire.
        List<Run> runs = exercise.runs().stream()
                .filter(run -> run != null && run.load() != null && run.load().signum() > 0)
                .toList();
        if (runs.isEmpty() || exercise.falling()) {
            return null;
        }
        Run last = runs.get(runs.size() - 1);
        if (!last.allPlannedRepsDone()) {
            return null;
        }
        List<Integer> raisedAt = raisedAt(runs);
        if (!itIsTime(runs, raisedAt)) {
            return null;
        }
        List<BigDecimal> jumps = raisedAt.stream()
                .map(i -> runs.get(i).load().subtract(runs.get(i - 1).load()))
                .toList();
        BigDecimal grid = grid(jumps, exercise.kit(), runs);
        return capped(step(jumps, exercise.kit(), grid, runs), grid, last.load());
    }

    /**
     * Se l'atleta è al carico di adesso da abbastanza sedute.
     *
     * <p>Almeno {@value #FIRST_RAISE_AFTER} di fila, <b>tutte e due chiuse</b>: la prima volta che
     * un esercizio sale non c'è un ritmo da cui imparare, e anche dopo una giornata buona da sola non
     * basta. Poi, quando la storia ha almeno due aumenti, quante sedute passano di solito fra uno e
     * l'altro (la mediana), al più {@value #LONGEST_WAIT}: chi sale ogni tre sedute aspetta la terza.
     * <b>In sedute di quell'esercizio e non in settimane</b>: lo stesso esercizio in due schede si fa
     * due volte a settimana, e quello che adatta il muscolo sono le volte, non il calendario.
     */
    private static boolean itIsTime(List<Run> runs, List<Integer> raisedAt) {
        BigDecimal now = runs.get(runs.size() - 1).load();
        int atThisLoad = 0;
        for (int i = runs.size() - 1; i >= 0 && runs.get(i).load().compareTo(now) == 0; i--) {
            atThisLoad++;
        }
        boolean confirmed = runs.subList(Math.max(0, runs.size() - FIRST_RAISE_AFTER), runs.size()).stream()
                .allMatch(Run::allPlannedRepsDone);
        if (atThisLoad < FIRST_RAISE_AFTER || !confirmed) {
            return false;
        }
        List<Integer> gaps = new ArrayList<>();
        for (int i = 1; i < raisedAt.size(); i++) {
            gaps.add(raisedAt.get(i) - raisedAt.get(i - 1));
        }
        if (gaps.isEmpty()) {
            return true;
        }
        int usual = gaps.stream().sorted().toList().get(gaps.size() / 2);
        return atThisLoad >= Math.min(usual, LONGEST_WAIT);
    }

    /**
     * Le sedute in cui l'atleta è salito davvero, per indice nella storia.
     *
     * <p><b>Un salto fuori scala non è un salto</b> e non insegna niente: è un numero battuto male,
     * una prova, o l'esercizio che ha cambiato attrezzo sotto lo stesso nome. Contarlo vorrebbe dire
     * lasciare che una riga sbagliata decida il passo di tutte le volte successive — che è
     * esattamente come «salire di 138,5 kg» è finito su uno schermo. Fuori scala vuol dire oltre i
     * cinque chili, o oltre un quarto del carico da cui partiva ({@link #MAX_LEARNED_FRACTION}).
     */
    private static List<Integer> raisedAt(List<Run> runs) {
        List<Integer> at = new ArrayList<>();
        for (int i = 1; i < runs.size(); i++) {
            BigDecimal before = runs.get(i - 1).load();
            BigDecimal jump = runs.get(i).load().subtract(before);
            if (jump.signum() > 0 && jump.compareTo(MAX_STEP) <= 0
                    && jump.compareTo(before.multiply(MAX_LEARNED_FRACTION)) <= 0) {
                at.add(i);
            }
        }
        return at;
    }

    /**
     * La griglia dei carichi dell'atleta su questo esercizio: il passo più piccolo che il suo
     * attrezzo gli ha fatto fare.
     *
     * <p>Il massimo comun divisore dei suoi salti: una macchina salita da 40 a 45 e a 50 sta sulla
     * griglia da cinque, una salita da 41 a 43,5 su quella da 2,5. I manubri stanno sempre su quella
     * da due; un bilanciere mai su una più larga di 2,5, perché la coppia da 1,25 c'è dappertutto e
     * chi ha sempre saltato di cinque può anche saltare di 2,5; un kettlebell su una che divide
     * quattro. Mai sotto il mezzo chilo. Senza salti alle spalle, la griglia dell'attrezzo
     * ({@link #defaultStep}), e mezzo chilo per un attrezzo che non si conosce.
     */
    private static BigDecimal grid(List<BigDecimal> jumps, Kit kit, List<Run> runs) {
        if (kit == Kit.DUMBBELL) {
            return DUMBBELL_STEP;
        }
        if (jumps.isEmpty()) {
            return kit == Kit.OTHER ? MIN_STEP : defaultStep(kit, runs);
        }
        BigDecimal learnt = jumps.stream().reduce(LoadProgression::gcd).orElseThrow();
        BigDecimal bounded = switch (kit) {
            case BARBELL -> gcd(learnt, BARBELL_STEP);
            case KETTLEBELL -> gcd(learnt, KETTLEBELL_STEP);
            default -> learnt;
        };
        return bounded.max(MIN_STEP);
    }

    /**
     * Il salto da proporre: quello abituale dell'atleta, la mediana dei salti che ha già fatto —
     * <i>«lo stesso range più o meno»</i>.
     *
     * <p>Sui manubri è un multiplo di due: due, o quattro solo se la sua mediana arriva a quattro.
     * Senza nessun salto alle spalle si usa il passo dell'attrezzo ({@link #defaultStep}).
     *
     * <p>Non limita: lo fa {@link #capped}, che è l'unico punto da cui un numero esce verso
     * l'atleta. Due posti che limitano sono due posti che possono smettere di essere d'accordo.
     */
    private static BigDecimal step(List<BigDecimal> jumps, Kit kit, BigDecimal grid, List<Run> runs) {
        if (jumps.isEmpty()) {
            return defaultStep(kit, runs);
        }
        BigDecimal median = jumps.stream().sorted().toList().get(jumps.size() / 2);
        return kit == Kit.DUMBBELL ? onGrid(median, grid).max(grid) : median;
    }

    /**
     * Il passo di un attrezzo per chi non ne ha ancora fatto nessuno: due chili i manubri, 2,5 il
     * bilanciere, quattro il kettlebell; una macchina cinque se i carichi portati sono tutti multipli
     * di cinque (la pila più comune), altrimenti 2,5; e 2,5 un attrezzo che non si conosce, che è il
     * disco più comune.
     */
    private static BigDecimal defaultStep(Kit kit, List<Run> runs) {
        return switch (kit) {
            case DUMBBELL -> DUMBBELL_STEP;
            case BARBELL -> BARBELL_STEP;
            case KETTLEBELL -> KETTLEBELL_STEP;
            case MACHINE -> !runs.isEmpty() && runs.stream()
                    .allMatch(run -> run.load().remainder(STACK_STEP).signum() == 0) ? STACK_STEP : BARBELL_STEP;
            case OTHER -> DEFAULT_STEP;
        };
    }

    /**
     * Il salto più grande che si possa suggerire sopra un carico, e il consiglio ridotto a quello.
     *
     * <p>Il tetto è il <b>più stretto</b> fra i due: cinque chili, e un decimo del carico appena
     * sollevato; poi il consiglio scende sulla griglia dell'atleta. Sotto resta <b>un passo della
     * griglia</b>, perché un consiglio più piccolo del disco che l'attrezzo ha non si può caricare:
     * mezzo chilo per un attrezzo che non si conosce, due per i manubri, cinque per la pila da
     * cinque ({@link #MAX_FRACTION} dice perché il decimo lì cede).
     *
     * <p>Sta qui e non nel servizio che chiama: il tetto <b>è</b> parte della regola, e un tetto
     * scritto nel chiamante è un tetto che il secondo chiamante non avrà.
     */
    private static BigDecimal capped(BigDecimal step, BigDecimal grid, BigDecimal load) {
        BigDecimal ceiling = MAX_STEP.min(load.multiply(MAX_FRACTION));
        BigDecimal allowed = onGrid(step.min(ceiling), grid);
        return (allowed.compareTo(grid) < 0 ? grid : allowed).stripTrailingZeros();
    }

    /** Il multiplo della griglia più vicino da sotto: un consiglio non supera mai quello che il tetto permette. */
    private static BigDecimal onGrid(BigDecimal kg, BigDecimal grid) {
        return kg.divide(grid, 0, RoundingMode.FLOOR).multiply(grid);
    }

    /** Il massimo comun divisore di due carichi, al centesimo di chilo: 5 e 2,5 fanno 2,5; 2,5 e 1 fanno 0,5. */
    private static BigDecimal gcd(BigDecimal a, BigDecimal b) {
        long x = a.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        long y = b.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        return BigDecimal.valueOf(java.math.BigInteger.valueOf(x).gcd(java.math.BigInteger.valueOf(y)).longValue(), 2);
    }
}
