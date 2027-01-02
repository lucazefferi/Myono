package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymCard;
import app.myono.dto.PlanWeek;
import app.myono.dto.ProposedWeek;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.dto.SessionTint;
import app.myono.service.PlanProposals;

/**
 * What «Il tuo piano» says of a plan (01/01, {@link PlanPage}, {@link GymCarousel}). Davide: <i>«Non mette mai gambe...»</i>, <i>«Ci
 * vuole anche una spiegazione in alto… Per tutti i casi e le decisioni del modello»</i>.
 */
class ThePlanSaysWhyItIsSoTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

    private static ScannedExercise of(String catalogId, int sets) {
        return new ScannedExercise(catalogId, java.util.Collections.nCopies(sets, new ScannedSet("8", null, null)), null, catalogId);
    }

    private static final GymCard LEGS = new GymCard("Gambe", null, List.of(of("Barbell_Squat", 4), of("Leg_Press", 3),
            of("Barbell_Bench_Press_-_Medium_Grip", 2)));
    private static final GymCard CHEST = new GymCard("Petto", null, List.of(of("Barbell_Bench_Press_-_Medium_Grip", 4), of("Leg_Press", 3)));

    private static ProposedWeek.Session gym(GymCard card) {
        return new ProposedWeek.Session(SportType.STRENGTH, "sport-strength", null, card.name(), null, 60, card, null, null, false, "gym");
    }

    private static ProposedWeek.Session run() {
        return new ProposedWeek.Session(SportType.RUNNING, "running", "Lungo", null, "9 km", null, null, null, null, false,
                SessionTint.of("running", SessionKind.LONG_RUN));
    }

    private static ProposedWeek week(int number, Map<DayOfWeek, ProposedWeek.Session> sessions) {
        List<ProposedWeek.Day> days = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            days.add(new ProposedWeek.Day(MONDAY.plusWeeks(number - 1L).with(day), sessions.containsKey(day) ? List.of(sessions.get(day)) : List.of()));
        }
        return new ProposedWeek(days);
    }

    private static PlanPage.View view(SportType main, Object km, PlanWeek... weeks) {
        return PlanPagesForTests.of(new PlanProposals.Proposal(null, null, weeks[0].week(), List.of(weeks), null, null), main, km);
    }

    private static List<String> keys(PlanPage.View view) {
        return view.why().stream().map(why -> why.key().replace("plan.page.why.", "")).toList();
    }

    private static final Map<DayOfWeek, ProposedWeek.Session> MIXED = Map.of(DayOfWeek.MONDAY, gym(CHEST), DayOfWeek.WEDNESDAY, run(),
            DayOfWeek.FRIDAY, gym(LEGS));

    @Test
    @DisplayName("il principale, da quanti chilometri, le gambe, i giorni che cambiano, lo scarico: ogni frase solo quando è vera")
    void everyReasonOnlyWhenItHolds() {
        PlanWeek first = new PlanWeek(1, 3, false, 200, week(1, MIXED));
        PlanPage.View plain = view(null, null, first, new PlanWeek(2, 3, false, 210, week(2, MIXED)));
        assertThat(keys(plain)).as("lo stesso ogni settimana, senza scarico").containsExactly("sport", "sport", "legs.recall");
        PlanPage.View rich = view(SportType.STRENGTH, 20, first, new PlanWeek(2, 3, false, 210, week(2, Map.of(DayOfWeek.TUESDAY, gym(CHEST),
                DayOfWeek.WEDNESDAY, run(), DayOfWeek.FRIDAY, gym(LEGS)))), new PlanWeek(3, 3, true, 120, week(3, MIXED)));
        assertThat(keys(rich)).containsExactly("main", "sport.km", "legs.recall", "days", "deloads");
        assertThat(rich.legDays()).as("petto con una pressa non è un giorno di gambe").isEqualTo(1);
        assertThat(rich.legsOnce()).as("«Gambe una volta sola» non si dice con una pressa nella scheda del petto").isFalse();
        PlanPage.View once = view(null, null, new PlanWeek(1, 2, false, 90, week(1, Map.of(DayOfWeek.MONDAY, gym(LEGS), DayOfWeek.FRIDAY, run()))));
        assertThat(once.legsOnce()).isTrue();
        assertThat(keys(once)).contains("legs");
        assertThat(keys(view(SportType.RUNNING, null, first))).as("meno volte dell'altro: non si dice principale").doesNotContain("main");
        assertThat(keys(view(null, null, new PlanWeek(1, 1, false, 9, week(1, Map.of(DayOfWeek.MONDAY, gym(LEGS)))))))
                .as("senza corse le gambe non hanno un perché").containsExactly("sport");
    }

    @Test
    @DisplayName("uno sport scritto a mano ha il suo nome, e «il giorno prima niente gambe» si dice solo quando è così")
    void theirSportSaysItsName() {
        var match = new ProposedWeek.Session(SportType.OTHER, "sport-other", "Calcio", null, "90 min", null, null, null, null, true, "other");
        PlanPage.View rested = view(null, null, new PlanWeek(1, 1, false, 90, week(1, Map.of(DayOfWeek.MONDAY, gym(LEGS), DayOfWeek.THURSDAY, match))));
        assertThat(keys(rested)).containsExactly("sport", "sport", "own");
        assertThat(rested.why()).filteredOn(why -> why.key().endsWith("own")).allSatisfy(why -> assertThat(why.args()).containsExactly("Calcio"));
        assertThat(rested.why()).filteredOn(why -> why.key().endsWith(".sport")).anySatisfy(why -> assertThat(why.args()).contains("Calcio"));
        assertThat(keys(view(null, null, new PlanWeek(1, 1, false, 90, week(1, Map.of(DayOfWeek.MONDAY, gym(LEGS), DayOfWeek.TUESDAY, match))))))
                .containsExactly("sport", "sport");
    }

    @Test
    @DisplayName("le barre: la più alta è piena, la più leggera non sparisce, e la prima settimana corta non appiattisce le altre")
    void theBarsTellTheWeeksApart() {
        ProposedWeek week = week(1, MIXED);
        assertThat(view(null, null, new PlanWeek(1, 4, false, 20, week), new PlanWeek(2, 4, false, 300, week), new PlanWeek(3, 4, false, 330, week),
                new PlanWeek(4, 4, true, 200, week)).bars()).extracting(PlanPage.Bar::height).containsExactly(40, 85, 100, 40);
        assertThat(view(null, null, new PlanWeek(1, 2, false, 100, week), new PlanWeek(2, 2, false, 100, week)).bars())
                .as("tutte uguali").extracting(PlanPage.Bar::height).containsOnly(100);
    }

    @Test
    @DisplayName("i mesi: dal primo all'ultimo giorno di allenamento, ognuno con le sue settimane, e il carosello senza il test di forza")
    void theMonthsAndTheCards() {
        var test = new ProposedWeek.Session(SportType.STRENGTH, "sport-strength", "Test di forza", "Test di forza", null, null,
                new GymCard("Test di forza", null, List.of(of("Barbell_Squat", 3))), null, null, true, ProposedWeek.Session.TEST);
        PlanPage.View view = view(null, null, new PlanWeek(1, 2, false, 90, week(1, Map.of(DayOfWeek.FRIDAY, test, DayOfWeek.SATURDAY, gym(LEGS)))),
                new PlanWeek(2, 2, false, 90, week(2, MIXED)));
        assertThat(view.months()).as("dicembre non ha niente").hasSize(1);
        assertThat(view.months().get(0)).satisfies(month -> {
            assertThat(month.blanks()).as("il primo gennaio 2027 è un venerdì").isEqualTo(4);
            assertThat(List.of(month.firstWeek(), month.lastWeek())).containsExactly(1, 2);
            assertThat(month.days()).hasSize(31);
            assertThat(month.days().get(0).sessions()).containsExactly(test);
        });
        assertThat(view.cards()).extracting(item -> item.card().name()).containsExactly("Gambe", "Petto");
        assertThat(view.cardOf(test)).isEqualTo(-1);
        assertThat(view.cardOf(gym(CHEST))).isEqualTo(1);
    }

    @Test
    @DisplayName("una scheda dice le due parti che allena di più, e i giorni solo se ce l'hanno tutte")
    void whatACardSays() {
        GymCarousel carousel = PlanPagesForTests.carousel();
        assertThat(carousel.item(CHEST, "Lun", 60).zones()).containsExactly("catalog.zone.CHEST", "catalog.zone.LEGS");
        assertThat(carousel.item(LEGS, null, null).legs()).isTrue();
        GymCard monday = new GymCard("A", DayOfWeek.MONDAY, null, CHEST.exercises());
        assertThat(carousel.items(List.of(monday, CHEST), Locale.ITALIAN)).extracting(GymCarousel.Item::day).containsOnlyNulls();
        assertThat(carousel.items(List.of(monday, monday), Locale.ITALIAN)).extracting(GymCarousel.Item::day).containsOnly("lun");
    }

    @Test
    @DisplayName("le date di una settimana: un mese si dice una volta, due mesi con il loro nome")
    void theDatesOfAWeek() {
        assertThat(new PlanWeek(1, 2, false, 0, week(1, Map.of())).dates(Locale.ITALIAN)).isEqualTo("28 dic - 3 gen");
        assertThat(new PlanWeek(2, 2, false, 0, week(2, Map.of())).dates(Locale.ITALIAN)).isEqualTo("4-10 gennaio");
    }
}
