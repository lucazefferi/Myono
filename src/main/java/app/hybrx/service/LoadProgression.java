package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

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
 * <p>Funzione pura della storia dei carichi: prende, per ogni seduta passata dalla più vecchia, cosa
 * ha portato ogni esercizio e se le ripetizioni previste sono state chiuse, e restituisce
 * l'incremento per quelli che sono pronti. Tenerla libera dalle entità dell'allenamento è ciò che
 * permette a {@code LoadProgressionTest} di dichiarare una storia come una tabella di numeri.
 */
@Service
public class LoadProgression {

    /** Il salto da suggerire quando l'atleta non ne ha ancora fatto nessuno da cui imparare. */
    static final BigDecimal DEFAULT_STEP = new BigDecimal("2.5");

    /** Il suggerimento più piccolo che valga la pena fare; sotto, diventa questo. */
    private static final BigDecimal MIN_STEP = new BigDecimal("0.5");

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
     * E mai più di un decimo del carico appena sollevato.
     *
     * <p>Il tetto assoluto da solo non basta: cinque chili sono un passo ragionevole su cento e un
     * salto del venticinque per cento su venti. Il tetto che conta è sempre il più stretto dei due,
     * perché un incremento è una frazione di quello che si sta già facendo.
     */
    private static final BigDecimal MAX_FRACTION = new BigDecimal("0.10");

    /** I suggerimenti si arrotondano a questo, il passo più piccolo che i dischi consentono. */
    private static final BigDecimal ROUND_TO = new BigDecimal("0.5");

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
     * Se il check-up di giornata basta a trattenere il consiglio.
     *
     * <p>La soglia sta qui e non nel servizio che la chiama, perché è parte della regola: chi legge
     * «quando si sale di carico» deve trovare scritto anche quando non si sale.
     */
    public static boolean tooTiredToProgress(int fatigueLevel, int sorenessLevel) {
        return fatigueLevel >= TOO_TIRED || sorenessLevel >= TOO_TIRED;
    }

    /**
     * L'incremento da suggerire per ogni esercizio pronto a salire.
     *
     * @param runsPerSession una mappa per ogni seduta passata, dalla più vecchia, da voce di scheda
     *                       a com'è andata; un esercizio non allenato in una seduta semplicemente
     *                       non è una chiave
     * @param heldBack       vero quando il check-up dice di lasciar stare: nessun consiglio, per
     *                       nessun esercizio
     * @return voce di scheda ai chili da aggiungere; compaiono solo gli esercizi pronti
     */
    public Map<UUID, BigDecimal> suggestions(List<Map<UUID, Run>> runsPerSession, boolean heldBack) {
        if (heldBack) {
            return Map.of();
        }

        // La storia di ogni esercizio, in ordine, fra le sedute in cui compare con un carico.
        Map<UUID, List<Run>> byExercise = new LinkedHashMap<>();
        for (Map<UUID, Run> session : runsPerSession) {
            session.forEach((exerciseId, run) -> {
                if (run != null && run.load() != null && run.load().signum() > 0) {
                    byExercise.computeIfAbsent(exerciseId, id -> new ArrayList<>()).add(run);
                }
            });
        }

        Map<UUID, BigDecimal> due = new LinkedHashMap<>();
        byExercise.forEach((exerciseId, runs) -> {
            BigDecimal step = suggestFor(runs);
            if (step != null) {
                due.put(exerciseId, step);
            }
        });
        return due;
    }

    /**
     * L'incremento per la storia di un esercizio, o null quando non è ora di salire.
     *
     * <p>Guarda <b>l'ultima seduta</b>: la doppia progressione è una domanda sul presente — le
     * ripetizioni al carico di adesso le ho chiuse tutte? — e una seduta chiusa bene tre settimane
     * fa, seguita da due andate male, non è un motivo per caricare.
     */
    private BigDecimal suggestFor(List<Run> runs) {
        Run last = runs.get(runs.size() - 1);
        if (!last.allPlannedRepsDone()) {
            return null;
        }
        return capped(habitualJump(jumps(runs)), last.load());
    }

    /**
     * Il salto più grande che si possa suggerire sopra un carico, e il consiglio ridotto a quello.
     *
     * <p>Il tetto è il <b>più stretto</b> fra i due: cinque chili, e un decimo del carico appena
     * sollevato. Sotto resta il minimo, perché un consiglio di alzare meno di mezzo chilo non è un
     * consiglio — mezzo chilo è il disco più piccolo che esista in palestra.
     *
     * <p>Sta qui e non nel servizio che chiama: il tetto <b>è</b> parte della regola, e un tetto
     * scritto nel chiamante è un tetto che il secondo chiamante non avrà.
     */
    private static BigDecimal capped(BigDecimal step, BigDecimal load) {
        BigDecimal ceiling = MAX_STEP.min(load.multiply(MAX_FRACTION));
        BigDecimal allowed = step.min(ceiling);
        BigDecimal rounded = allowed.divide(ROUND_TO, 0, RoundingMode.HALF_UP).multiply(ROUND_TO);
        return rounded.compareTo(MIN_STEP) < 0 ? MIN_STEP : rounded;
    }

    /**
     * I salti di carico che l'atleta ha fatto davvero, nell'ordine in cui li ha fatti.
     *
     * <p><b>Un salto oltre il tetto non è un salto</b> e non insegna niente alla mediana: è un
     * numero battuto male, una prova, o l'esercizio che ha cambiato attrezzo sotto lo stesso nome.
     * Contarlo vorrebbe dire lasciare che una riga sbagliata decida il passo di tutte le volte
     * successive — che è esattamente come «salire di 138,5 kg» è finito su uno schermo.
     */
    private static List<BigDecimal> jumps(List<Run> runs) {
        List<BigDecimal> jumps = new ArrayList<>();
        for (int i = 1; i < runs.size(); i++) {
            BigDecimal before = runs.get(i - 1).load();
            BigDecimal now = runs.get(i).load();
            if (now.compareTo(before) <= 0) {
                continue;
            }
            BigDecimal jump = now.subtract(before);
            if (jump.compareTo(MAX_STEP.min(now.multiply(MAX_FRACTION))) <= 0) {
                jumps.add(jump);
            }
        }
        return jumps;
    }

    /**
     * Il passo abituale dell'atleta: la mediana dei salti che ha già fatto.
     *
     * <p>Senza nessun salto alle spalle — la prima volta che un esercizio chiude tutte le
     * ripetizioni, o quando gli unici salti registrati erano fuori scala — si usa il passo
     * predefinito: due chili e mezzo, che è il disco più comune.
     *
     * <p>Non arrotonda e non limita: lo fa {@link #capped}, che è l'unico punto da cui un numero
     * esce verso l'atleta. Due posti che arrotondano sono due posti che possono smettere di essere
     * d'accordo.
     */
    private BigDecimal habitualJump(List<BigDecimal> jumps) {
        if (jumps.isEmpty()) {
            return DEFAULT_STEP;
        }
        List<BigDecimal> sorted = jumps.stream().sorted().toList();
        return sorted.get(sorted.size() / 2);
    }
}
