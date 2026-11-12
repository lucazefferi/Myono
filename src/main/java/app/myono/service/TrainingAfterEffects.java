package app.myono.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.myono.dto.HistoryRow;
import app.myono.model.DailyCheckIn;
import app.myono.model.SorenessArea;
import app.myono.model.SportType;

/**
 * Cosa succede all'atleta dopo un certo modo di allenarsi: la prima abitudine che incrocia due tabelle.
 *
 * <p>L'esempio di Luca, 03/10: <i>«Luca solitamente quando corre due giorni di fila riporta dolore al
 * ginocchio»</i>. Nessuna tabella lo dice da sola - gli allenamenti stanno in una, il dolore nel
 * check-up del mattino dopo - e nessuna delle famiglie di {@link HabitEvidence} guardava due tabelle
 * insieme. Qui si guarda: lo schema sono due giorni di corsa consecutivi, l'effetto è una zona dolente
 * segnata nel check-up entro due giorni dalla seconda corsa.
 *
 * <p><b>Tre soglie, perché una correlazione finta è peggio di nessuna.</b> Lo schema deve essere
 * ricorso almeno {@value #MIN_OCCURRENCES} volte nella finestra; l'effetto deve seguire almeno il
 * {@value #FOLLOWED_AT_LEAST_PERCENT}% delle ricorrenze; e nei giorni di check-up <em>fuori</em>
 * dall'ombra dello schema la stessa zona deve comparire in meno del {@value #ELSEWHERE_AT_MOST_PERCENT}%
 * dei casi - altrimenti il ginocchio fa male comunque, e dire «dopo due corse di fila» sarebbe
 * inventare la causa. Le tre cifre sono i default del piano (<code>docs/lavoro/CONTESTO-E-ABITUDINI.md</code>,
 * lotto B7), da confermare con Davide: una regola di allenamento, non di codice.
 *
 * <p>Il dolore riportato nel check-up è l'atleta che lo dice: la frase che ne esce («tende a riportare
 * indolenzimento a…») è un fatto sul suo registro, non una diagnosi (<code>MODELLO.md</code> §2).
 *
 * <p>Funzione pura di due liste e di un fuso, come {@code LoadProgression}: {@code TrainingAfterEffectsTest}
 * la prova con tabelle di giorni.
 */
final class TrainingAfterEffects {

    /**
     * Sei mesi, come tutto il riassunto lungo ({@link LongMemory}): abbastanza perché «tre volte» sia
     * un'abitudine anche per chi corre di fila di rado. Il rovescio, da sentire con Davide: un'abitudine
     * che non vale più cade più lentamente, perché le ricorrenze vecchie pesano per sei mesi.
     */
    static final int WINDOW_DAYS = LongMemory.WEEKS * 7;

    /** Quante volte lo schema deve essere ricorso prima che si dica qualcosa. */
    static final int MIN_OCCURRENCES = 3;

    /** Quante ricorrenze, su cento, devono essere seguite dall'effetto. */
    static final int FOLLOWED_AT_LEAST_PERCENT = 60;

    /** Quanti check-up, su cento, fuori dall'ombra dello schema possono avere la stessa zona dolente. */
    static final int ELSEWHERE_AT_MOST_PERCENT = 30;

    /** L'ombra dello schema: i giorni dopo la seconda corsa in cui un dolore si attribuisce a lei. */
    static final int EFFECT_WITHIN_DAYS = 2;

    /** Al più due zone per notte: oltre, è un atleta a cui fa male tutto, e la frase giusta è un'altra. */
    static final int MAX_FACTS = 2;

    private TrainingAfterEffects() {
    }

    /**
     * I fatti che allenamenti e check-up reggono insieme, o niente.
     *
     * @param workouts gli allenamenti della finestra, in qualunque ordine
     * @param checkIns i check-up della finestra, in qualunque ordine
     * @param zone     il fuso dell'atleta, per sapere in che giorno è caduta una corsa
     */
    static List<HabitFact> of(List<HistoryRow> workouts, List<DailyCheckIn> checkIns, ZoneId zone) {
        if (workouts == null || checkIns == null || workouts.isEmpty() || checkIns.isEmpty()) {
            return List.of();
        }

        Set<LocalDate> runDays = new HashSet<>();
        for (HistoryRow workout : workouts) {
            if (!workout.isGym() && SportType.RUNNING.name().equals(workout.sport())) {
                runDays.add(workout.when().atZone(zone).toLocalDate());
            }
        }
        // Lo schema, per il giorno in cui si chiude: la seconda di due corse consecutive.
        List<LocalDate> occurrences = runDays.stream()
                .filter(day -> runDays.contains(day.minusDays(1)))
                .sorted()
                .toList();
        if (occurrences.size() < MIN_OCCURRENCES) {
            return List.of();
        }
        Set<LocalDate> shadow = new HashSet<>();
        for (LocalDate day : occurrences) {
            for (int after = 1; after <= EFFECT_WITHIN_DAYS; after++) {
                shadow.add(day.plusDays(after));
            }
        }

        Map<SorenessArea, Set<LocalDate>> sore = new EnumMap<>(SorenessArea.class);
        Set<LocalDate> checkInDays = new HashSet<>();
        for (DailyCheckIn day : checkIns) {
            checkInDays.add(day.getCheckInDate());
            for (SorenessArea area : SorenessArea.fromMask(day.getSorenessAreasMask())) {
                sore.computeIfAbsent(area, a -> new HashSet<>()).add(day.getCheckInDate());
            }
        }
        long checkInsElsewhere = checkInDays.stream().filter(day -> !shadow.contains(day)).count();

        List<HabitFact> facts = new ArrayList<>();
        for (Map.Entry<SorenessArea, Set<LocalDate>> entry : sore.entrySet()) {
            Set<LocalDate> soreDays = entry.getValue();
            long followed = occurrences.stream().filter(day -> {
                for (int after = 1; after <= EFFECT_WITHIN_DAYS; after++) {
                    if (soreDays.contains(day.plusDays(after))) {
                        return true;
                    }
                }
                return false;
            }).count();
            if (followed * 100 < occurrences.size() * (long) FOLLOWED_AT_LEAST_PERCENT) {
                continue;
            }
            long soreElsewhere = soreDays.stream().filter(day -> !shadow.contains(day)).count();
            // Senza giorni di confronto non si può dire che fuori dallo schema non succede: si tace.
            if (checkInsElsewhere == 0
                    || soreElsewhere * 100 >= checkInsElsewhere * (long) ELSEWHERE_AT_MOST_PERCENT) {
                continue;
            }
            SorenessArea area = entry.getKey();
            facts.add(HabitFact.about("after.run.consecutive.sore." + area.name().toLowerCase(Locale.ROOT),
                    "habit.after.run.consecutive.sore", area)
                    .withDetail("habit.detail.after", followed, occurrences.size(), WINDOW_DAYS / 7));
            if (facts.size() >= MAX_FACTS) {
                break;
            }
        }
        return List.copyOf(facts);
    }
}
