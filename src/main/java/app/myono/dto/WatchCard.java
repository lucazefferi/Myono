package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La carta «Dall'orologio» di una seduta a blocchi (09/10, il mock «corsa finita con i giri»): l'allenamento dell'orologio
 * a cui la seduta si e' unita, da dove viene, quante ripetute i suoi giri hanno riempito, e quante ripetute sono state nel
 * passo della scheda. I conti sono qui e non nel template.
 *
 * @param title    il nome dell'allenamento come l'ha dato l'orologio, o null
 * @param source   la fonte: {@code FIT_UPLOAD}, {@code HEALTH_CONNECT}, {@code HEALTHKIT}
 * @param km       i chilometri misurati, con un decimale, o null
 * @param filled   i tempi che vengono da un giro, riscaldamento e defaticamento compresi
 * @param onPace   le ripetute di lavoro nel passo, fra quelle con un tempo e un bersaglio
 * @param measured le ripetute di lavoro con un tempo e un bersaglio: zero, e la riga del passo non c'e'
 * @param over     quelle sopra il passo, con i secondi
 * @param brand    la marca dell'app che l'ha registrato sul telefono ({@link app.myono.model.DeviceBrand}), o null
 */
public record WatchCard(String title, String source, BigDecimal km, int filled, int onPace, int measured,
        List<Over> over, String brand) {

    /** Senza la marca: un {@code .FIT}, un telefono che non l'ha riconosciuta, le prove che non la guardano. */
    public WatchCard(String title, String source, BigDecimal km, int filled, int onPace, int measured, List<Over> over) {
        this(title, source, km, filled, onPace, measured, over, null);
    }

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WatchCard {
        over = over == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(over));
    }

    /** Una ripetuta sopra il passo: il suo numero nel blocco, e di quanti secondi. */
    public record Over(int number, int seconds) {
    }

    /**
     * La carta dai blocchi della seduta.
     *
     * @param secondsPerKm quanto sopra il bersaglio vale ancora «nel passo», al chilometro
     */
    public static WatchCard of(String title, String source, BigDecimal metres, List<WorkoutBlockLogView> blocks,
            int secondsPerKm) {
        return of(title, source, null, metres, blocks, secondsPerKm);
    }

    /** La carta, con la marca dell'app del telefono: «Abbinata all'allenamento arrivato da Garmin» (05/12). */
    public static WatchCard of(String title, String source, String brand, BigDecimal metres,
            List<WorkoutBlockLogView> blocks, int secondsPerKm) {
        int filled = 0;
        int onPace = 0;
        int measured = 0;
        List<Over> over = new ArrayList<>();
        for (WorkoutBlockLogView block : blocks) {
            for (WorkoutBlockRepView rep : block.reps()) {
                if (rep.lap() != null) {
                    filled++;
                }
                // Il passo si conta sulle ripetute di lavoro: il riscaldamento a 6:00 non e' una ripetuta «nel passo».
                Integer above = block.kind() == app.myono.model.TrainingPlanBlock.Kind.WORK
                        ? block.secondsOverPace(rep) : null;
                if (above == null) {
                    continue;
                }
                measured++;
                if (above <= Math.round(secondsPerKm * block.planOf(rep).distanceM() / 1000.0)) {
                    onPace++;
                } else {
                    over.add(new Over(rep.number(), above));
                }
            }
        }
        BigDecimal km = metres == null ? null
                : metres.divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP);
        return new WatchCard(title == null || title.isBlank() ? null : title.strip(), source, km, filled, onPace,
                measured, List.copyOf(over), app.myono.model.DeviceBrand.ofId(brand).map(app.myono.model.DeviceBrand::id)
                        .orElse(null));
    }

    /**
     * La chiave del nome della fonte: «File .FIT», «Salute»; e dal 05/12 la marca, quando il telefono l'ha riconosciuta -
     * «Garmin» invece di «Salute» (Luca: «Etichetta myono+salute o myono+garmin, myono+suunto ecc»).
     */
    public String sourceKey() {
        if (brand != null) {
            return "source.brand." + brand;
        }
        return "source." + source.toLowerCase(Locale.ROOT);
    }

    /** «4 (+9″), 6 (+7″)»: le ripetute sopra il passo, per la riga della carta. */
    public String overList() {
        return over.stream().map(one -> one.number() + " (+" + one.seconds() + "″)")
                .reduce((left, right) -> left + ", " + right).orElse("");
    }
}
