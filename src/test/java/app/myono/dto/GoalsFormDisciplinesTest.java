package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.SportType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The round trip between the stored disciplines and the rows the goals form shows.
 *
 * <p>They used to be on the profile, between a height and a heart rate. "Three gym sessions and
 * three runs a week" is an intention rather than a measurement: it belongs with the goals it serves,
 * and it is the denominator of the percentage the dashboard prints.
 *
 * <p>The awkward part is unchanged: the form has to render a row for every sport, ticked or not — a
 * checkbox that is off still needs to exist — while only the ticked ones may be stored. Getting
 * that backwards would either lose the athlete's selection on save or store every sport as trained.
 */
class GoalsFormDisciplinesTest {

    private static GoalsForm formWith(List<AthleteDiscipline> chosen) {
        return GoalsForm.of(List.of(), null, chosen);
    }

    /**
     * Quelle che un atleta può dire di allenare, non le sette che un'attività può essere.
     *
     * <p>Erano quattro: bicicletta, nuoto e "altro allenamento" erano usciti perché più a valle
     * nessuno sapeva farci niente — nessuna scheda da scrivere, nessuna distanza da confrontare.
     *
     * <p><b>Il nuoto è rientrato, su richiesta</b> — <i>"aggiungilo alla selezione discipline e
     * obiettivi"</i> — e la ragione per cui era uscito è cambiata per metà: non c'è ancora una
     * scheda da scrivere per una vasca, ma le sedute a settimana si contano per qualsiasi
     * disciplina, quindi chi dichiara due vasche le vede nella percentuale e nella striscia come
     * chiunque altro. La bicicletta resta fuori: nessuno l'ha chiesta.
     *
     * <p>L'ordine è quello in cui la pagina le elenca, e il test lo fissa: è anche l'ordine in cui
     * due discipline dello stesso giorno si leggono nella striscia (vedi {@code readingOrder}), che
     * è una seconda cosa che si romperebbe in silenzio.
     */
    @Test
    @DisplayName("every declarable sport gets a row, ticked or not")
    void everySportIsOffered() {
        GoalsForm form = formWith(List.of());

        // Le otto (il nuoto è uscito il 12/12), e in fondo la riga della disciplina che l'app non ha (28/11, V261), che non è una tessera.
        assertThat(form.getDisciplines()).hasSize(SportType.declarable().size() + 1);
        assertThat(form.getDisciplines())
                .extracting(DisciplineChoice::getSport)
                .containsExactly("RUNNING", "TRAIL", "STRENGTH", "WALKING", "HIKING", "HYROX", "OCR", "CROSSFIT",
                        "OTHER");
        assertThat(form.getDisciplines()).filteredOn(row -> !row.isOwnDiscipline())
                .allSatisfy(row -> assertThat(row.isSelected()).isFalse());
        assertThat(form.selectedDisciplines()).isEmpty();
    }

    /**
     * OTHER is where unrecognised imports land, and since 28/11 also the discipline the athlete writes in the entrance
     * («La tua disciplina non è tra queste? Inseriscila qui»): stored only with a name, and the name is cleaned as a
     * session's «Altro» is, because it reaches the coach.
     */
    @Test
    @DisplayName("OTHER is stored only with its name, cleaned")
    void otherIsOnlyAWrittenDiscipline() {
        GoalsForm form = formWith(List.of());
        DisciplineChoice own = row(form, SportType.OTHER);
        assertThat(own.isOwnDiscipline()).isTrue();
        assertThat(form.selectedDisciplines()).as("senza nome non c'è niente da tenere").isEmpty();

        own.setSportName("  Moto\"cross  ");
        own.setYearsTraining(4);
        assertThat(form.selectedDisciplines()).singleElement().satisfies(stored -> {
            assertThat(stored.sport()).isEqualTo(SportType.OTHER);
            assertThat(stored.ownName()).isEqualTo("Moto cross");
            assertThat(stored.level().yearsTraining()).isEqualTo(4);
        });
    }

    /** A tile of the entrance that has no row in the form would be drawn on nothing. */
    @Test
    @DisplayName("the entrance's five tiles are declarable sports")
    void theEntranceShowsSportsWeHave() {
        assertThat(DisciplineChoice.AT_THE_DOOR).hasSize(5).doesNotHaveDuplicates();
        assertThat(SportType.declarable()).containsAll(DisciplineChoice.AT_THE_DOOR);
    }

    /** Due righe dello stesso sport in una richiesta scritta a mano: la prima vince, come in of(), e non due INSERT. */
    @Test
    @DisplayName("two rows of one sport store one")
    void oneSportIsStoredOnce() {
        GoalsForm form = formWith(List.of());
        DisciplineChoice first = new DisciplineChoice(SportType.OTHER);
        first.setSelected(true);
        first.setSportName("Motocross");
        DisciplineChoice second = new DisciplineChoice(SportType.OTHER);
        second.setSelected(true);
        second.setSportName("Enduro");
        List<DisciplineChoice> rows = new java.util.ArrayList<>(List.of(first, second));
        rows.add(null);
        form.setDisciplines(rows);
        assertThat(form.selectedDisciplines()).extracting(AthleteDiscipline::ownName).containsExactly("Motocross");
    }

    @Test
    @DisplayName("a stored OTHER comes back with its name and years")
    void aWrittenDisciplineComesBack() {
        GoalsForm form = formWith(List.of(new AthleteDiscipline(SportType.OTHER, null, null,
                new AthleteDiscipline.Level(6, null, null, null, null, null, null, null, null), "Motocross")));
        DisciplineChoice own = row(form, SportType.OTHER);
        assertThat(own.getSportName()).isEqualTo("Motocross");
        assertThat(own.getYearsTraining()).isEqualTo(6);
        assertThat(form.selectedDisciplines()).extracting(AthleteDiscipline::ownName).containsExactly("Motocross");
    }

    @Test
    @DisplayName("stored disciplines come back ticked, with their targets")
    void storedDisciplinesArePreselected() {
        GoalsForm form = formWith(List.of(
                new AthleteDiscipline(SportType.RUNNING, new BigDecimal("45.00"), 4),
                new AthleteDiscipline(SportType.STRENGTH, null, 3)));

        DisciplineChoice running = row(form, SportType.RUNNING);
        assertThat(running.isSelected()).isTrue();
        assertThat(running.getWeeklyKm()).isEqualByComparingTo("45.00");

        DisciplineChoice strength = row(form, SportType.STRENGTH);
        assertThat(strength.isSelected()).isTrue();
        assertThat(strength.getWeeklySessions()).isEqualTo(3);

        assertThat(row(form, SportType.WALKING).isSelected()).isFalse();
    }

    @Test
    @DisplayName("only ticked rows are stored")
    void unselectedRowsAreDropped() {
        GoalsForm form = formWith(List.of());
        row(form, SportType.RUNNING).setSelected(true);
        row(form, SportType.RUNNING).setWeeklyKm(new BigDecimal("40"));

        assertThat(form.selectedDisciplines())
                .singleElement()
                .satisfies(discipline -> {
                    assertThat(discipline.sport()).isEqualTo(SportType.RUNNING);
                    assertThat(discipline.weeklyKm()).isEqualByComparingTo("40");
                });
    }

    /**
     * Kilometres must not reach a sport that has no distance.
     *
     * <p>Sessions are asked of every sport now, and that is the fix rather than a loosening: a
     * runner who had written "15 km a week" used to declare no sessions at all, so the dashboard's
     * percentage — which counts sessions — silently left their running out of both the numerator
     * and the denominator, and an athlete training six times a week read "0% of the 3 sessions you
     * set yourself".
     *
     * <p>What has not loosened is the other direction. A number left in the km box by ticking,
     * typing, unticking and ticking a different sport must not be stored against a gym session.
     * The database has a CHECK for the ranges and nothing that could catch kilometres of barbell.
     */
    @Test
    @DisplayName("kilometres are dropped for a sport that has no distance; sessions are kept for all")
    void kilometresNeverReachASportWithoutDistance() {
        GoalsForm form = formWith(List.of());

        DisciplineChoice strength = row(form, SportType.STRENGTH);
        strength.setSelected(true);
        strength.setWeeklySessions(4);
        strength.setWeeklyKm(new BigDecimal("999")); // left over from another row

        DisciplineChoice running = row(form, SportType.RUNNING);
        running.setSelected(true);
        running.setWeeklyKm(new BigDecimal("50"));
        running.setWeeklySessions(3);

        assertThat(form.selectedDisciplines()).satisfiesExactlyInAnyOrder(
                d -> {
                    assertThat(d.sport()).isEqualTo(SportType.STRENGTH);
                    assertThat(d.weeklySessions()).isEqualTo(4);
                    assertThat(d.weeklyKm())
                            .as("there are no kilometres of bench press")
                            .isNull();
                },
                d -> {
                    assertThat(d.sport()).isEqualTo(SportType.RUNNING);
                    assertThat(d.weeklyKm()).isEqualByComparingTo("50");
                    assertThat(d.weeklySessions())
                            .as("a runner's sessions are what the dashboard percentage counts")
                            .isEqualTo(3);
                });
    }

    private static DisciplineChoice row(GoalsForm form, SportType sport) {
        return form.getDisciplines().stream()
                .filter(choice -> sport.id().equals(choice.getSport()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no row for " + sport));
    }
}
