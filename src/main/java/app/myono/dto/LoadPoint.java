package app.myono.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Il carico più alto che un esercizio ha portato in una seduta.
 *
 * <p>Una riga per esercizio e per seduta, che è la forma in cui la domanda «come stanno andando i
 * carichi» si legge: <i>"aggiungi per ogni esercizio una voce trend carichi che apre un grafico con
 * l'andamento dei carichi nelle sedute, per vedere incrementi nel tempo"</i>.
 *
 * <p><b>Il massimo lo fa il database</b>, non uno stream su tutte le serie di tutte le sedute: una
 * scheda usata per un anno sono centinaia di sedute, e il grafico ne mostra una dozzina.
 *
 * @param planExerciseId la voce della scheda di quella seduta. Non dice quale esercizio era: dal 05/10 lo dice
 *                       {@link ExerciseKey}, e chi legge per voce tiene solo le sedute dello stesso esercizio
 * @param when           quando è cominciata la seduta
 * @param kg             il carico più alto fra le serie <b>spuntate</b>: una serie non fatta non è
 *                       un dato, e i campi nascono precompilati dal piano — leggerli tutti vorrebbe
 *                       dire disegnare sedute perfette che non sono mai state eseguite
 */
public record LoadPoint(UUID planExerciseId, Instant when, BigDecimal kg) {
}
