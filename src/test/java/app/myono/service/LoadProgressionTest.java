package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.service.LoadProgression.Exercise;
import app.myono.service.LoadProgression.Kit;
import app.myono.service.LoadProgression.Run;

/**
 * La regola che decide quando salire di carico, dichiarata come una tabella di sedute.
 *
 * <p><b>Doppia progressione</b>: si sale quando si sono completate tutte le ripetizioni previste su
 * tutte le serie previste, al carico attuale. Sostituisce la regola a cadenza — <i>"nelle ultime 9
 * volte sono salito in media ogni 5, perciò questa che è la decima deve consigliarmi di salire"</i>
 * — che guardava solo quanto tempo era passato: consigliava per scadenza, non perché l'atleta fosse
 * pronto, e un consiglio che arriva per scadenza è un consiglio che si impara a ignorare.
 *
 * <p><b>E dal 02/11 come l'atleta l'ha sempre alzato</b>: Luca, <i>«il coach consiglia quasi sempre di aumentare il
 * carico e quasi sempre di 2,5, deve guardare gli incrementi passati e consigliare lo stesso range più o meno, e non ogni
 * volta»</i>. Il passo sulla griglia del suo attrezzo (i manubri di due in due), due sedute chiuse di fila e il suo ritmo
 * prima di salire, e nessun aumento con l'andamento in calo.
 *
 * <p>Ogni prova qui sotto è un caso che una regola di prima sbagliava o non poteva vedere.
 */
class LoadProgressionTest {

    private final LoadProgression progression = new LoadProgression();
    private final UUID bench = UUID.randomUUID();

    /** Una seduta: il carico portato, e se le ripetizioni previste sono state chiuse tutte. */
    private static Run run(String load, boolean tutte) {
        return new Run(new BigDecimal(load), tutte);
    }

    /** Sedute tutte chiuse, a questi carichi. */
    private static Run[] clean(String... loads) {
        Run[] runs = new Run[loads.length];
        for (int i = 0; i < loads.length; i++) {
            runs[i] = run(loads[i], true);
        }
        return runs;
    }

    private Map<UUID, BigDecimal> verdetto(Kit kit, boolean falling, Run... runs) {
        return progression.suggestions(Map.of(bench, new Exercise(List.of(runs), kit, falling)), false);
    }

    private Map<UUID, BigDecimal> verdetto(Run... runs) {
        return verdetto(Kit.OTHER, false, runs);
    }

    @Test
    @DisplayName("chiuse tutte le ripetizioni: si sale, del passo abituale dell'atleta")
    void closingEveryRepEarnsTheRaise() {
        var due = verdetto(run("50", true), run("52.5", true), run("52.5", true));

        assertThat(due).containsKey(bench);
        assertThat(due.get(bench))
                .as("i suoi salti sono stati di 2,5: quello e' il passo")
                .isEqualByComparingTo("2.5");
    }

    /**
     * <b>Il caso che la regola vecchia sbagliava.</b> Il carico non si muove da quattro sedute, ma
     * le ripetizioni non si chiudono: prima era uno «stallo» da sbloccare con 2,5 kg, cioè si
     * consigliava di caricare a chi non stava reggendo il carico di adesso.
     */
    @Test
    @DisplayName("carico fermo ma ripetizioni non chiuse: non si sale")
    void aStallWithMissedRepsIsNotARaise() {
        var due = verdetto(run("40", false), run("40", false), run("40", false), run("40", false));

        assertThat(due).isEmpty();
    }

    /**
     * L'altro caso che sbagliava: una seduta lasciata a metà. Il carico di una seduta è la serie più
     * pesante spuntata, quindi due serie su quattro passavano per quattro su quattro — e bastava
     * che fosse passato abbastanza tempo perché il consiglio arrivasse lo stesso.
     */
    @Test
    @DisplayName("ultima seduta incompleta: non si sale, per quanto vecchio sia l'ultimo aumento")
    void anUnfinishedSessionStopsIt() {
        var due = verdetto(run("50", true), run("55", true), run("55", true), run("55", false));

        assertThat(due).isEmpty();
    }

    /** Si guarda l'ultima seduta: una chiusa bene tre settimane fa non carica il bilanciere oggi. */
    @Test
    @DisplayName("conta l'ultima seduta, non una andata bene tempo fa")
    void onlyTheLastSessionDecides() {
        assertThat(verdetto(run("60", true), run("60", true), run("60", false))).isEmpty();
        assertThat(verdetto(run("60", false), run("60", true), run("60", true))).containsKey(bench);
    }

    /**
     * <b>La prima volta si sale dopo due sedute chiuse di fila, non dopo una</b> (02/11, <i>«e non ogni volta»</i>). Una
     * seduta chiusa può essere una giornata buona; due di fila sono il carico che si regge.
     */
    @Test
    @DisplayName("senza aumenti alle spalle ne servono due di fila chiuse, allo stesso carico")
    void theFirstRaiseNeedsTwoCleanSessions() {
        assertThat(verdetto(run("30", true))).as("una sola chiusa: non ancora").isEmpty();
        assertThat(verdetto(run("30", false), run("30", true))).as("la prima non chiusa: non ancora").isEmpty();
        assertThat(verdetto(run("27.5", true), run("30", true))).as("una sola a questo carico").isEmpty();
        assertThat(verdetto(run("30", true), run("30", true)).get(bench))
                .as("due di fila: si sale, del passo predefinito")
                .isEqualByComparingTo(LoadProgression.DEFAULT_STEP);
    }

    /**
     * <b>Dopo un aumento si aspetta il ritmo dell'atleta.</b> Questo atleta sale ogni tre sedute (aumenti alla quarta e
     * alla settima): chiudere le ripetizioni alla prima e alla seconda dopo l'aumento non basta, alla terza sì.
     */
    @Test
    @DisplayName("dopo un aumento il prossimo aspetta quante sedute l'atleta aspetta di solito")
    void theNextRaiseWaitsTheUsualGap() {
        Run[] base = clean("50", "50", "50", "52.5", "52.5", "52.5", "55");
        assertThat(verdetto(base)).as("una seduta a 55").isEmpty();
        assertThat(verdetto(clean("50", "50", "50", "52.5", "52.5", "52.5", "55", "55")))
                .as("due sedute a 55: lui ne fa tre").isEmpty();
        assertThat(verdetto(clean("50", "50", "50", "52.5", "52.5", "52.5", "55", "55", "55")).get(bench))
                .as("la terza: si sale, del suo passo").isEqualByComparingTo("2.5");
    }

    /**
     * <b>Il ritmo imparato ha un tetto</b>: chi in passato è rimasto sei sedute allo stesso carico non chiudeva le
     * ripetizioni, e quella pausa non si copia. Quattro sedute chiuse di fila bastano sempre.
     */
    @Test
    @DisplayName("l'attesa imparata dalla storia non supera quattro sedute")
    void theWaitHasACeiling() {
        Run[] history = clean("40", "40", "40", "40", "40", "40", "42.5", "42.5", "42.5", "42.5", "42.5", "42.5",
                "45", "45", "45", "45");
        assertThat(verdetto(history).get(bench)).isEqualByComparingTo("2.5");
    }

    /**
     * <b>Chi accettava ogni consiglio della regola vecchia ha salti uno dietro l'altro</b>, e impararli vorrebbe dire
     * salire ancora ogni volta: due sedute di fila servono comunque.
     */
    @Test
    @DisplayName("una storia di aumenti a ogni seduta non fa salire a ogni seduta")
    void aRaiseEverySessionIsNotLearnt() {
        assertThat(verdetto(clean("50", "52.5", "55", "57.5"))).isEmpty();
        assertThat(verdetto(clean("50", "52.5", "55", "57.5", "57.5")).get(bench)).isEqualByComparingTo("2.5");
    }

    /**
     * <b>L'andamento in calo trattiene</b> (Luca: <i>«l'abbiamo fatto apposta il trend, usiamolo anche noi»</i>): lo
     * stesso verdetto di {@link ExerciseTrends} che legge il coach, che guarda anche le ripetizioni.
     */
    @Test
    @DisplayName("andamento in calo: non si sale, anche con le ripetizioni chiuse")
    void aFallingTrendHoldsItBack() {
        assertThat(verdetto(Kit.OTHER, true, clean("60", "60", "60"))).isEmpty();
        assertThat(verdetto(Kit.OTHER, false, clean("60", "60", "60"))).containsKey(bench);
    }

    /** Il passo è la mediana dei salti fatti davvero: chi sale di 5 alla volta sale di 5. */
    @Test
    @DisplayName("il passo e' quello abituale dell'atleta, non un numero deciso qui")
    void theStepIsTheAthletesOwn() {
        var due = verdetto(clean("60", "60", "65", "65", "70", "70"));

        assertThat(due.get(bench)).isEqualByComparingTo("5");
    }

    /**
     * <b>I manubri salgono di due chili</b> (Luca: <i>«i manubri devono sempre incrementare di 2kg»</i>). Prima il passo
     * di partenza era 2,5 e l'arrotondamento al mezzo chilo: 14,5 kg di manubrio, che non esiste.
     */
    @Test
    @DisplayName("manubri: due chili, di partenza e dalla storia")
    void dumbbellsStepByTwo() {
        assertThat(verdetto(Kit.DUMBBELL, false, clean("12", "12")).get(bench))
                .as("senza storia: due, anche se un decimo di 12 e' 1,2").isEqualByComparingTo("2");
        assertThat(verdetto(Kit.DUMBBELL, false, clean("10", "10", "12", "12", "14", "14")).get(bench))
                .as("salito di due in due: due").isEqualByComparingTo("2");
        assertThat(verdetto(Kit.DUMBBELL, false, clean("20", "20", "22.5", "22.5", "25", "25")).get(bench))
                .as("salti da 2,5 battuti su un manubrio: la griglia resta quella da due").isEqualByComparingTo("2");
        assertThat(verdetto(Kit.DUMBBELL, false, clean("40", "40", "44", "44", "48", "48")).get(bench))
                .as("chi ha sempre saltato di quattro, su manubri pesanti: quattro").isEqualByComparingTo("4");
        assertThat(verdetto(Kit.DUMBBELL, false, clean("26", "26", "30", "30", "34", "34")).get(bench))
                .as("quattro, ma un decimo di 34 e' 3,4: si scende sulla griglia, a due").isEqualByComparingTo("2");
    }

    /** I manubri si riconoscono dal catalogo, e senza catalogo da un elenco chiuso di parole nel nome. */
    @Test
    @DisplayName("l'attrezzo: il catalogo, e senza catalogo «manubri» nel nome")
    void theKitComesFromTheCatalogueOrTheName() {
        assertThat(LoadProgression.kitOf(CatalogExercise.Equipment.DUMBBELL, "Panca")).isEqualTo(Kit.DUMBBELL);
        assertThat(LoadProgression.kitOf(CatalogExercise.Equipment.BARBELL, "Panca con manubri"))
                .as("il catalogo vince sul nome").isEqualTo(Kit.BARBELL);
        assertThat(LoadProgression.kitOf(CatalogExercise.Equipment.CABLE, "Croci ai cavi")).isEqualTo(Kit.MACHINE);
        assertThat(LoadProgression.kitOf(null, "Curl con manubri")).isEqualTo(Kit.DUMBBELL);
        assertThat(LoadProgression.kitOf(null, "Distensioni col Manubrio")).isEqualTo(Kit.DUMBBELL);
        assertThat(LoadProgression.kitOf(null, "Dumbbell row")).isEqualTo(Kit.DUMBBELL);
        assertThat(LoadProgression.kitOf(null, "DB press")).as("una sigla ambigua non basta").isEqualTo(Kit.OTHER);
        assertThat(LoadProgression.kitOf(null, null)).isEqualTo(Kit.OTHER);
    }

    /** Una macchina con la pila da cinque sale di cinque: la griglia viene dai suoi carichi. */
    @Test
    @DisplayName("macchina salita di cinque in cinque: cinque")
    void aMachineWithFiveKiloPlatesStepsByFive() {
        assertThat(verdetto(Kit.MACHINE, false, clean("40", "40", "45", "45", "50", "50")).get(bench))
                .isEqualByComparingTo("5");
        assertThat(verdetto(Kit.MACHINE, false, clean("40", "40")).get(bench))
                .as("senza storia, carichi multipli di cinque: la pila da cinque").isEqualByComparingTo("5");
        assertThat(verdetto(Kit.MACHINE, false, clean("41", "41")).get(bench))
                .as("senza storia, un carico che non sta sulla pila da cinque: 2,5").isEqualByComparingTo("2.5");
    }

    /**
     * <b>Il decimo cede alla griglia</b>: un decimo di 35 kg è 3,5, ma la pila sale di cinque o non sale. Sotto un passo
     * della griglia non si scende, perché quel disco non esiste e l'atleta quel salto l'ha già fatto.
     */
    @Test
    @DisplayName("macchina leggera con la pila da cinque: cinque, anche oltre il decimo del carico")
    void onALightMachineTheGridBeatsTheTenth() {
        assertThat(verdetto(Kit.MACHINE, false, clean("25", "25", "30", "30", "35", "35")).get(bench))
                .isEqualByComparingTo("5");
    }

    /** Una macchina salita da 41 a 43,5 sta sulla griglia da 2,5. */
    @Test
    @DisplayName("macchina salita di 2,5: 2,5")
    void aMachineWithHalfStepsStepsByTwoAndAHalf() {
        assertThat(verdetto(Kit.MACHINE, false, clean("41", "41", "43.5", "43.5", "46", "46")).get(bench))
                .isEqualByComparingTo("2.5");
    }

    /** Un bilanciere salito di 2,5 sale di 2,5; e uno salito di cinque, su un carico leggero, scende a 2,5. */
    @Test
    @DisplayName("bilanciere: il suo passo, e mai una griglia piu' larga di 2,5")
    void aBarbellStepsByTwoAndAHalf() {
        assertThat(verdetto(Kit.BARBELL, false, clean("60", "60", "62.5", "62.5", "65", "65")).get(bench))
                .isEqualByComparingTo("2.5");
        assertThat(verdetto(Kit.BARBELL, false, clean("20", "20", "25", "25", "30", "30")).get(bench))
                .as("saliva di cinque, ma un decimo di 30 e' 3: la coppia da 1,25 c'e', quindi 2,5")
                .isEqualByComparingTo("2.5");
        assertThat(verdetto(Kit.KETTLEBELL, false, clean("16", "16")).get(bench))
                .as("kettlebell senza storia: quattro").isEqualByComparingTo("4");
    }

    /**
     * <b>Il caso che è finito su uno schermo.</b> <i>"Come fa a consigliare di aumentare 138 kg...
     * in base a cosa sceglie il peso?"</i> — sopra a distensioni con manubri, con scritto <i>"il
     * coach consiglia di salire di 138,5 kg qui, dalle tue volte precedenti"</i>.
     *
     * <p>Il passo era la mediana dei salti già fatti e nient'altro: nessun tetto, in nessun punto.
     * Due sedute con carichi lontanissimi — un numero battuto male, una prova, un cambio di attrezzo
     * sotto lo stesso nome — e quella distanza diventava «il passo abituale dell'atleta», per
     * sempre, perché la mediana la si ricalcola ogni volta sugli stessi dati.
     */
    @Test
    @DisplayName("un salto assurdo nella storia non diventa il passo abituale")
    void anAbsurdJumpInTheHistoryIsNotAHabit() {
        var due = verdetto(clean("9", "147.5", "288.5", "288.5"));

        // Due e mezzo, non cinque: nessuno dei due salti e' in scala, quindi la mediana resta senza
        // niente da cui imparare e si torna al passo predefinito. Il tetto poi non ha nemmeno da
        // mordere - ed e' la risposta giusta, perche' di quella storia non si puo' dedurre nessuna
        // abitudine.
        assertThat(due.get(bench))
                .as("mai 138,5: quei salti non sono passi, e non insegnano niente alla mediana")
                .isEqualByComparingTo(LoadProgression.DEFAULT_STEP);
    }

    /**
     * <b>Il tetto è il più stretto fra i due</b>, e su un carico piccolo quello che morde è il
     * relativo: cinque chili sono un passo ragionevole su cento e un salto del venticinque per
     * cento su venti.
     */
    @Test
    @DisplayName("su un carico piccolo il tetto e' un decimo del carico, non i cinque chili")
    void onALightLoadTheCapIsRelative() {
        // Un attrezzo che non si conosce, senza salti: il passo predefinito, che passa sotto il tetto
        // relativo e scende sulla griglia del mezzo chilo.
        var due = verdetto(run("20", true), run("20", true));

        assertThat(due.get(bench))
                .as("due chili: un decimo di venti, non i due e mezzo predefiniti")
                .isEqualByComparingTo("2");
    }

    /**
     * <b>E il minimo resta il minimo.</b> Un decimo di tre chili è trecento grammi, che non è un
     * consiglio: mezzo chilo è il disco più piccolo che esista in palestra, e sotto quello non si
     * può salire nemmeno volendo.
     */
    @Test
    @DisplayName("sotto il mezzo chilo il consiglio resta mezzo chilo")
    void theFloorHolds() {
        assertThat(verdetto(clean("3", "3")).get(bench)).isEqualByComparingTo("0.5");
    }

    /**
     * <b>Un salto normale resta quello dell'atleta.</b> Il tetto serve a fermare l'assurdo, non a
     * sostituire l'abitudine: chi sale di un chilo alla volta continua a salire di un chilo.
     */
    @Test
    @DisplayName("il tetto non tocca chi sale poco alla volta")
    void theCapLeavesSmallStepsAlone() {
        var due = verdetto(clean("60", "60", "61", "61", "62", "62"));

        assertThat(due.get(bench)).isEqualByComparingTo("1");
    }

    /**
     * <b>Quello che l'atleta legge è il passo vero</b>: «Il coach consiglia di salire di 2 kg», non di 2,5 né di «2,0».
     * La frase prende il numero da {@link WorkoutExerciseLogView#coachRaiseLabel}, che scrive quello che la regola dà.
     */
    @Test
    @DisplayName("la frase e il segno dicono il passo vero: 2 per i manubri")
    void theLabelSaysTheRealStep() {
        BigDecimal step = verdetto(Kit.DUMBBELL, false, clean("10", "10", "12", "12")).get(bench);
        WorkoutExerciseLogView view = new WorkoutExerciseLogView(UUID.randomUUID(), "Curl con manubri", null, false,
                step, true, List.of());

        assertThat(view.coachRaiseLabel(Locale.ITALIAN)).isEqualTo("2");
        assertThat(new WorkoutExerciseLogView(UUID.randomUUID(), "Panca", null, false,
                verdetto(Kit.BARBELL, false, clean("60", "60")).get(bench), true, List.of())
                .coachRaiseLabel(Locale.ITALIAN)).isEqualTo("2,5");
    }

    /**
     * <b>Il veto del check-up.</b> Stanco o indolenzito vuol dire nessun consiglio, per nessun
     * esercizio: è il caso in cui si carica un disco in più «perché lo dice l'applicazione».
     */
    @Test
    @DisplayName("il check-up dice stanco: nessun consiglio, nemmeno dove le ripetizioni sono chiuse")
    void theCheckInCanHoldEverythingBack() {
        var due = progression.suggestions(
                Map.of(bench, new Exercise(List.of(clean("50", "50")), Kit.OTHER, false)), true);

        assertThat(due).isEmpty();
    }

    /** La soglia sta nella regola, e vale per tutte e due le voci che parlano di fatica. */
    @Test
    @DisplayName("quattro su cinque di fatica o indolenzimento bastano a trattenere")
    void fourOutOfFiveIsEnoughToHoldBack() {
        assertThat(LoadProgression.tooTiredToProgress(4, 1)).isTrue();
        assertThat(LoadProgression.tooTiredToProgress(1, 4)).isTrue();
        assertThat(LoadProgression.tooTiredToProgress(3, 3))
                .as("stanchezza media non e' un veto: quasi ogni giorno di allenamento lo sarebbe")
                .isFalse();
    }

    /** Un esercizio senza carico — a corpo libero — non ha niente da far salire. */
    @Test
    @DisplayName("senza carico non c'e' niente da consigliare")
    void noLoadNoSuggestion() {
        assertThat(verdetto(new Run(null, true), new Run(null, true))).isEmpty();
    }

    /** Nessuna seduta, nessun consiglio: il caso della scheda appena creata. */
    @Test
    @DisplayName("senza storia non si dice niente")
    void noHistoryNoSuggestion() {
        assertThat(progression.suggestions(Map.of(), false)).isEmpty();
        assertThat(verdetto()).isEmpty();
    }
}
