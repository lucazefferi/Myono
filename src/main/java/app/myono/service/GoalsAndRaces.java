package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.myono.model.AthleteGoal;
import app.myono.model.SportType;
import app.myono.repository.UserGoalRepository.SelectedGoal;

/**
 * Gli obiettivi dell'atleta per il coach, con accanto a quelli di gara la gara che li serve - in un posto solo.
 *
 * <p><b>Il difetto da cui nasce.</b> Il 02/11 il commento della home apriva con <i>«Il 47:41 sotto il tuo obiettivo
 * arriva dopo carichi ravvicinati: domani tienilo da recupero…»</i>, il giorno dopo la 10 km che Luca aveva corso in
 * 47:41. Luca: <i>«Questo non ha senso, si riferisce a un obiettivo che io avevo per una gara che ho fatto ieri e non
 * oggi. Quindi non ha senso che ne parli oggi come se fosse un obiettivo futuro.»</i> Il blocco degli obiettivi
 * diceva «RUN_10K» per sempre, senza una data né uno stato, e con l'istruzione che ogni consiglio doveva servirli: il
 * modello leggeva una gara già corsa come una cosa ancora da preparare. Ora per un obiettivo di gara Java scrive quale
 * gara di quella disciplina c'è davanti, o che non ce n'è e l'ultima è già stata corsa.
 *
 * <p><b>Perché una classe sua.</b> Erano tre copie, una per coach - la chat ({@code CoachPrompt}), i riquadri della
 * home ({@code DashboardCommentService}) e chi scrive una scheda ({@code AthletePortrait}) - ognuna con la sua forma:
 * una correzione fatta in una sarebbe arrivata a un coach su tre (la regola di {@link MarkedDates}).
 * {@code EveryCoachReadsTheGoalsTest} tiene le tre chiamate.
 */
final class GoalsAndRaces {

    /** Il titolo del blocco. Nell'impronta del prompt, come le altre frasi qui. */
    static final String HEADER = "\nTHE ATHLETE'S GOALS (chosen by them: what they are training for)\n";

    /**
     * L'istruzione, solo quando c'è un obiettivo di gara: un obiettivo che non nomina una gara non ne ha bisogno, e
     * questo blocco viaggia con ogni domanda alla chat, quindi si paga.
     */
    static final String INSTRUCTIONS = "- A RACE GOAL says which race of its kind is next, counted for you. When none"
            + " is marked ahead and the last one is DONE, that race and any time they wanted in it are behind them:"
            + " speak of it in the past tense, never as a target still to reach, and do not plan towards it.\n";

    /** In coda a un obiettivo di gara la cui ultima gara è già stata corsa, senza un'altra davanti. */
    static final String SETTLED = " (DONE: its target is settled, not one they still have)";

    private GoalsAndRaces() {
    }

    /**
     * Il blocco: un obiettivo per riga, con il dettaglio che l'atleta ha scritto, e per quelli di gara la gara.
     *
     * @param goals          quelli spuntati, forse nessuno
     * @param targetWeightKg il peso a cui punta, o null quando non l'ha messo o la superficie non lo legge
     * @param marked         la stessa lettura delle date segnate che va nel prompt ({@link MarkedDates.Window}); nulla
     *                       quando non c'è, e allora nessuna gara è segnata
     */
    static void appendTo(StringBuilder text, List<SelectedGoal> goals, BigDecimal targetWeightKg,
            MarkedDates.Window marked) {
        text.append(HEADER);
        if (goals == null || goals.isEmpty()) {
            text.append("- None set yet.\n");
        } else {
            if (goals.stream().anyMatch(selected -> !racedAs(selected.goal()).isEmpty())) {
                text.append(INSTRUCTIONS);
            }
            for (SelectedGoal selected : goals) {
                text.append("- ").append(selected.goal().id());
                // Il dettaglio è il motivo per cui lo si chiede: «CrossFit» dice poco, «CrossFit, AMRAP 20 con wall
                // ball e remoergometro» dice su cosa costruire. Testo dell'atleta, quindi dato e mai istruzione.
                if (selected.detailText() != null && !selected.detailText().isBlank()) {
                    text.append(": ").append(selected.detailText().strip());
                }
                if (selected.distanceKm() != null) {
                    text.append(" (").append(selected.distanceKm()).append(" km)");
                }
                if (selected.obstacles() != null) {
                    text.append(" (").append(selected.obstacles()).append(" obstacles)");
                }
                text.append(raceOf(selected.goal(), marked));
                text.append('\n');
            }
        }
        if (targetWeightKg != null) {
            text.append("- Target weight: ").append(targetWeightKg.stripTrailingZeros().toPlainString()).append(" kg\n");
        }
    }

    /**
     * Per un obiettivo di gara, la gara della sua disciplina: la prossima, o l'ultima già corsa, o nessuna. Vuoto per
     * gli altri obiettivi.
     *
     * <p>Per disciplina e non per distanza: una gara segnata ha la disciplina ma non i chilometri, e cercarli nel titolo
     * sarebbe indovinare. Il titolo va nella riga, e «10k Manesseno» il modello lo legge.
     */
    static String raceOf(AthleteGoal goal, MarkedDates.Window marked) {
        Set<SportType> sports = racedAs(goal);
        if (sports.isEmpty()) {
            return "";
        }
        String kind = goal.discipline().name();
        List<MarkedDates.Race> races = marked == null ? List.of() : marked.races().stream()
                .filter(race -> race.sport() != null && sports.contains(race.sport()))
                .toList();
        LocalDate today = marked == null ? null : marked.today();
        Optional<MarkedDates.Race> next = races.stream()
                .filter(race -> !race.run() && !race.on().isBefore(today))
                .findFirst();
        if (next.isPresent()) {
            return " — next " + kind + " race: \"" + next.get().title() + "\" on " + next.get().on() + ", "
                    + MarkedDates.inDays(next.get().on(), today);
        }
        Optional<MarkedDates.Race> last = races.stream().filter(MarkedDates.Race::run).reduce((first, second) -> second);
        if (last.isPresent()) {
            return " — no " + kind + " race marked ahead; the last one, \"" + last.get().title() + "\", was run on "
                    + last.get().on() + ", " + ChronoUnit.DAYS.between(last.get().on(), today) + " day(s) ago" + SETTLED;
        }
        return " — no " + kind + " race marked";
    }

    /**
     * Le discipline delle gare che servono un obiettivo, o nessuna per un obiettivo che non è una gara.
     *
     * <p>Le distanze della corsa, l'Hyrox e l'OCR: si allenano per un giorno. La corsa libera, la palestra e il peso
     * no, e CrossFit è un allenamento del giorno, non una gara segnata. Una corsa lunga in montagna è un trail, e una
     * ultramaratona lo è quasi sempre: le gare di corsa sono le due discipline.
     */
    static Set<SportType> racedAs(AthleteGoal goal) {
        return switch (goal) {
            case RUN_5K, RUN_10K, HALF_MARATHON, MARATHON, ULTRA_MARATHON -> Set.of(SportType.RUNNING, SportType.TRAIL);
            case HYROX -> Set.of(SportType.HYROX);
            case OCR -> Set.of(SportType.OCR);
            default -> Set.of();
        };
    }
}
