package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.CycleWeek;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La periodizzazione e' un conto, e un conto si verifica con dei numeri.
 *
 * <p>Il motivo per cui esiste questa classe invece di un prompt: <i>"l'AI scompone i mesi rimanenti
 * in blocchi di periodizzazione"</i> — ma un modello che divide diciassette settimane in quattro
 * fasi restituisce una divisione plausibile, non la stessa divisione due volte. Questi test sono la
 * prova che la divisione e' sempre la stessa, ed e' l'unica cosa che una prova puo' dire di un conto
 * e non puo' dire di un giudizio.
 */
class PeriodisationTest {

    /** Un lunedi', cosi' il blocco parte allineato e i confini si leggono senza aritmetica. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    private static List<CycleWeek> block(RaceGoal goal, int weeks) {
        return Periodisation.of(goal, MONDAY, MONDAY.plusWeeks(weeks - 1).plusDays(6));
    }

    private static List<CyclePhase> phases(List<CycleWeek> block) {
        return block.stream().map(CycleWeek::phase).toList();
    }

    private static long count(List<CycleWeek> block, CyclePhase phase) {
        return block.stream().filter(week -> week.phase() == phase).count();
    }

    @Test
    @DisplayName("dodici settimane a Hyrox: la quarta è accumulo, come nell'esempio dell'atleta")
    void theFourthOfTwelveIsTheOneInTheExample() {
        List<CycleWeek> block = block(RaceGoal.HYROX, 12);

        assertThat(block).hasSize(12);
        CycleWeek fourth = block.get(3);
        assertThat(fourth.number()).isEqualTo(4);
        assertThat(fourth.total()).isEqualTo(12);
        assertThat(fourth.phase()).isEqualTo(CyclePhase.BUILD);
        assertThat(fourth.deload())
                .as("«Settimana 4 di 12: Accumulo Volume» — non «scarico»")
                .isFalse();
        assertThat(fourth.phaseKey()).isEqualTo("build");
    }

    @Test
    @DisplayName("le quattro fasi arrivano in ordine e nessuna settimana resta senza")
    void thePhasesArriveInOrder() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int weeks = 1; weeks <= 40; weeks++) {
                List<CycleWeek> block = block(goal, weeks);

                assertThat(block).as(goal + " su " + weeks + " settimane").hasSize(weeks);
                assertThat(phases(block))
                        .as("l'ordine delle fasi non torna mai indietro")
                        .isSortedAccordingTo((a, b) -> Integer.compare(a.ordinal(), b.ordinal()));
                assertThat(block.get(weeks - 1).phase())
                        .as("si corre nello scarico, sempre")
                        .isEqualTo(CyclePhase.TAPER);
                for (int i = 0; i < weeks; i++) {
                    assertThat(block.get(i).number()).isEqualTo(i + 1);
                    assertThat(block.get(i).total()).isEqualTo(weeks);
                }
            }
        }
    }

    @Test
    @DisplayName("lo scarico si conta dalla fine: tre settimane per la maratona, sempre")
    void theTaperIsCountedFromTheRace() {
        assertThat(count(block(RaceGoal.MARATHON, 12), CyclePhase.TAPER)).isEqualTo(3);
        assertThat(count(block(RaceGoal.MARATHON, 16), CyclePhase.TAPER)).isEqualTo(3);
        assertThat(count(block(RaceGoal.MARATHON, 24), CyclePhase.TAPER)).isEqualTo(3);
        assertThat(count(block(RaceGoal.MARATHON, 40), CyclePhase.TAPER))
                .as("un blocco lungo il doppio non scarica il doppio: e' l'errore che manda"
                        + " in gara un atleta stanco")
                .isEqualTo(3);

        assertThat(count(block(RaceGoal.HALF_MARATHON, 16), CyclePhase.TAPER)).isEqualTo(2);
        assertThat(count(block(RaceGoal.HYROX, 16), CyclePhase.TAPER)).isEqualTo(2);
    }

    @Test
    @DisplayName("solo la base si allunga quando c'è più tempo")
    void onlyTheBaseGrowsWithTime() {
        List<CycleWeek> shortBlock = block(RaceGoal.MARATHON, 12);
        List<CycleWeek> longBlock = block(RaceGoal.MARATHON, 24);

        assertThat(count(longBlock, CyclePhase.TAPER)).isEqualTo(count(shortBlock, CyclePhase.TAPER));
        assertThat(count(longBlock, CyclePhase.PEAK)).isEqualTo(count(shortBlock, CyclePhase.PEAK));
        assertThat(count(longBlock, CyclePhase.BASE))
                .as("il tempo in piu' si spende dove non costa: nella base")
                .isGreaterThan(count(shortBlock, CyclePhase.BASE));
    }

    /**
     * Chi si iscrive a una maratona fra cinque settimane non ha tre settimane di scarico da
     * spendere. Senza il freno, un blocco corto sarebbe quasi tutto rifinitura di un lavoro mai
     * fatto.
     */
    @Test
    @DisplayName("un blocco corto non è quasi tutto scarico")
    void aShortBlockIsNotMostlyTaper() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int weeks = 2; weeks <= 8; weeks++) {
                List<CycleWeek> block = block(goal, weeks);
                assertThat(count(block, CyclePhase.TAPER))
                        .as(goal + " su " + weeks + " settimane")
                        .isLessThanOrEqualTo(Math.max(1, weeks / 2));
            }
        }
    }

    @Test
    @DisplayName("lo scarico chiude una fase, non la spezza a metà")
    void aDeloadClosesAPhase() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int weeks = 1; weeks <= 40; weeks++) {
                for (CycleWeek week : block(goal, weeks)) {
                    if (!week.deload()) {
                        continue;
                    }
                    assertThat(week.phase())
                            .as("nel picco e nello scarico non si scarica")
                            .isIn(CyclePhase.BASE, CyclePhase.BUILD);
                    assertThat(week.phaseKey())
                            .as("e l'etichetta lo dice, invece di dire il contrario")
                            .isEqualTo("deload");
                }
            }
        }
    }

    @Test
    @DisplayName("le settimane sono quelle della striscia in home: lunedì a domenica, attaccate")
    void theWeeksAreTheOnesOnTheHomePage() {
        // Mercoledi': il blocco comincia comunque dal lunedi' di quella settimana, se no le settimane
        // del blocco e quelle della striscia sarebbero sfalsate per sempre.
        List<CycleWeek> block =
                Periodisation.of(RaceGoal.HYROX, MONDAY.plusDays(2), MONDAY.plusWeeks(11).plusDays(6));

        assertThat(block.get(0).monday()).isEqualTo(MONDAY);
        for (CycleWeek week : block) {
            assertThat(week.monday().getDayOfWeek().getValue()).isEqualTo(1);
            assertThat(week.sunday()).isEqualTo(week.monday().plusDays(6));
        }
        for (int i = 1; i < block.size(); i++) {
            assertThat(block.get(i).monday()).isEqualTo(block.get(i - 1).sunday().plusDays(1));
        }
    }

    @Test
    @DisplayName("la settimana della gara è l'ultima, e sa di esserlo")
    void theRaceWeekKnowsIt() {
        LocalDate race = MONDAY.plusWeeks(11).plusDays(3);
        List<CycleWeek> block = Periodisation.of(RaceGoal.HYROX, MONDAY, race);

        CycleWeek raceWeek = Periodisation.weekOn(block, race).orElseThrow();
        assertThat(raceWeek.isRaceWeek()).isTrue();
        assertThat(raceWeek.weeksToGo()).isEqualTo(1);
        assertThat(raceWeek.number()).isEqualTo(block.size());

        assertThat(Periodisation.weekOn(block, MONDAY).orElseThrow().weeksToGo())
                .isEqualTo(block.size());
    }

    /**
     * Una pagina senza blocco e' una pagina normale — quella che l'applicazione ha sempre mostrato.
     * Per questo e' una lista vuota e non un'eccezione.
     */
    @Test
    @DisplayName("niente gara, niente blocco, e nessuna eccezione")
    void nothingToPeriodiseIsNotAnError() {
        assertThat(Periodisation.of(null, MONDAY, MONDAY.plusWeeks(8))).isEmpty();
        assertThat(Periodisation.of(RaceGoal.MARATHON, null, MONDAY.plusWeeks(8))).isEmpty();
        assertThat(Periodisation.of(RaceGoal.MARATHON, MONDAY, null)).isEmpty();
        assertThat(Periodisation.of(RaceGoal.MARATHON, MONDAY, MONDAY.minusDays(1)))
                .as("una gara prima dell'inizio")
                .isEmpty();
        assertThat(Periodisation.weekOn(List.of(), MONDAY)).isEmpty();
    }

    @Test
    @DisplayName("la gara di oggi: una settimana sola, ed è quella della gara")
    void aRaceThisWeekIsOneWeek() {
        List<CycleWeek> block = Periodisation.of(RaceGoal.MARATHON, MONDAY, MONDAY.plusDays(3));

        assertThat(block).hasSize(1);
        assertThat(block.get(0).phase()).isEqualTo(CyclePhase.TAPER);
        assertThat(block.get(0).isRaceWeek()).isTrue();
    }
}
