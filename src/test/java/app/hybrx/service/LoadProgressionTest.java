package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.service.LoadProgression.Run;

/**
 * La regola che decide quando salire di carico, dichiarata come una tabella di sedute.
 *
 * <p><b>Doppia progressione</b>: si sale quando si sono completate tutte le ripetizioni previste su
 * tutte le serie previste, al carico attuale. Sostituisce la regola a cadenza — <i>"nelle ultime 9
 * volte sono salito in media ogni 5, perciò questa che è la decima deve consigliarmi di salire"</i>
 * — che guardava solo quanto tempo era passato: consigliava per scadenza, non perché l'atleta fosse
 * pronto, e un consiglio che arriva per scadenza è un consiglio che si impara a ignorare.
 *
 * <p>Ogni prova qui sotto è un caso che la regola vecchia sbagliava o non poteva vedere.
 */
class LoadProgressionTest {

    private final LoadProgression progression = new LoadProgression();
    private final UUID bench = UUID.randomUUID();

    /** Una seduta: il carico portato, e se le ripetizioni previste sono state chiuse tutte. */
    private static Run run(String load, boolean tutte) {
        return new Run(new BigDecimal(load), tutte);
    }

    private List<Map<UUID, Run>> history(Run... runs) {
        List<Map<UUID, Run>> sessions = new ArrayList<>();
        for (Run run : runs) {
            sessions.add(Map.of(bench, run));
        }
        return sessions;
    }

    private Map<UUID, BigDecimal> verdetto(Run... runs) {
        return progression.suggestions(history(runs), false);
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
        assertThat(verdetto(run("60", true), run("60", false))).isEmpty();
        assertThat(verdetto(run("60", false), run("60", true))).containsKey(bench);
    }

    /** La prima volta che un esercizio chiude tutto: nessun salto alle spalle, quindi 2,5. */
    @Test
    @DisplayName("senza salti passati si usa il passo predefinito")
    void withoutHistoryItUsesTheDefaultStep() {
        assertThat(verdetto(run("30", true)).get(bench))
                .isEqualByComparingTo(LoadProgression.DEFAULT_STEP);
    }

    /** Il passo è la mediana dei salti fatti davvero: chi sale di 5 alla volta sale di 5. */
    @Test
    @DisplayName("il passo e' quello abituale dell'atleta, non un numero deciso qui")
    void theStepIsTheAthletesOwn() {
        var due = verdetto(run("60", true), run("65", true), run("70", true));

        assertThat(due.get(bench)).isEqualByComparingTo("5");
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
        var due = verdetto(run("9", true), run("147.5", true), run("288.5", true));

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
        // Salti da 10 kg su carichi da 20: fuori scala per quel carico, quindi la mediana non li
        // impara e resta il passo predefinito - che a sua volta passa sotto il tetto relativo.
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
        assertThat(verdetto(run("3", true)).get(bench)).isEqualByComparingTo("0.5");
    }

    /**
     * <b>Un salto normale resta quello dell'atleta.</b> Il tetto serve a fermare l'assurdo, non a
     * sostituire l'abitudine: chi sale di un chilo alla volta continua a salire di un chilo.
     */
    @Test
    @DisplayName("il tetto non tocca chi sale poco alla volta")
    void theCapLeavesSmallStepsAlone() {
        var due = verdetto(run("60", true), run("61", true), run("62", true));

        assertThat(due.get(bench)).isEqualByComparingTo("1");
    }

    /**
     * <b>Il veto del check-up.</b> Stanco o indolenzito vuol dire nessun consiglio, per nessun
     * esercizio: è il caso in cui si carica un disco in più «perché lo dice l'applicazione».
     */
    @Test
    @DisplayName("il check-up dice stanco: nessun consiglio, nemmeno dove le ripetizioni sono chiuse")
    void theCheckInCanHoldEverythingBack() {
        var due = progression.suggestions(
                history(run("50", true), run("50", true)), true);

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
        List<Map<UUID, Run>> storia = List.of(
                Map.of(bench, new Run(null, true)),
                Map.of(bench, new Run(null, true)));

        assertThat(progression.suggestions(storia, false)).isEmpty();
    }

    /** Nessuna seduta, nessun consiglio: il caso della scheda appena creata. */
    @Test
    @DisplayName("senza storia non si dice niente")
    void noHistoryNoSuggestion() {
        assertThat(progression.suggestions(List.of(), false)).isEmpty();
    }
}
