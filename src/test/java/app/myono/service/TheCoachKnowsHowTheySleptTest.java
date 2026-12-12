package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.HealthSleepView;
import app.myono.dto.HealthStepsView;

/**
 * Il sonno misurato e i passi arrivano al coach, e con i conti già fatti.
 *
 * <p>Erano <i>mostrati e basta</i> — una tabella in Connessioni, una casella sulla home — e il
 * coach non li vedeva: conosceva il sonno <b>dichiarato</b> nel check-up e nient'altro. Era una
 * decisione aperta e scritta, chiusa così: sono i due fatti che nessun altro blocco del prompt può
 * dedurre, e <i>«hai dormito 5h40 per tre notti»</i> cambia cosa dire su una settimana carica.
 *
 * <p>Le medie, le ore e i minuti si calcolano in Java: è la regola di {@code AthleteMoment}, e una
 * media sbagliata detta con sicurezza è peggio di un dato assente.
 */
class TheCoachKnowsHowTheySleptTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 9, 21);

    private static HealthSleepView notte(LocalDate day, int minutes, String provider) {
        return new HealthSleepView(provider, day, "Europe/Rome", minutes);
    }

    private static HealthStepsView giorno(LocalDate day, int steps, String provider) {
        return new HealthStepsView(provider, day, "Europe/Rome", steps);
    }

    private static String blocco(List<HealthSleepView> nights, List<HealthStepsView> days) {
        StringBuilder text = new StringBuilder();
        RecoveryFacts.appendTo(text, nights, days, OGGI);
        return text.toString();
    }

    /**
     * Resting heart rate and HRV (09/12): the latest day and the average on how many days, computed in Java; HRV from one
     * provider only, because SDNN and RMSSD are not one measure; and the reading rule only when the lines are there.
     */
    @Test
    @DisplayName("il battito a riposo e la HRV con la media, e la HRV di un fornitore solo")
    void theHeartIsSaidWithItsAverage() {
        StringBuilder text = new StringBuilder();
        RecoveryFacts.appendTo(text, List.of(), List.of(), List.of(
                new app.myono.dto.HealthHeartView("HEALTHKIT", OGGI, 50, 60),
                new app.myono.dto.HealthHeartView("HEALTHKIT", OGGI.minusDays(1), 54, 40),
                new app.myono.dto.HealthHeartView("HEALTH_CONNECT", OGGI.minusDays(2), 58, 20)), OGGI);

        assertThat(text.toString())
                .contains("- Resting heart rate, today: 50 bpm; average 54 bpm over 3 of the last 7 days")
                .contains("- HRV (SDNN), today: 60 ms; average 50 ms over 2 of the last 7 days")
                .contains(RecoveryFacts.HEART_INSTRUCTIONS);

        StringBuilder without = new StringBuilder();
        RecoveryFacts.appendTo(without, List.of(notte(OGGI, 400, "HEALTHKIT")), List.of(), List.of(), OGGI);
        assertThat(without.toString()).doesNotContain(RecoveryFacts.HEART_INSTRUCTIONS).doesNotContain("HRV");
    }

    @Test
    @DisplayName("l'ultima notte e la media, in ore e minuti")
    void sleepIsSaidInHours() {
        String text = blocco(List.of(
                notte(OGGI, 340, "HEALTH_CONNECT"),
                notte(OGGI.minusDays(1), 400, "HEALTH_CONNECT"),
                notte(OGGI.minusDays(2), 420, "HEALTH_CONNECT")), List.of());

        assertThat(text)
                .as("la notte appena finita si chiama così, non con una data")
                .contains("Sleep, last night: 5h40")
                .as("e la media dice su quante notti è fatta: due notti non sono sette")
                .contains("average 6h26 over 3 of the last 7 nights");
    }

    /**
     * La notte appena finita che il telefono non ha ancora mandato non si scambia con quella prima (23/11, Luca sul
     * buongiorno delle 08:03: <i>«menziona il dato di sonno della notte precedente come se fosse l'attuale, non va bene»</i>).
     * Il sonno arriva quando l'app si apre: alle 08:03 la notte del 23 non c'era, c'era quella del 22, e la riga diceva
     * «night ending 2026-11-22: 4h49» - il modello ha scritto «il telefono rileva 4h49 di sonno». Ora la riga dice che la
     * notte appena passata non è arrivata, chiama l'altra «the night before last», e vieta di presentarla come stanotte.
     */
    @Test
    @DisplayName("la notte appena passata non arrivata: l'ultima misurata non si presenta come stanotte")
    void lastNightNotYetSentIsNotTheNightBefore() {
        String text = blocco(List.of(
                notte(OGGI.minusDays(1), 289, "HEALTHKIT"),
                notte(OGGI.minusDays(2), 330, "HEALTHKIT")), List.of());

        assertThat(text)
                .as("la notte appena passata non c'è ancora, e lo dice")
                .contains("Sleep, last night: not received from the phone yet")
                .as("l'ultima misurata ha il suo nome, calcolato in Java")
                .contains("the night before last (ending 2026-09-20): 4h49")
                .as("e il divieto di farla passare per stanotte")
                .contains("never present it as last night's sleep")
                .doesNotContain("Sleep, night ending");
        assertThat(blocco(List.of(notte(OGGI.minusDays(3), 300, "HEALTHKIT")), List.of()))
                .as("più indietro, quante notti fa")
                .contains("the night that ended 3 days ago (ending 2026-09-18): 5h00");
    }

    /**
     * Due sorgenti sullo stesso giorno sono una giornata, non due.
     *
     * <p>La tabella tiene una riga per atleta, <i>provider</i> e giorno: un telefono e un orologio
     * che scrivono lo stesso giorno sono due righe, e sommarle darebbe ventimila passi a chi ne ha
     * fatti diecimila. È lo stesso ragionamento per cui il lettore nativo unisce gli intervalli di
     * sonno sovrapposti invece di sommarli.
     */
    @Test
    @DisplayName("due sorgenti sullo stesso giorno non si sommano")
    void twoProvidersOnOneDayAreOneDay() {
        String text = blocco(List.of(), List.of(
                giorno(OGGI.minusDays(1), 10000, "HEALTH_CONNECT"),
                giorno(OGGI.minusDays(1), 9400, "HEALTHKIT")));

        assertThat(text)
                .as("il più alto dei due, non la somma")
                .contains("Steps on 2026-09-20: 10000")
                .doesNotContain("19400");
    }

    /**
     * Il giorno in corso non si conta.
     *
     * <p>Alle nove del mattino sono tremila passi, e un coach che ci costruisce sopra un consiglio
     * sta leggendo un giorno a un terzo. Il giorno in corso lo vede l'atleta sulla home, dove è un
     * numero che cresce e non una conclusione.
     */
    @Test
    @DisplayName("i passi di oggi non entrano: il giorno non è finito")
    void todayIsNotCounted() {
        String text = blocco(List.of(), List.of(
                giorno(OGGI, 3000, "HEALTH_CONNECT"),
                giorno(OGGI.minusDays(1), 11000, "HEALTH_CONNECT")));

        assertThat(text)
                .contains("Steps on 2026-09-20: 11000")
                .as("tremila a metà giornata non è un dato su cui consigliare")
                .doesNotContain("3000");
    }

    /**
     * The chat gets today's steps so far, the Home's number (12/12): asked «Quanto ho camminato oggi?» it had only yesterday's
     * 2.922 and said them as today's, with 7.529 on the Home.
     */
    @Test
    @DisplayName("la chat riceve i passi di oggi fin qui, il numero della Home")
    void theChatGetsTodaySoFar() {
        StringBuilder text = new StringBuilder();
        RecoveryFacts.appendTo(text, List.of(), List.of(
                giorno(OGGI, 7529, "HEALTH_CONNECT"),
                giorno(OGGI, 7100, "HEALTHKIT"),
                giorno(OGGI.minusDays(1), 2922, "HEALTH_CONNECT")), List.of(), OGGI, OGGI);

        assertThat(text.toString())
                .contains("Steps on 2026-09-20: 2922")
                .contains("Steps TODAY so far (2026-09-21, the day is not over")
                .contains("): 7529\n")
                .doesNotContain("7100");
    }

    @Test
    @DisplayName("i passi di oggi bastano per il blocco della chat")
    void todayAloneMakesTheChatBlock() {
        StringBuilder text = new StringBuilder();
        RecoveryFacts.appendTo(text, List.of(), List.of(giorno(OGGI, 1200, "HEALTHKIT")), List.of(), OGGI, OGGI);

        assertThat(text.toString()).contains("Steps TODAY so far (2026-09-21").contains("): 1200");
    }

    /** Before 04:00 the Home's day is yesterday, which is already the last full day: it is not said twice. */
    @Test
    @DisplayName("prima delle 4 il giorno della Home è ieri, e non si ripete")
    void beforeFourYesterdayIsNotTodayAgain() {
        StringBuilder text = new StringBuilder();
        RecoveryFacts.appendTo(text, List.of(), List.of(giorno(OGGI.minusDays(1), 9000, "HEALTHKIT")), List.of(), OGGI,
                OGGI.minusDays(1));

        assertThat(text.toString()).contains("Steps on 2026-09-20: 9000").doesNotContain("TODAY so far");
    }

    @Test
    @DisplayName("la chat chiede i passi con il giorno della Home")
    void theChatAsksWithTheHomesDay() throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/myono/service/ChatService.java"), StandardCharsets.UTF_8);
        assertThat(source).contains("now.today(),\n                AthleteClock.dayOfEatingAt(now.moment()));");
    }

    /**
     * Senza letture non c'è blocco, e non una riga che dice che non ce n'è.
     *
     * <p>Una riga «non so quanto dormi» è una riga pagata a ogni chiamata per dire una cosa che il
     * coach non può cambiare da dentro. I token sono la bolletta.
     */
    @Test
    @DisplayName("niente letture, niente blocco")
    void nothingIsSaidWhenThereIsNothing() {
        assertThat(blocco(List.of(), List.of())).isEmpty();
    }

    /**
     * E la riga che tiene separate due risposte alla stessa domanda.
     *
     * <p>Il check-up chiede <i>come</i> hai dormito e riceve un giudizio; qui c'è un numero
     * misurato. Possono divergere onestamente — sette ore vissute male sono un dato, non una
     * contraddizione da correggere — ed è la trappola <i>«uno stato non può rispondere a due
     * domande»</i> vista dal lato del prompt.
     */
    @Test
    @DisplayName("il misurato e il dichiarato restano due cose diverse")
    void measuredAndFeltAreTwoAnswers() {
        assertThat(blocco(List.of(notte(OGGI, 400, "HEALTHKIT")), List.of()))
                .contains("These are measurements")
                .contains("answer different questions");
    }

    /**
     * E arriva a tutte e due le superfici.
     *
     * <p>Un blocco scritto dentro a un servizio raggiunge quella superficie e nessun'altra: è così
     * che le caselle della dashboard hanno avuto le date segnate e la chat no, ed è la ragione per
     * cui questo è una classe. Il controllo è sulla chiamata, che è un fatto sulla sorgente.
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
                    .contains("RecoveryFacts.appendTo(");
        }
    }
}
