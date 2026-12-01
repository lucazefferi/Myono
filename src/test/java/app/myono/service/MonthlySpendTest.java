package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.repository.AiCallMoment;
import app.myono.repository.AiCallRepository;

/**
 * Il tetto al mese in euro diviso per settimane e per giorni, con il riporto nella settimana, e i contatori del Gratuito
 * (lotto 4; DECISIONI 2026-11-21 (7) e (8), 2026-11-22 (10)).
 *
 * <p>Un orologio fisso e chiamate a istanti fissi, nessun orologio vero (src/test/CLAUDE.md). I prezzi sono quelli di
 * {@link AiSpendMeter}, in dollari come la fattura (27/11): con gpt-6-luna un milione di token in uscita costa 0,50 $, e
 * 200.000 token in uscita sono 0,10 $ esatti.
 */
class MonthlySpendTest {

    private static final String MODEL = "gpt-6-luna-2026-09-22";
    /** Token in uscita che costano un centesimo di dollaro: 20.000 a 0,50 $ al milione. */
    private static final long A_CENT = 20_000;

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UUID athlete = UUID.randomUUID();

    /** Il Pro, 1 $ al mese: un quarto, 0,25 $, a settimana. */
    private static final PlanCaps.Caps PRO = new PlanCaps.Caps(15, 0, 16, 3, 0, 1_000_000, new BigDecimal("1.00"));
    /** Il Gratuito: 5 domande a settimana, 3 foto al mese, 0,20 $. */
    private static final PlanCaps.Caps FREE = new PlanCaps.Caps(0, 5, 16, 0, 3, 200_000, new BigDecimal("0.20"));

    /** Il Pro assegnato il 10 novembre alle 10 di Roma: il mese va dal 10/11 al 10/12, la prima settimana dal 10 al 16. */
    private static final Instant PRO_SINCE = Instant.parse("2026-11-10T09:00:00Z");

    private MonthlySpend at(String instant) {
        return new MonthlySpend(calls, "gpt-6-luna", Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    private static AthletePlans.InForce pro() {
        return new AthletePlans.InForce(PlanInForce.PRO, null, PRO_SINCE);
    }

    /** Una chiamata della chat di oggi che è costata {@code cents} centesimi. */
    private static AiCallMoment spent(String at, long cents) {
        return new AiCallMoment(Instant.parse(at), "chat", cents * A_CENT, MODEL, 0L, cents * A_CENT);
    }

    /** Quello che la query dice di prima di oggi: dollari del mese e della settimana, domande e foto della settimana. */
    private void before(long monthCents, long weekCents, long weekQuestions, long weekPhotos) {
        when(calls.spentInTheMonthBefore(eq(athlete), any(), any(), any(), eq("chat"))).thenReturn(List.of(
                new Row(MODEL, 0L, 0L, monthCents * A_CENT, 0L, 0L, weekCents * A_CENT, weekQuestions, weekPhotos)));
    }

    @Test
    @DisplayName("il terzo giorno della settimana spende anche quello che il primo e il secondo non hanno usato")
    void whatADayDoesNotUseGoesToTheNextOnes() {
        // 12/11 alle 16 di Roma: il terzo giorno di sette, quindi la settimana si ferma a 0,25 * 3/7 = 0,107 $.
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 0, 0);

        MonthlySpend.Standing ten = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 10)));
        assertThat(ten.spend()).as("dieci centesimi: più di un settimo (3,6), dentro i tre settimi").isNull();

        MonthlySpend.Standing eleven = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 11)));
        assertThat(eleven.spend()).isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(eleven.backOn(eleven.spend())).as("torna domani").isEqualTo(LocalDate.of(2026, 11, 13));
    }

    /**
     * La parte che l'app spende da sola è del giorno (27/11; del giorno dal 01/12, Luca: «i limiti devono essere giornalieri
     * non settimanali, non possiamo lasciare utente senza per giorni»): i commenti della Home si fermano al 25% della parte di
     * un giorno, 0,25 $ / 7 × 25% = 0,89 centesimi, quale che sia il giorno della settimana; le domande no. Con la regola di
     * prima, il 25% della settimana fino a domani (il 12/11, terzo giorno: 3,57 centesimi), due centesimi passavano.
     */
    @Test
    @DisplayName("i commenti della Home si fermano al 25% della parte del giorno; le domande dell'atleta no")
    void theUnpromptedWorkStopsAtItsShareOfTheDay() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 0, 0);

        MonthlySpend.Standing half = spend.standing(athlete, pro(), PRO, List.of(adviceTenths("2026-11-12T14:00:00Z", 8)));
        assertThat(half.unprompted()).as("0,8 centesimi di commenti: sotto gli 0,89").isNull();

        MonthlySpend.Standing two = spend.standing(athlete, pro(), PRO, List.of(advice("2026-11-12T14:00:00Z", 2)));
        assertThat(two.unprompted()).as("due centesimi: oltre la parte del giorno").isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(two.forUnprompted()).isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(two.spend()).as("due centesimi su 10,7: la spesa ha posto").isNull();
        assertThat(two.forQuestions()).as("e le domande dell'atleta restano").isNull();

        MonthlySpend.Standing asked = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 2)));
        assertThat(asked.unprompted()).as("due centesimi di domande non sono la parte automatica").isNull();

        MonthlySpend.Standing morning = spend.standing(athlete, pro(), PRO,
                List.of(new AiCallMoment(Instant.parse("2026-11-12T14:00:00Z"), "service:day-open", 2 * A_CENT, MODEL, 0L,
                        2 * A_CENT)));
        assertThat(morning.unprompted()).as("il buongiorno in chat conta con i commenti").isNotNull();

        // Un commento chiesto dall'atleta (01/12: il bottone del cibo, dell'ultimo allenamento, il consiglio dopo la chat) è
        // nella sua spesa, non nella parte automatica.
        MonthlySpend.Standing button = spend.standing(athlete, pro(), PRO,
                List.of(new AiCallMoment(Instant.parse("2026-11-12T14:00:00Z"), "advice:asked-box-nutrition", 4 * A_CENT,
                        MODEL, 0L, 4 * A_CENT)));
        assertThat(button.unprompted()).as("il bottone del cibo non è la parte automatica").isNull();
    }

    /**
     * E torna domani, sempre: conta solo la spesa automatica di oggi, e niente passa al giorno dopo. Con la regola di prima,
     * dodici centesimi di commenti in un giorno chiudevano la parte della settimana (6,25) fino al rinnovo della settimana.
     */
    @Test
    @DisplayName("la parte automatica finita torna domani, anche dopo un giorno che ha speso la parte di tutta la settimana")
    void theUnpromptedWorkComesBackTomorrow() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 0, 0);

        MonthlySpend.Standing big = spend.standing(athlete, pro(), PRO, List.of(advice("2026-11-12T14:00:00Z", 7)));
        assertThat(big.unprompted()).isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(big.unpromptedBackOn()).as("domani, non la settimana dopo").isEqualTo(LocalDate.of(2026, 11, 13));

        // Il giorno dopo: i sette centesimi di ieri sono nella spesa della settimana, non nella parte automatica di oggi.
        MonthlySpend tomorrow = at("2026-11-13T15:00:00Z");
        before(7, 7, 0, 0);
        MonthlySpend.Standing next = tomorrow.standing(athlete, pro(), PRO,
                List.of(adviceTenths("2026-11-13T14:00:00Z", 5)));
        assertThat(next.unprompted()).as("ieri non toglie niente a oggi").isNull();
    }

    /** Un commento della Home di oggi che è costato {@code tenths} decimi di centesimo. */
    private static AiCallMoment adviceTenths(String at, long tenths) {
        return new AiCallMoment(Instant.parse(at), "advice:box-load", tenths * A_CENT / 10, MODEL, 0L,
                tenths * A_CENT / 10);
    }

    /**
     * Un commento della Home in volo pesa quello che costa di solito (28/11, l'analisi di Davide: cinque riquadri insieme
     * facevano scattare il 25% prima del dovuto): 5.500 in entrata e 4.500 in uscita, 0,28 centesimi. Prima pesava i 15.000
     * della stima tutti in uscita, 0,75. Una domanda in volo resta alla stima intera.
     */
    @Test
    @DisplayName("un commento della Home in volo pesa 0,28 centesimi, non 0,75; una domanda in volo resta com'era")
    void anAdviceInFlightWeighsWhatAnAdviceCosts() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        AiCallMoment advice = new AiCallMoment(Instant.parse("2026-11-12T14:59:50Z"), "advice:box-load", null, null, null,
                null);
        assertThat(spend.dollarsOf(advice, Instant.parse("2026-11-12T15:00:00Z"))).isEqualByComparingTo("0.0028");
        AiCallMoment question = new AiCallMoment(Instant.parse("2026-11-12T14:59:50Z"), "chat", null, null, null, null);
        assertThat(spend.dollarsOf(question, Instant.parse("2026-11-12T15:00:00Z")))
                .isEqualByComparingTo(new BigDecimal(AiBudgetGuard.estimateOf("chat")).multiply(new BigDecimal("0.0000005")));
    }

    /** Un commento della Home di oggi che è costato {@code cents} centesimi. */
    private static AiCallMoment advice(String at, long cents) {
        return new AiCallMoment(Instant.parse(at), "advice:box-load", cents * A_CENT, MODEL, 0L, cents * A_CENT);
    }

    /**
     * Chi spende in un giorno la parte di più giorni non torna domani (revisione del 28/11). Il 12/11 è il terzo giorno di
     * sette, la settimana 25 centesimi: con 15 spesi la parte del quarto giorno (14,3) non basta, quella del quinto (17,9)
     * sì, e il quinto giorno è sabato 14. Con 11 torna domani, come sempre.
     */
    @Test
    @DisplayName("la spesa di più giorni fatta in uno torna il giorno in cui la settimana ha di nuovo posto, non domani")
    void aBigDayComesBackWhenTheWeekHasRoom() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 0, 0);

        MonthlySpend.Standing big = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 15)));
        assertThat(big.spend()).isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(big.backOn(big.spend())).as("sabato, il quinto giorno").isEqualTo(LocalDate.of(2026, 11, 14));

        MonthlySpend.Standing small = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 11)));
        assertThat(small.backOn(small.spend())).as("di poco oltre la parte di oggi: domani").isEqualTo(LocalDate.of(2026, 11, 13));
    }

    @Test
    @DisplayName("la settimana si ferma alla sua parte, e torna con la settimana dopo")
    void theWeekStopsAtItsShare() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(20, 20, 0, 0);

        MonthlySpend.Standing nearly = spend.standing(athlete, pro(), PRO, List.of());
        assertThat(nearly.weekNearlySpent()).as("20 centesimi su 25: l'80%").isTrue();
        assertThat(nearly.spend()).as("e oltre i tre settimi del giorno").isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);

        MonthlySpend.Standing full = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-12T14:00:00Z", 5)));
        assertThat(full.spend()).isEqualTo(MonthlySpend.Stop.SPEND_WEEK_REACHED);
        assertThat(full.backOn(full.spend())).isEqualTo(LocalDate.of(2026, 11, 17));

        before(5, 5, 0, 0);
        assertThat(at("2026-11-12T15:00:00Z").standing(athlete, pro(), PRO, List.of()).weekNearlySpent())
                .as("5 su 25, letti da un altro giro: il primo li ricorda").isFalse();
    }

    @Test
    @DisplayName("quello che una settimana non usa non passa alla settimana dopo")
    void theWeekDoesNotCarryOver() {
        // 17/11, il primo giorno della seconda settimana: della prima si sono spesi 5 centesimi su 25, e il resto è perso.
        MonthlySpend spend = at("2026-11-17T10:00:00Z");
        Instant dayStart = Instant.parse("2026-11-16T23:00:00Z");
        before(5, 0, 0, 0);

        MonthlySpend.Standing four = spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-17T09:00:00Z", 4)));
        assertThat(four.spend()).as("quattro centesimi oltre il settimo, 3,6").isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);
        assertThat(spend.standing(athlete, pro(), PRO, List.of(spent("2026-11-17T09:00:00Z", 3))).spend()).isNull();
        verify(calls, times(1)).spentInTheMonthBefore(athlete, PRO_SINCE, dayStart, dayStart, "chat");
    }

    @Test
    @DisplayName("il mese si ferma al suo tetto, e torna con il rinnovo")
    void theMonthStopsAtItsCap() {
        MonthlySpend spend = at("2026-12-08T10:00:00Z");
        before(100, 0, 0, 0);

        MonthlySpend.Standing standing = spend.standing(athlete, pro(), PRO, List.of());
        assertThat(standing.spend()).isEqualTo(MonthlySpend.Stop.SPEND_MONTH_REACHED);
        assertThat(standing.backOn(standing.spend())).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(standing.month()).isEqualTo(new RenewalMonth(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 10)));
    }

    /**
     * Il Gratuito iscritto il primo ottobre: il mese va dal primo al primo, e il 12 novembre è nella seconda settimana
     * (8-14). Tre domande prima di oggi più due oggi fanno le cinque della settimana; due foto prima più una oggi le tre della
     * settimana (dal 24/11; erano tre nel mese).
     */
    @Test
    @DisplayName("il Gratuito ha cinque domande e tre foto nella settimana, contate anche da oggi")
    void theFreeCountsItsWeek() {
        AthletePlans.InForce free = new AthletePlans.InForce(PlanInForce.FREE, null,
                Instant.parse("2026-10-01T08:00:00Z"));
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 3, 2);
        List<AiCallMoment> today = new ArrayList<>(List.of(question("2026-11-12T09:00:00Z")));

        MonthlySpend.Standing four = spend.standing(athlete, free, FREE, today);
        assertThat(four.questions()).as("quattro").isNull();
        assertThat(four.questionsThisWeek()).isEqualTo(4);
        assertThat(four.photos()).isNull();

        // Un pasto scritto, una nota, una scheda: righe senza corsia, ma non messaggi in chat (Luca, 22/11).
        today.add(new AiCallMoment(Instant.parse("2026-11-12T09:30:00Z"), "meal-estimate", 0L, MODEL, 0L, 0L));
        today.add(new AiCallMoment(Instant.parse("2026-11-12T09:40:00Z"), "note", 0L, MODEL, 0L, 0L));
        today.add(new AiCallMoment(Instant.parse("2026-11-12T09:50:00Z"), "gym-plan", 0L, MODEL, 0L, 0L));
        assertThat(spend.standing(athlete, free, FREE, today).questionsThisWeek())
                .as("solo i messaggi in chat sono domande della settimana").isEqualTo(4);
        today.add(question("2026-11-12T10:00:00Z"));
        today.add(new AiCallMoment(Instant.parse("2026-11-12T11:00:00Z"), "photo:meal-estimate", 0L, MODEL, 0L, 0L));
        MonthlySpend.Standing five = spend.standing(athlete, free, FREE, today);
        assertThat(five.questions()).isEqualTo(MonthlySpend.Stop.QUESTIONS_WEEK_REACHED);
        assertThat(five.backOn(five.forQuestions())).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(five.photos()).isEqualTo(MonthlySpend.Stop.PHOTOS_WEEK_REACHED);
        assertThat(five.backOn(five.forPhotos())).as("con la settimana dopo, non con il rinnovo")
                .isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(five.photosThisWeek()).isEqualTo(3);
        assertThat(five.spend()).as("nessun token speso").isNull();

        // Le domande di ieri non sono di oggi: vengono dalla query, non dalle chiamate delle ventiquattro ore.
        MonthlySpend.Standing yesterday = spend.standing(athlete, free, FREE,
                List.of(question("2026-11-11T20:00:00Z"), question("2026-11-11T21:00:00Z")));
        assertThat(yesterday.questionsThisWeek()).isEqualTo(3);
    }

    @Test
    @DisplayName("quello che si spende prima che il piano parta non conta nel suo mese")
    void nothingBeforeThePlanStartsCounts() {
        // La prova è finita alle 13 di Roma: la domanda delle 12 era della prova, e non conta nei 0,20 $ del Gratuito.
        AthletePlans.InForce free = new AthletePlans.InForce(PlanInForce.FREE, null,
                Instant.parse("2026-11-12T12:00:00Z"));
        MonthlySpend spend = at("2026-11-12T15:00:00Z");

        MonthlySpend.Standing standing = spend.standing(athlete, free, FREE,
                List.of(spent("2026-11-12T11:00:00Z", 10), question("2026-11-12T11:30:00Z")));
        assertThat(standing.spend()).isNull();
        assertThat(standing.questionsThisWeek()).isZero();
        verify(calls, never()).spentInTheMonthBefore(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("una chiamata in volo pesa la stima della sua corsia, al prezzo dell'uscita; una fallita niente")
    void aCallInFlightWeighsItsEstimate() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        Instant now = Instant.parse("2026-11-12T15:00:00Z");
        AiCallMoment inFlight = new AiCallMoment(now.minusSeconds(60), "photo:chat", null, null, null, null);
        AiCallMoment failed = new AiCallMoment(now.minusSeconds(3_600), "photo:chat", null, null, null, null);

        // Una foto in chat è un turno con gli strumenti: sette volte i 40.000 token di una foto, a 0,50 $ al milione,
        // 0,14 $ (revisione del 22/11: con la stima di un completamento solo erano 0,02 $).
        assertThat(spend.dollarsOf(inFlight, now)).isEqualByComparingTo(AiSpendMeter.dollars("gpt-6-luna", 0, 0, 280_000));
        assertThat(spend.dollarsOf(inFlight, now)).isPositive();
        assertThat(spend.dollarsOf(failed, now)).isZero();
        AiCallMoment unknownModel = new AiCallMoment(now, "chat", A_CENT, "un-modello-nuovo", 0L, A_CENT);
        assertThat(spend.dollarsOf(unknownModel, now)).as("un modello senza prezzo costa come la chat")
                .isEqualByComparingTo(new BigDecimal("0.01"));
    }

    @Test
    @DisplayName("la spesa di prima di oggi si legge una volta, e non nei primi minuti dopo mezzanotte")
    void theDaysBeforeAreReadOnce() {
        before(0, 0, 0, 0);
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        spend.standing(athlete, pro(), PRO, List.of());
        spend.standing(athlete, pro(), PRO, List.of());
        verify(calls, times(1)).spentInTheMonthBefore(any(), any(), any(), any(), any());
        assertThat(spend.remembered()).isEqualTo(1);

        // Le 00:02 di Roma: una chiamata partita alle 23:59 può non avere ancora i suoi token.
        MonthlySpend afterMidnight = at("2026-11-12T23:02:00Z");
        afterMidnight.standing(athlete, pro(), PRO, List.of());
        assertThat(afterMidnight.remembered()).isZero();
    }

    /**
     * L'azzeramento di tutti del 01/12 (Luca: «azzera a partire da oggi tutti i limiti di tutti gli utenti così verifichiamo
     * come funziona con le nuove regole sennò è falsato»): dalla mezzanotte del 02/12 a Roma ({@link RenewalMonth#LIMITS_COUNT_FROM}) il mese,
     * la settimana, oggi e la parte automatica contano solo le chiamate da lì, senza spostare il rinnovo; prima della mezzanotte si
     * contava come prima.
     */
    @Test
    @DisplayName("dalla mezzanotte del 02/12 una chiamata di prima non conta nel mese, nella settimana, oggi e nella parte automatica")
    void theLimitsCountFromTheReset() {
        // Le 8:30 di Roma del 02/12: il mese era già pieno prima, e ieri l'atleta ha speso un dollaro e cinque centesimi di
        // commenti.
        before(100, 25, 0, 0);
        List<AiCallMoment> morning = List.of(spent("2026-12-01T09:00:00Z", 100), advice("2026-12-01T15:30:00Z", 5));
        MonthlySpend.Standing reset = at("2026-12-02T07:30:00Z").standing(athlete, pro(), PRO, morning);
        assertThat(reset.spend()).as("niente di prima della mezzanotte conta").isNull();
        assertThat(reset.unprompted()).as("nemmeno i commenti").isNull();
        assertThat(reset.weekSpent()).isEqualByComparingTo("0");
        assertThat(reset.month().renewal()).as("il rinnovo non si sposta").isEqualTo(LocalDate.of(2026, 12, 10));
        verify(calls, never()).spentInTheMonthBefore(any(), any(), any(), any(), any());

        List<AiCallMoment> evening = List.of(spent("2026-12-02T06:10:00Z", 100));
        assertThat(at("2026-12-02T07:30:00Z").standing(athlete, pro(), PRO, evening).spend())
                .as("un dollaro dopo la mezzanotte finisce il mese").isEqualTo(MonthlySpend.Stop.SPEND_MONTH_REACHED);
        assertThat(at("2026-12-02T07:30:00Z").standing(athlete, pro(), PRO,
                List.of(advice("2026-12-02T06:10:00Z", 2))).unprompted())
                .as("e due centesimi di commenti stamattina la parte automatica").isEqualTo(MonthlySpend.Stop.SPEND_DAY_REACHED);

        // Alle 23 di Roma del 01/12 l'azzeramento non è ancora passato: il mese di prima conta.
        assertThat(at("2026-12-01T22:00:00Z").standing(athlete, pro(), PRO, List.of()).spend())
                .isEqualTo(MonthlySpend.Stop.SPEND_MONTH_REACHED);
    }

    private static AiCallMoment question(String at) {
        return new AiCallMoment(Instant.parse(at), "chat", 0L, MODEL, 0L, 0L);
    }

    private static AiCallMoment photo(String at, String lane) {
        return new AiCallMoment(Instant.parse(at), lane + "meal-estimate", 0L, MODEL, 0L, 0L);
    }

    /**
     * Le foto del Pro dal 24/11 (DA-FARE §107, punti 4, 5 e 6; Luca, 23/11): quindici nel giorno, che si usano anche tutte di
     * fila - il secchio ne dava due, e poi una ogni otto ore -; ripartono piene quando il piano cambia, perché il giorno si
     * conta dalla partenza del piano; e una foto che il modello non ha letto non è una foto.
     */
    @Test
    @DisplayName("le 15 foto del Pro sono del giorno, tutte di fila; ripartono al cambio di piano; una non letta non conta")
    void theProPhotosAreTheDays() {
        MonthlySpend spend = at("2026-11-12T15:00:00Z");
        before(0, 0, 0, 0);
        PlanCaps.Caps pro = new PlanCaps.Caps(25, 0, 16, 15, 0, 2_500_000, new BigDecimal("2.50"));
        List<AiCallMoment> today = new ArrayList<>();
        for (int minute = 0; minute < 14; minute++) {
            today.add(photo("2026-11-12T09:%02d:00Z".formatted(minute), AiBudgetGuard.PHOTO_PREFIX));
        }
        assertThat(spend.standing(athlete, pro(), pro, today).photos()).as("quattordici in quattordici minuti").isNull();

        today.add(photo("2026-11-12T09:20:00Z", AiBudgetGuard.UNREAD_PREFIX));
        assertThat(spend.standing(athlete, pro(), pro, today).photos()).as("una foto non letta non conta").isNull();

        today.add(photo("2026-11-12T09:30:00Z", AiBudgetGuard.PHOTO_PREFIX));
        MonthlySpend.Standing full = spend.standing(athlete, pro(), pro, today);
        assertThat(full.photos()).isEqualTo(MonthlySpend.Stop.PHOTOS_DAY_REACHED);
        assertThat(full.photosToday()).isEqualTo(15);
        assertThat(full.backOn(full.forPhotos())).as("domani").isEqualTo(LocalDate.of(2026, 11, 13));

        AthletePlans.InForce upgraded = new AthletePlans.InForce(PlanInForce.PRO, null,
                Instant.parse("2026-11-12T12:00:00Z"));
        MonthlySpend.Standing fresh = spend.standing(athlete, upgraded, pro, today);
        assertThat(fresh.photos()).as("il Pro assegnato alle 13: le foto di prima non contano").isNull();
        assertThat(fresh.photosToday()).isZero();
    }

    private record Row(String getModel, Long getMonthInput, Long getMonthCached, Long getMonthOutput, Long getWeekInput,
            Long getWeekCached, Long getWeekOutput, Long getWeekQuestions, Long getWeekPhotos)
            implements AiCallRepository.MonthSpend {
    }
}
