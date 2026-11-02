package app.hybrx.service;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.NutritionHistoryDay;

/**
 * Quello che l'atleta ha mangiato oggi e ieri, dal monitor del cibo, scritto per un coach che non e' quello del cibo.
 *
 * <p><b>Il difetto</b> (Luca, 28/10, con il riepilogo di una seduta di palestra: <i>«Perché dice che non ha i dati di
 * alimentazione? Il monitor nutrizionale c'è»</i>). Il riepilogo riceveva la seduta, gli infortuni e le note, e fra le
 * note l'abitudine «resta spesso sotto il proprio obiettivo di proteine»: il modello parlava di cibo e diceva di non
 * avere i numeri, perche' non li aveva. Scelta la B il 29/10: i numeri di oggi e di ieri, e non la frase che tace.
 *
 * <p><b>Perche' una classe e non un metodo privato</b>, come {@link OpenInjuries}: i numeri del cibo vivevano dentro al
 * riquadro del cibo della home, e un blocco che vive dentro una superficie e' un blocco che le altre non hanno.
 *
 * <p>I totali li fa {@link NutritionService} (il giorno del cibo, dalle 04:00 alle 04:00, e gli obiettivi in vigore);
 * qui solo le righe e le due regole che il modello deve sapere: questi sono i dati, e un giorno senza niente scritto
 * non e' un giorno senza mangiare.
 */
@Component
public class EatingFigures {

    /** L'istruzione del blocco: fa parte del testo che il modello legge, come una regola. */
    static final String HOW_TO_READ = "- These are their figures: when food bears on this session (fuel before it,"
            + " protein after it), use them and never say you do not have their nutrition data. Nothing logged is"
            + " not nothing eaten: say it was not recorded, do not scold, and leave food out if it adds nothing."
            // «Oggi risultano registrati 1482 kcal, 96 g di proteine, ... contro target di 2600 kcal, 185 g, 300 g e 75 g
            // [...] Il dato parziale non permette di determinare deficit o surplus»: i numeri ricopiati e quello che non
            // si può dire, al posto di cosa fare dopo la seduta (Luca, 02/11).
            + " Today is still in progress: do not recite the totals and targets back, do not judge the day as a deficit"
            + " or a surplus and do not say that you cannot; say only what to eat next for this session's recovery.\n";

    private final NutritionService nutrition;

    public EatingFigures(NutritionService nutrition) {
        this.nutrition = nutrition;
    }

    /** Il blocco per questo atleta: sempre, anche vuoto, perche' «non ha scritto niente» e' un dato. */
    public void appendTo(StringBuilder text, UUID userId) {
        NutritionDay today = nutrition.today(userId);
        text.append("\nEATING (logged by the athlete in the food monitor; a day of eating runs 04:00 to 04:00)\n");
        if (today.isEmpty()) {
            text.append("- Today: nothing logged yet\n");
        } else {
            text.append("- Today so far: ").append(today.totalKcal()).append(" kcal, ")
                    .append(today.totalProteinG()).append(" g protein, ")
                    .append(today.totalCarbsG()).append(" g carbohydrate, ")
                    .append(today.totalFatG()).append(" g fat, over ").append(today.entries().size())
                    .append(today.entries().size() == 1 ? " entry\n" : " entries\n");
        }
        if (today.targets().exist()) {
            text.append("- Daily targets: ").append(today.targets().kcal()).append(" kcal, ")
                    .append(today.targets().proteinG()).append(" g protein, ")
                    .append(today.targets().carbsG()).append(" g carbohydrate, ")
                    .append(today.targets().fatG()).append(" g fat\n");
            if (today.targets().apart()) {
                text.append(NutritionDay.Targets.APART_FOR_THE_COACH);
            }
        }
        NutritionHistoryDay yesterday = yesterday(userId, today.day());
        if (yesterday == null || yesterday.isEmpty()) {
            text.append("- Yesterday: nothing logged\n");
        } else {
            text.append("- Yesterday: ").append(yesterday.kcal()).append(" kcal, ")
                    .append(yesterday.proteinG()).append(" g protein, ")
                    .append(yesterday.carbsG()).append(" g carbohydrate, ")
                    .append(yesterday.fatG()).append(" g fat, over ").append(yesterday.meals())
                    .append(yesterday.meals() == 1 ? " entry\n" : " entries\n");
        }
        text.append(HOW_TO_READ);
    }

    private NutritionHistoryDay yesterday(UUID userId, LocalDate today) {
        return nutrition.recentDays(userId).stream()
                .filter(day -> day.day().equals(today.minusDays(1)))
                .findFirst()
                .orElse(null);
    }
}
