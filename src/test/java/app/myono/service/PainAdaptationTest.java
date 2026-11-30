package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Un dolore e le sedute dei prossimi sette giorni (05/10): solo dove la zona c'entra, e con le fasce della
 * letteratura. Luca: <i>«se ti dico mi fa male il polso ma io ho una corsa tutta la settimana è inutile che ti dico
 * di abbassare i chilometri»</i>.
 */
class PainAdaptationTest {

    /** Lunedì 05/10/2026. */
    private static final LocalDate MON = LocalDate.of(2026, 10, 5);

    private static PainAdaptation.Planned run(LocalDate day, SessionKind kind, String km) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, kind, day, new BigDecimal(km), null,
                null);
    }

    private static PainAdaptation.Planned other(SportType sport, LocalDate day, String km, Integer minutes) {
        return new PainAdaptation.Planned(UUID.randomUUID(), sport, null, day, km == null ? null : new BigDecimal(km),
                minutes == null ? null : minutes.shortValue(), null);
    }

    @Test
    @DisplayName("il polso e una settimana di corsa: niente da cambiare")
    void aWristDoesNotTouchTheRuns() {
        List<PainAdaptation.Planned> week = List.of(run(MON, SessionKind.EASY_RUN, "8"),
                run(MON.plusDays(2), SessionKind.QUALITY, "10"), run(MON.plusDays(5), SessionKind.LONG_RUN, "18"));

        assertThat(PainAdaptation.rows(BodyArea.WRIST, 6, MON, week)).isEmpty();
    }

    @Test
    @DisplayName("polpaccio 4/10: ogni corsa il 20% in meno, le ripetute anche a ritmo facile; la palestra e la gara restano")
    void aModeratePainShortensWhatLoadsTheArea() {
        PainAdaptation.Planned easy = run(MON.plusDays(1), SessionKind.EASY_RUN, "10");
        PainAdaptation.Planned intervals = run(MON.plusDays(2), SessionKind.QUALITY, "7");
        PainAdaptation.Planned gym = other(SportType.STRENGTH, MON.plusDays(3), null, 60);
        PainAdaptation.Planned race = run(MON.plusDays(6), SessionKind.RACE, "21.1");

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.CALF, 4, MON, List.of(easy, intervals, gym, race));

        assertThat(rows).extracting(row -> row.session().id()).containsExactly(easy.id(), intervals.id());
        assertThat(rows.get(0).reduce().op()).isEqualTo("SHORTEN");
        assertThat(rows.get(0).reduce().km()).isEqualByComparingTo("8");
        assertThat(rows.get(0).drop()).as("da 3 a 5 non si toglie niente").isNull();
        assertThat(rows.get(0).easy()).as("un lento: solo più corto").isFalse();
        assertThat(rows.get(1).reduce().km()).as("7 x 0,8 = 5,6, in giù al mezzo chilometro").isEqualByComparingTo("5.5");
        assertThat(rows.get(1).easy()).as("le ripetute anche a ritmo facile").isTrue();
    }

    @Test
    @DisplayName("polpaccio 6/10: nei primi tre giorni togliere o fare metà; dopo, il 20% in meno")
    void aSeverePainOffersToDropTheFirstThreeDays() {
        PainAdaptation.Planned tomorrow = run(MON.plusDays(1), SessionKind.EASY_RUN, "9");
        PainAdaptation.Planned thirdDay = run(MON.plusDays(2), SessionKind.QUALITY, "8");
        PainAdaptation.Planned fourthDay = run(MON.plusDays(3), SessionKind.EASY_RUN, "10");

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.CALF, 6, MON,
                List.of(tomorrow, thirdDay, fourthDay));

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).drop().op()).isEqualTo("DROP");
        assertThat(rows.get(0).reduce().km()).as("metà di 9, in giù al mezzo chilometro").isEqualByComparingTo("4.5");
        assertThat(rows.get(0).easy()).as("un dolore forte toglie o dimezza, e basta").isFalse();
        assertThat(rows.get(1).drop()).as("il terzo giorno è ancora nelle 72 ore").isNotNull();
        assertThat(rows.get(2).drop()).as("il quarto no").isNull();
        assertThat(rows.get(2).reduce().km()).isEqualByComparingTo("8");
        assertThat(rows.get(2).easy()).isFalse();
    }

    @Test
    @DisplayName("da 1 a 2 ci si allena come previsto, e oltre i sette giorni non si guarda")
    void aMildPainAndTheEighthDayChangeNothing() {
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 2, MON, List.of(run(MON, SessionKind.EASY_RUN, "8")))).isEmpty();
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 5, MON, List.of(run(MON.plusDays(7), SessionKind.EASY_RUN, "8"))))
                .isEmpty();
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 5, MON, List.of(run(MON.minusDays(1), SessionKind.EASY_RUN, "8"))))
                .as("ieri è passato").isEmpty();
    }

    @Test
    @DisplayName("la spalla tocca il nuoto e non la corsa; un Hyrox a minuti si accorcia ai cinque minuti")
    void eachDisciplineLoadsItsOwnAreas() {
        PainAdaptation.Planned swim = other(SportType.SWIMMING, MON.plusDays(1), "2.5", null);
        PainAdaptation.Planned run = run(MON.plusDays(2), SessionKind.EASY_RUN, "8");
        PainAdaptation.Planned hyrox = other(SportType.HYROX, MON.plusDays(4), null, 62);

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.SHOULDER, 4, MON, List.of(swim, run, hyrox));

        assertThat(rows).extracting(row -> row.session().id()).containsExactly(swim.id(), hyrox.id());
        assertThat(rows.get(0).reduce().km()).isEqualByComparingTo("2");
        assertThat(rows.get(1).reduce().op()).isEqualTo("SHORTEN_MIN");
        assertThat(rows.get(1).reduce().expectedMin()).isEqualTo(62);
        assertThat(rows.get(1).reduce().min()).as("62 x 0,8 = 49,6, in giù ai cinque").isEqualTo(45);
        assertThat(PainAdaptation.rows(BodyArea.QUADS, 4, MON, List.of(swim))).as("il nuoto non carica il quadricipite")
                .isEmpty();
    }

    @Test
    @DisplayName("una seduta senza km né minuti si può togliere, non ridurre; con niente da fare non è una riga")
    void aSessionWithoutAMeasureCanOnlyBeDropped() {
        PainAdaptation.Planned bare = other(SportType.RUNNING, MON, null, null);

        assertThat(PainAdaptation.rows(BodyArea.CALF, 4, MON, List.of(bare))).isEmpty();
        List<PainAdaptation.Row> severe = PainAdaptation.rows(BodyArea.CALF, 7, MON, List.of(bare));
        assertThat(severe).hasSize(1);
        assertThat(severe.get(0).reduce()).isNull();
        assertThat(severe.get(0).drop()).isNotNull();
        assertThat(PainAdaptation.reduced(other(SportType.RUNNING, MON, "0.5", null), PainAdaptation.MODERATE_KEEPS))
                .as("mezzo chilometro meno il 20% non è una corsa").isNull();
    }

    @Test
    @DisplayName("la palestra aspetta il lotto 2, un corso non carica niente che si sappia, e «altro» carica come la corsa")
    void theGymAndTheUnknownAreLeftAlone() {
        assertThat(PainAdaptation.loadedBy(SportType.STRENGTH)).isEmpty();
        assertThat(PainAdaptation.loadedBy(SportType.TRAINING)).isEmpty();
        // Dal 09/11 (Luca: «Sport sconosciuto carica come corsa»).
        assertThat(PainAdaptation.loadedBy(SportType.OTHER)).isEqualTo(PainAdaptation.loadedBy(SportType.RUNNING));
        assertThat(PainAdaptation.loadedBy(SportType.HYROX)).containsExactlyInAnyOrder(BodyArea.values());
    }

    @Test
    @DisplayName("da 7 in su, o gonfio, o che fa male da fermo: il messaggio dice di farlo vedere")
    void aStrongPainSendsToADoctor() {
        assertThat(PainAdaptation.seeSomeone(6, false)).isFalse();
        assertThat(PainAdaptation.seeSomeone(7, false)).isTrue();
        assertThat(PainAdaptation.seeSomeone(3, true)).isTrue();
    }

    private static PainAdaptation.Planned gym(LocalDate day, UUID plan) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH, null, day, null, null, plan);
    }

    @Test
    @DisplayName("i giorni di palestra dei sette la cui scheda carica la zona, perché la proposta li nomini")
    void theGymDaysAreNamed() {
        UUID legs = UUID.randomUUID();
        List<PainAdaptation.Planned> week = List.of(gym(MON.plusDays(1), legs), gym(MON.plusDays(1), legs),
                run(MON.plusDays(2), SessionKind.EASY_RUN, "8"), gym(MON.plusDays(7), legs));

        assertThat(PainAdaptation.gymDays(MON, week, java.util.Map.of(legs, Boolean.TRUE)))
                .containsExactly(MON.plusDays(1));
    }

    /**
     * Una scheda che non si sa, o una palestra senza scheda, non sono più «Palestra di giovedì: alleggerisci»: sono fra
     * quelle di cui mancano i dati (06/10), dove la risposta lo dice.
     */
    @Test
    @DisplayName("una scheda che carica la zona nomina il suo giorno; una che non la carica no; una che non si sa va fra quelle senza dati")
    void aGymDayIsNamedOnlyWhenItsPlanLoadsTheArea() {
        UUID chest = UUID.randomUUID();
        UUID legs = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        List<PainAdaptation.Planned> week = List.of(gym(MON.plusDays(1), chest), gym(MON.plusDays(2), legs),
                gym(MON.plusDays(3), unknown), gym(MON.plusDays(4), null));
        java.util.Map<UUID, Boolean> loads = new java.util.HashMap<>();
        loads.put(chest, Boolean.FALSE);
        loads.put(legs, Boolean.TRUE);
        loads.put(unknown, null);

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 4, MON, week, loads, List.of());

        assertThat(seen.gymDays()).containsExactly(MON.plusDays(2));
        assertThat(seen.unclear()).extracting(PainAdaptation.Unclear::day, PainAdaptation.Unclear::missing)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(MON.plusDays(3), PainAdaptation.Missing.LOAD),
                        org.assertj.core.groups.Tuple.tuple(MON.plusDays(4), PainAdaptation.Missing.CARD));
    }

    /**
     * Luca, 06/10: <i>«se abbiamo uno sport, una seduta, una gara che non ha informazioni sufficienti per capire se
     * l'infortunio attuale può intaccare la stessa, semplicemente dire non ho dati a sufficienza»</i>. Prima si
     * tacevano, e la risposta diceva «nessuna seduta carica questa zona» con un Hyrox senza durata in calendario.
     */
    @Test
    @DisplayName("ginocchio 4/10: un Hyrox senza durata, un corso, una gara senza disciplina sono detti; la mezza che carica la zona è nominata")
    void whatCannotBeMeasuredIsSaid() {
        PainAdaptation.Planned bareHyrox = other(SportType.HYROX, MON.plusDays(3), null, null);
        PainAdaptation.Planned course = other(SportType.TRAINING, MON.plusDays(2), null, 50);
        PainAdaptation.Planned easy = run(MON.plusDays(1), SessionKind.EASY_RUN, "8");
        PainAdaptation.Planned swim = other(SportType.SWIMMING, MON.plusDays(4), "2", null);
        PainAdaptation.Planned nextWeek = other(SportType.TRAINING, MON.plusDays(7), null, 50);
        PainAdaptation.Race half = new PainAdaptation.Race(MON.plusDays(6), "Mezza di Bergamo", SportType.RUNNING);
        PainAdaptation.Race unnamed = new PainAdaptation.Race(MON.plusDays(5), "Gara del paese", null);
        PainAdaptation.Race lifting = new PainAdaptation.Race(MON.plusDays(4), "Gara di stacco", SportType.STRENGTH);
        PainAdaptation.Race swimRace = new PainAdaptation.Race(MON.plusDays(6), "Traversata", SportType.SWIMMING);
        PainAdaptation.Race farAway = new PainAdaptation.Race(MON.plusDays(9), "Maratona", SportType.RUNNING);

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 4, MON,
                List.of(bareHyrox, course, easy, swim, nextWeek), java.util.Map.of(),
                List.of(half, unnamed, lifting, swimRace, farAway));

        assertThat(seen.rows()).extracting(row -> row.session().id()).containsExactly(easy.id());
        assertThat(seen.races()).as("il nuoto non carica il ginocchio, e la maratona è fra nove giorni")
                .containsExactly(half);
        assertThat(seen.unclear()).as("in ordine di giorno; il nuoto e la corsa con i km non mancano di niente")
                .extracting(PainAdaptation.Unclear::day, PainAdaptation.Unclear::missing).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(MON.plusDays(2), PainAdaptation.Missing.LOAD),
                        org.assertj.core.groups.Tuple.tuple(MON.plusDays(3), PainAdaptation.Missing.MEASURE),
                        org.assertj.core.groups.Tuple.tuple(MON.plusDays(4), PainAdaptation.Missing.LOAD),
                        org.assertj.core.groups.Tuple.tuple(MON.plusDays(5), PainAdaptation.Missing.SPORT));
        assertThat(seen.unclear().get(2).race()).isEqualTo(lifting);
        assertThat(seen.unclear().get(1).session()).isEqualTo(bareHyrox);
    }

    /**
     * Il test di forza si legge sulla sua scheda (10/11, Luca, con la proposta che diceva «Test di forza, giovedì 12/11: non
     * so cosa carica» sotto la palestra dello stesso giorno, con la scheda del test: «Ti ho detto che deve sempre guardare il
     * contenuto delle schede»). La data «Test» dice solo «forza»; la palestra del giorno ha la scheda, e conta lei.
     */
    @Test
    @DisplayName("ginocchio 5/10: il test di forza con la palestra del giorno e la sua scheda non è «non so cosa carica»")
    void theStrengthTestIsReadOnItsCard() {
        UUID testCard = UUID.randomUUID();
        PainAdaptation.Planned testDay = gym(MON.plusDays(3), testCard);
        PainAdaptation.Race strengthTest = new PainAdaptation.Race(MON.plusDays(3), "Test di forza", SportType.STRENGTH);
        PainAdaptation.Race lifting = new PainAdaptation.Race(MON.plusDays(5), "Gara di stacco", SportType.STRENGTH);

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 5, MON, List.of(testDay),
                java.util.Map.of(testCard, true), List.of(strengthTest, lifting));

        assertThat(seen.gymDays()).as("la scheda del test carica il ginocchio: il giorno di palestra si dice")
                .containsExactly(MON.plusDays(3));
        assertThat(seen.unclear()).as("solo la gara senza scheda resta da sapere")
                .extracting(PainAdaptation.Unclear::race).containsExactly(lifting);
    }

    /**
     * E senza la palestra del giorno, la scheda del test (12/11, Luca: «continua a dire che non sa cosa c'è nel test forza
     * [...] OGNI VOLTA che deve commentare o analizzare un allenamento deve cercarlo aprirlo leggerlo e interpretarlo»): la
     * scheda del test diventa la seduta di quel giorno e si legge esercizio per esercizio. Una gara di stacco non è un test:
     * la scheda del test non è la sua.
     */
    @Test
    @DisplayName("ginocchio 5/10: il test di forza senza palestra quel giorno si legge dalla scheda del test")
    void theStrengthTestOpensItsOwnCard() {
        UUID testCard = UUID.randomUUID();
        PainAdaptation.Race strengthTest = new PainAdaptation.Race(MON.plusDays(3), "Test di forza", SportType.STRENGTH,
                true);
        PainAdaptation.Race lifting = new PainAdaptation.Race(MON.plusDays(5), "Gara di stacco", SportType.STRENGTH);

        List<PainAdaptation.Planned> planned = PainAdaptation.withTheTestCard(List.of(), List.of(strengthTest, lifting),
                testCard);
        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 5, MON, planned, java.util.Map.of(testCard, true),
                List.of(strengthTest, lifting));

        assertThat(planned).extracting(PainAdaptation.Planned::planId).containsExactly(testCard);
        assertThat(seen.gymDays()).as("la scheda del test carica il ginocchio").containsExactly(MON.plusDays(3));
        assertThat(seen.unclear()).extracting(PainAdaptation.Unclear::race).containsExactly(lifting);
        assertThat(PainAdaptation.withTheTestCard(List.of(gym(MON.plusDays(3), UUID.randomUUID())), List.of(strengthTest),
                testCard)).as("con la palestra del giorno e la sua scheda, conta quella").hasSize(1);
    }

    /**
     * Luca, 06/10, sulla seduta che carica la zona ma è troppo corta per ridurla: «dirlo». Non manca di dati - ha i km o
     * i minuti - e non ha una riga: il taglio non lascerebbe niente. Prima finiva fra quelle senza dati.
     */
    @Test
    @DisplayName("ginocchio 4/10: mezzo chilometro di corsa e 5 minuti di bici sono già corti e si dicono; una corsa senza misura manca di dati")
    void aSessionTooShortToReduceIsSaid() {
        PainAdaptation.Planned shortRun = run(MON.plusDays(1), SessionKind.EASY_RUN, "0.5");
        PainAdaptation.Planned shortRide = other(SportType.CYCLING, MON.plusDays(2), null, 5);
        PainAdaptation.Planned bare = other(SportType.RUNNING, MON.plusDays(3), null, null);
        PainAdaptation.Planned easy = run(MON.plusDays(4), SessionKind.EASY_RUN, "8");

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 4, MON,
                List.of(shortRun, shortRide, bare, easy), java.util.Map.of(), List.of());

        assertThat(seen.rows()).extracting(row -> row.session().id()).containsExactly(easy.id());
        assertThat(seen.tooShort()).containsExactly(shortRun, shortRide);
        assertThat(seen.unclear()).extracting(PainAdaptation.Unclear::session).containsExactly(bare);
        assertThat(PainAdaptation.week(BodyArea.KNEE, 7, MON, List.of(shortRun), java.util.Map.of(), List.of())
                .tooShort()).as("un dolore forte nei primi tre giorni la può togliere: ha la sua riga").isEmpty();
    }

    @Test
    @DisplayName("gambe 4/5: la corsa di mezzo chilometro è già corta, e si dice accanto a quella che si alleggerisce")
    void aDomsSessionTooShortIsSaid() {
        PainAdaptation.Planned shortRun = run(MON, SessionKind.EASY_RUN, "0.5");
        PainAdaptation.Planned easy = run(MON.plusDays(1), SessionKind.EASY_RUN, "10");
        PainAdaptation.Planned thirdDay = run(MON.plusDays(2), SessionKind.EASY_RUN, "0.5");

        List<PainAdaptation.Planned> planned = List.of(shortRun, easy, thirdDay);

        assertThat(PainAdaptation.domsRows(legs(MON), MON, planned)).extracting(row -> row.session().id())
                .containsExactly(easy.id());
        assertThat(PainAdaptation.domsTooShort(legs(MON), MON, planned)).as("il terzo giorno è fuori dalle 48 ore")
                .containsExactly(shortRun);
    }

    /** Una corsa già alleggerita (V146): 10 km diventati 8, ancora com'era dopo. */
    private static PainAdaptation.Planned eased(LocalDate day, String kmNow, String kmBefore) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, day,
                new BigDecimal(kmNow), null, null, new BigDecimal(kmBefore), null);
    }

    /**
     * Il difetto del 06/10: un dolore sceso a 2 e risalito a 5, o passato e tornato, riduceva di nuovo le sedute già
     * ridotte - 10 km, poi 8, poi 6,5. Il taglio si conta da com'era prima del primo alleggerimento (V146).
     */
    @Test
    @DisplayName("ginocchio 4/10 su una corsa già portata da 10 a 8: niente riga, ed è fra le già alleggerite")
    void anEasedSessionIsNotCutAgain() {
        PainAdaptation.Planned run = eased(MON.plusDays(1), "8", "10");

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 4, MON, List.of(run), java.util.Map.of(),
                List.of());

        assertThat(seen.rows()).isEmpty();
        assertThat(seen.eased()).containsExactly(run);
        assertThat(seen.tooShort()).as("non è troppo corta: è già alleggerita").isEmpty();
        assertThat(seen.unclear()).isEmpty();
    }

    @Test
    @DisplayName("e se il dolore sale a 7 nei primi tre giorni: la metà di 10, cioè 5, e non la metà di 8")
    void aStrongerPainCountsFromBefore() {
        PainAdaptation.Planned run = eased(MON.plusDays(1), "8", "10");

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.KNEE, 7, MON, List.of(run));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).reduce().km()).isEqualByComparingTo("5");
        assertThat(rows.get(0).reduce().expectedKm()).as("il passo controlla gli 8 di adesso").isEqualByComparingTo("8");
        assertThat(rows.get(0).drop()).isNotNull();
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 7, MON, List.of(eased(MON.plusDays(1), "5", "10"))))
                .as("già a metà: niente, né ridurla né toglierla").isEmpty();
    }

    @Test
    @DisplayName("i minuti contano da prima anche loro: 45 portati a 35, e il 20% in meno di 45 è ancora 35")
    void minutesCountFromBeforeToo() {
        PainAdaptation.Planned ride = new PainAdaptation.Planned(UUID.randomUUID(), SportType.CYCLING, null,
                MON.plusDays(2), null, (short) 35, null, null, (short) 45);

        assertThat(PainAdaptation.reduced(ride, new BigDecimal("0.8"))).isNull();
        assertThat(PainAdaptation.alreadyEased(ride, new BigDecimal("0.8"))).isTrue();
        assertThat(PainAdaptation.alreadyEased(ride, new BigDecimal("0.5"))).as("a metà no: 20 minuti").isFalse();
    }

    @Test
    @DisplayName("i DOMS proposti due volte: la seconda trova la corsa già alleggerita, e non toglie un altro 20%")
    void domsAreNotTakenTwice() {
        PainAdaptation.Planned run = eased(MON, "8", "10");

        assertThat(PainAdaptation.domsRows(legs(MON), MON, List.of(run))).isEmpty();
        assertThat(PainAdaptation.domsEased(legs(MON), MON, List.of(run))).containsExactly(run);
        assertThat(PainAdaptation.domsTooShort(legs(MON), MON, List.of(run))).isEmpty();
    }

    /** Luca, 06/10: il metcon dei programmi Hyrox si conta «come un Hyrox, cioè tutto il corpo». */
    @Test
    @DisplayName("ginocchio 4/10: il metcon di un programma si accorcia come un Hyrox; un altro allenamento senza tipo non si sa")
    void aProgrammeMetconLoadsTheWholeBody() {
        PainAdaptation.Planned metcon = new PainAdaptation.Planned(UUID.randomUUID(), SportType.TRAINING,
                SessionKind.METCON, MON.plusDays(2), null, (short) 45, null);
        PainAdaptation.Planned course = other(SportType.TRAINING, MON.plusDays(3), null, 50);

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 4, MON, List.of(metcon, course),
                java.util.Map.of(), List.of());

        assertThat(seen.rows()).extracting(row -> row.session().id()).containsExactly(metcon.id());
        assertThat(seen.rows().get(0).reduce().min()).as("45 x 0,8 = 36, in giù ai cinque").isEqualTo(35);
        assertThat(seen.unclear()).extracting(PainAdaptation.Unclear::session).containsExactly(course);
    }

    @Test
    @DisplayName("una seduta senza misura nei primi tre giorni di un dolore forte si può togliere: è una riga, non un dato che manca")
    void aBareSessionThatCanBeDroppedIsARow() {
        PainAdaptation.Planned tomorrow = other(SportType.RUNNING, MON.plusDays(1), null, null);
        PainAdaptation.Planned fifthDay = other(SportType.RUNNING, MON.plusDays(4), null, null);

        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.CALF, 7, MON, List.of(tomorrow, fifthDay),
                java.util.Map.of(), List.of());

        assertThat(seen.rows()).extracting(row -> row.session().id()).containsExactly(tomorrow.id());
        assertThat(seen.unclear()).extracting(PainAdaptation.Unclear::session).containsExactly(fifthDay);
    }

    @Test
    @DisplayName("da 1 a 2 non si dice niente nemmeno di quello che manca")
    void aMildPainSaysNothingAboutWhatIsMissing() {
        PainAdaptation.Week seen = PainAdaptation.week(BodyArea.KNEE, 2, MON,
                List.of(other(SportType.TRAINING, MON.plusDays(1), null, 50), gym(MON.plusDays(2), null)),
                java.util.Map.of(), List.of(new PainAdaptation.Race(MON.plusDays(3), "Mezza", SportType.RUNNING)));

        assertThat(seen.rows()).isEmpty();
        assertThat(seen.gymDays()).isEmpty();
        assertThat(seen.races()).isEmpty();
        assertThat(seen.unclear()).isEmpty();
    }

    @Test
    @DisplayName("ogni schema del catalogo dice le sue zone; il condizionamento non si sa")
    void everyPatternSaysItsZones() {
        for (app.myono.dto.CatalogExercise.Pattern pattern : app.myono.dto.CatalogExercise.Pattern.values()) {
            var zones = PainAdaptation.loadedBy(pattern, app.myono.dto.CatalogExercise.Equipment.MACHINE);
            if (pattern == app.myono.dto.CatalogExercise.Pattern.CONDITIONING) {
                assertThat(zones).as(pattern.name()).isEmpty();
            } else {
                assertThat(zones).as(pattern.name()).hasValueSatisfying(set -> assertThat(set).isNotEmpty());
            }
        }
        var bench = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.HORIZONTAL_PUSH,
                app.myono.dto.CatalogExercise.Equipment.BARBELL).orElseThrow();
        assertThat(bench).contains(BodyArea.CHEST, BodyArea.SHOULDER, BodyArea.TRICEPS, BodyArea.WRIST)
                .doesNotContain(BodyArea.KNEE, BodyArea.QUADS, BodyArea.CALF);
    }

    /**
     * Dal 10/10 le voci del catalogo hanno i muscoli principali e secondari: i principali aggiungono le loro zone, e il
     * condizionamento, che dallo schema non sapeva dire niente, ne ha. I secondari non contano.
     */
    @Test
    @DisplayName("un esercizio del catalogo carica anche le zone dei muscoli principali, non quelle dei secondari")
    void theMainMusclesAddTheirZones() {
        ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
        var rowing = catalog.find("Rowing_Stationary").orElseThrow();
        assertThat(PainAdaptation.loadedBy(rowing.pattern(), rowing.equipment())).as("lo schema da solo").isEmpty();
        assertThat(PainAdaptation.loadedBy(rowing)).as("il vogatore: i quadricipiti, non la schiena che aiuta")
                .hasValueSatisfying(zones -> assertThat(zones).contains(BodyArea.QUADS)
                        .doesNotContain(BodyArea.LOWER_BACK));
        assertThat(PainAdaptation.loadedBy(catalog.find("Battling_Ropes").orElseThrow()))
                .hasValueSatisfying(zones -> assertThat(zones).contains(BodyArea.SHOULDER));
        assertThat(PainAdaptation.loadedBy(catalog.find("Air_Bike").orElseThrow()))
                .as("la bici ad aria: i quadricipiti, non gli addominali del crunch della fonte")
                .hasValueSatisfying(zones -> assertThat(zones).contains(BodyArea.QUADS).doesNotContain(BodyArea.CORE));
        var deadlift = catalog.find("Barbell_Deadlift").orElseThrow();
        assertThat(deadlift.secondaryMuscles()).contains(app.myono.dto.CatalogExercise.Muscle.CALVES);
        assertThat(PainAdaptation.loadedBy(deadlift)).as("un secondario non toglie l'esercizio")
                .hasValueSatisfying(zones -> assertThat(zones).doesNotContain(BodyArea.CALF));
        for (var exercise : catalog.all()) {
            assertThat(PainAdaptation.loadedBy(exercise)).as(exercise.id() + ": ogni voce ha le sue zone").isPresent();
        }
    }

    @Test
    @DisplayName("l'attrezzo aggiunge il polso, il collo e la zona lombare dove lo schema non li dice")
    void theEquipmentAddsWhatThePatternDoesNotSay() {
        var barbellSquat = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.SQUAT,
                app.myono.dto.CatalogExercise.Equipment.BARBELL).orElseThrow();
        var legPress = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.SQUAT,
                app.myono.dto.CatalogExercise.Equipment.MACHINE).orElseThrow();
        var pushUp = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.HORIZONTAL_PUSH,
                app.myono.dto.CatalogExercise.Equipment.BODY_ONLY).orElseThrow();
        var machinePress = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.HORIZONTAL_PUSH,
                app.myono.dto.CatalogExercise.Equipment.MACHINE).orElseThrow();
        var deadlift = PainAdaptation.loadedBy(app.myono.dto.CatalogExercise.Pattern.HINGE,
                app.myono.dto.CatalogExercise.Equipment.BARBELL).orElseThrow();

        assertThat(barbellSquat).contains(BodyArea.NECK, BodyArea.LOWER_BACK, BodyArea.WRIST, BodyArea.QUADS);
        assertThat(legPress).as("la pressa: niente collo, niente schiena, niente polso")
                .doesNotContain(BodyArea.NECK, BodyArea.LOWER_BACK, BodyArea.WRIST);
        assertThat(pushUp).contains(BodyArea.WRIST);
        assertThat(machinePress).doesNotContain(BodyArea.WRIST);
        assertThat(deadlift).contains(BodyArea.HAMSTRINGS, BodyArea.LOWER_BACK, BodyArea.WRIST);
    }

    @Test
    @DisplayName("un esercizio non collegato: «gambe pesanti» e «core» dicono una zona, il resto non si sa")
    void anUnlinkedExerciseSaysOnlyWhatItsReadingKnows() {
        assertThat(PainAdaptation.loadedBy(app.myono.model.ExerciseLoad.HEAVY_LEGS)).hasValueSatisfying(
                zones -> assertThat(zones).contains(BodyArea.KNEE, BodyArea.QUADS).doesNotContain(BodyArea.CHEST));
        assertThat(PainAdaptation.loadedBy(app.myono.model.ExerciseLoad.CORE)).contains(java.util.EnumSet.of(BodyArea.CORE));
        assertThat(PainAdaptation.loadedBy(app.myono.model.ExerciseLoad.UPPER)).isEmpty();
        assertThat(PainAdaptation.loadedBy(app.myono.model.ExerciseLoad.LIGHT_LEGS)).isEmpty();
        assertThat(PainAdaptation.loadedBy((app.myono.model.ExerciseLoad) null)).isEmpty();
    }

    // ---------- i DOMS del check-up sulle altre discipline (lotto 3, 06/10) ----------

    private static PainAdaptation.Sore legs(LocalDate day) {
        return new PainAdaptation.Sore(java.util.Set.of(app.myono.model.SorenessArea.LEGS), 4, day);
    }

    /** Luca, 06/10: «tutta questa logica dei 3 lotti deve funzionare per tutti gli sport». */
    @Test
    @DisplayName("gambe 4/5 lunedì: la corsa di lunedì e di martedì (a 3) il 5% in meno; mercoledì (a 2), il nuoto, la palestra no")
    void domsShortenWhatLoadsThoseMusclesForTwoDays() {
        PainAdaptation.Planned today = run(MON, SessionKind.EASY_RUN, "10");
        PainAdaptation.Planned tomorrow = run(MON.plusDays(1), SessionKind.QUALITY, "8");
        PainAdaptation.Planned thirdDay = run(MON.plusDays(2), SessionKind.EASY_RUN, "10");
        PainAdaptation.Planned swim = other(SportType.SWIMMING, MON, "2", null);
        PainAdaptation.Planned gym = gym(MON, UUID.randomUUID());
        PainAdaptation.Planned bare = other(SportType.RUNNING, MON.plusDays(1), null, null);
        PainAdaptation.Planned metcon = new PainAdaptation.Planned(UUID.randomUUID(), SportType.TRAINING,
                SessionKind.METCON, MON.plusDays(1), null, (short) 45, null);

        List<PainAdaptation.Row> rows = PainAdaptation.domsRows(legs(MON), MON,
                List.of(today, tomorrow, thirdDay, swim, gym, bare, metcon));

        assertThat(rows).extracting(row -> row.session().id()).containsExactly(today.id(), tomorrow.id(), metcon.id());
        assertThat(rows.get(0).reduce().km()).as("il 5% in meno (30/11; era il 20%)").isEqualByComparingTo("9.5");
        assertThat(rows.get(2).reduce().min()).as("45 minuti il 5% in meno, a cinque minuti").isEqualTo(40);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.drop()).isNull();
            assertThat(row.easy()).isFalse();
        });
        assertThat(PainAdaptation.domsRows(new PainAdaptation.Sore(java.util.Set.of(app.myono.model.SorenessArea.LEGS), 3,
                MON), MON, List.of(tomorrow))).as("a 3 oggi, martedì è a 2: normale").isEmpty();
        assertThat(PainAdaptation.domsRows(new PainAdaptation.Sore(java.util.Set.of(app.myono.model.SorenessArea.LEGS), 5,
                MON), MON, List.of(today)).get(0).reduce().km()).as("a 5, il 10% in meno").isEqualByComparingTo("9");
    }

    /**
     * Dal 30/11 (DA-FARE §115 E): i DOMS sono una voce loro, dal check-up e dalla chat, e scendono di un punto al giorno. Luca:
     * «DOMS 3-4 5% in meno, DOMS 5 10% in meno, DOMS 1-2 rimane uguale»; «una DOMS a 4 dopo 2 giorni va a 2 e si ricomincia
     * ad allenarsi normale».
     */
    @Test
    @DisplayName("i DOMS contano da 3, scendono di un punto al giorno; 3-4 il 5% in meno, 5 il 10%, 1-2 niente")
    void whichDomsCount() {
        LocalDate tuesday = MON.plusDays(1);
        var legs = new app.myono.repository.DomsRepository.Doms(app.myono.model.SorenessArea.LEGS, 4, tuesday);

        assertThat(PainAdaptation.Sore.of(java.util.List.of(legs), tuesday)).get()
                .satisfies(sore -> {
                    assertThat(sore.parts()).containsExactlyInAnyOrder(BodyArea.QUADS, BodyArea.HAMSTRINGS);
                    assertThat(sore.level()).isEqualTo(4);
                });
        assertThat(PainAdaptation.Sore.of(java.util.List.of(legs), tuesday.plusDays(1))).get()
                .satisfies(sore -> assertThat(sore.level()).as("il giorno dopo, 3").isEqualTo(3));
        assertThat(PainAdaptation.Sore.of(java.util.List.of(legs), tuesday.plusDays(2))).as("due giorni dopo, 2: normale")
                .isEmpty();
        assertThat(PainAdaptation.Sore.of(java.util.List.of(new app.myono.repository.DomsRepository.Doms(
                app.myono.model.SorenessArea.CHEST, 2, tuesday)), tuesday)).isEmpty();
        assertThat(PainAdaptation.Sore.of(java.util.List.of(), tuesday)).isEmpty();

        assertThat(PainAdaptation.domsKeeps(2)).isEqualByComparingTo("1");
        assertThat(PainAdaptation.domsKeeps(3)).isEqualByComparingTo("0.95");
        assertThat(PainAdaptation.domsKeeps(4)).isEqualByComparingTo("0.95");
        assertThat(PainAdaptation.domsKeeps(5)).isEqualByComparingTo("0.90");
    }
}
