package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CalorieBalance;

/**
 * Il coach conta anche quello che l'allenamento è costato.
 *
 * <p>Riportato con uno screenshot del riquadro nutrizionale: <i>«Hai consumato finora 1900 kcal,
 * rimanendo a 100 kcal dal tuo obiettivo di 2000 kcal»</i>, con 391 kcal bruciate quel giorno e
 * scritte sulla carta venti pixel più su. <i>«Il coach deve considerare anche le calorie bruciate
 * con allenamenti vari.»</i>
 *
 * <p>La causa non era che il dato mancasse — la riga «Burned in training today» arrivava già — ma
 * che il prompt consegnava due numeri e lasciava al modello la sottrazione. È la regola di
 * {@code AthleteMoment} vista dal lato che costa di più: <b>un numero che il modello deve ricavare
 * è un numero che il modello sbaglia</b>, e lo sbaglia con sicurezza.
 */
class TheCoachCountsWhatTrainingCostTest {

    @Test
    @DisplayName("quanto può mangiare e quanto resta arrivano già fatti")
    void theSubtractionIsHandedOver() {
        StringBuilder text = new StringBuilder();
        EnergyBalanceFacts.appendTo(text, new CalorieBalance(1900, 391, 0), true, 2000, false);
        String block = text.toString();

        assertThat(block).as("quello che ha mangiato").contains("1900");
        assertThat(block).as("quello che gli e' costato allenarsi").contains("391");
        assertThat(block).as("quanto può mangiare oggi, fatto qui e non dal modello")
                .contains("That is 391 kcal beyond the movement their 2000 kcal target already holds, so today they can eat 2391 kcal.");
        assertThat(block).as("e quanto resta").contains("That leaves 491 kcal to eat.");
        assertThat(block).as("con l'istruzione di usarlo, o i numeri restano lì senza che serva a nulla")
                .contains("use the \"leaves\" (or \"over\") figure as it is")
                .contains("Never take the calories burned off what was eaten");
    }

    /** The movement the target already holds is not given back twice (30/12). */
    @Test
    @DisplayName("il movimento che l'obiettivo contiene già non alza niente, e il blocco lo dice")
    void theMovementOfAnOrdinaryDayIsAlreadyInside() {
        StringBuilder text = new StringBuilder();
        EnergyBalanceFacts.appendTo(text, new CalorieBalance(1900, 391, 500), true, 2000, true);

        assertThat(text.toString()).contains("Their 2000 kcal target already holds this movement: nothing is added to it.")
                .contains("That leaves 100 kcal to eat.").doesNotContain("beyond the movement");
    }

    /**
     * Sopra al bersaglio la differenza si dice al contrario.
     *
     * <p>Senza, la frase diventa «restano -150 kcal», che è un modo di dire «ne hai mangiate 150 di
     * troppo» che nessuno usa parlando. Il segno è aritmetica, quindi si fa qui.
     */
    @Test
    @DisplayName("oltre il bersaglio, la frase gira")
    void overTheTargetReadsTheOtherWay() {
        StringBuilder text = new StringBuilder();
        EnergyBalanceFacts.appendTo(text, new CalorieBalance(2500, 350, 0), false, 2000, false);

        assertThat(text.toString())
                .as("2500 su 2350 sono 150 oltre, non -150 che restano")
                .contains("That is 150 kcal over.")
                .doesNotContain("leaves -");
    }

    /**
     * Una stima e una misura non sono la stessa cosa, e il coach deve poterlo dire.
     *
     * <p>Senza dispositivo la spesa viene da MET, durata e peso: un ordine di grandezza. Presentata
     * come misurata, diventa un numero su cui l'atleta costruisce una cena.
     */
    @Test
    @DisplayName("una spesa stimata e' dichiarata come tale")
    void anEstimateSaysSo() {
        StringBuilder measured = new StringBuilder();
        EnergyBalanceFacts.appendTo(measured, new CalorieBalance(1000, 400, 0), true, null, false);
        StringBuilder guessed = new StringBuilder();
        EnergyBalanceFacts.appendTo(guessed, new CalorieBalance(1000, 400, 0), false, null, false);

        assertThat(measured.toString()).contains("(measured)");
        assertThat(guessed.toString()).contains("(our estimate)");
    }

    /**
     * Senza bersaglio non si inventa una distanza.
     *
     * <p>Il tetto viene dal profilo, e un profilo senza peso non ne sostiene uno: la carta lo dice
     * per esteso invece di stimarlo, e il prompt fa lo stesso.
     */
    @Test
    @DisplayName("senza un tetto, niente riga sul tetto")
    void noTargetNoGap() {
        StringBuilder text = new StringBuilder();
        EnergyBalanceFacts.appendTo(text, new CalorieBalance(1900, 391, 0), true, null, false);

        assertThat(text.toString())
                .contains("Burned in training today: 391 kcal")
                .doesNotContain("kcal target").doesNotContain("to eat.\n");
    }

    /**
     * Un giorno senza allenamento non ha un bilancio da spiegare.
     *
     * <p>Non «zero bruciate»: tre righe che dicono zero sono tre righe pagate a ogni chiamata per
     * non dire niente. È la stessa condizione che decide la forma della carta.
     */
    @Test
    @DisplayName("niente allenamento, niente blocco")
    void nothingBurnedIsNoBlock() {
        StringBuilder text = new StringBuilder();
        EnergyBalanceFacts.appendTo(text, new CalorieBalance(1900, 0, 0), true, 2000, false);
        EnergyBalanceFacts.appendSpendOnly(text, 0, true, false);

        assertThat(text.toString()).isEmpty();
    }

    /**
     * Il limite è scritto ogni volta, in tutte e due le forme del blocco.
     *
     * <p>Questa applicazione vede l'allenamento e nient'altro — niente metabolismo basale, niente
     * giornata fuori. Una spesa parziale presentata come totale, accanto a quello che si è
     * mangiato, viene letta come un permesso. Vedi {@code DailyEnergy}, dove la stessa scelta è
     * spiegata per esteso.
     */
    @Test
    @DisplayName("il blocco dice sempre che vede solo l'allenamento")
    void theLimitIsAlwaysStated() {
        StringBuilder full = new StringBuilder();
        EnergyBalanceFacts.appendTo(full, new CalorieBalance(1900, 391, 0), true, 2000, false);
        StringBuilder spendOnly = new StringBuilder();
        EnergyBalanceFacts.appendSpendOnly(spendOnly, 391, true, false);

        for (String block : new String[] {full.toString(), spendOnly.toString()}) {
            assertThat(block)
                    .as("senza questa riga, una spesa parziale diventa il totale della giornata")
                    .contains("Training only")
                    .contains("never present any of these figures as the athlete's total");
        }
    }

    /**
     * E arriva a tutte e due le superfici.
     *
     * <p>Un blocco scritto dentro a un servizio raggiunge quella superficie e nessun'altra. Qui era
     * già successo: le caselle della dashboard sapevano le calorie bruciate e la chat no, quindi
     * alla domanda «quanto posso ancora mangiare?» il coach rispondeva con un conto diverso da
     * quello stampato sulla carta, nello stesso minuto. Il controllo è sulla chiamata, che è un
     * fatto sulla sorgente.
     */
    @Test
    @DisplayName("lo ricevono sia le caselle sia la chat")
    void everyCoachGetsIt() throws IOException {
        for (String service : new String[] {"DashboardCommentService", "ChatService"}) {
            String source = Files.readString(
                    Path.of("src/main/java/app/myono/service/" + service + ".java"),
                    StandardCharsets.UTF_8);
            assertThat(source)
                    .as("%s deve chiamare il blocco condiviso, non scriversene uno suo", service)
                    .contains("EnergyBalanceFacts.appendTo(");
        }
    }
}
