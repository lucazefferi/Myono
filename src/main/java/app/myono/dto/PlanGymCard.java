package app.myono.dto;

import java.util.List;
import java.util.UUID;

/**
 * Una scheda di palestra dell'atleta nella domanda del modulo del piano «Vuoi usare le tue schede o crearne di nuove?»
 * (02/11, DA-FARE §65 passo 3): il nome, che scheda è e quanti esercizi, scritti dal server.
 *
 * <p>Since 28/12 it also says who wrote it, when, and what is inside. Davide: <i>«Quando ho tante schede già caricate è un
 * casino capire cosa c'è dentro, e non capisco le mie, quelle di Myono o altro. Devo poterle aprire e vedere cosa c'è dentro,
 * devo vedere data di creazione e chi le ha create»</i>.
 *
 * @param kind      la forma e lo scopo, «Gambe · Forza»; vuoto quando niente nella scheda li dice
 * @param exercises quanti esercizi, «6 esercizi»: il pezzo che a 360 punti se ne va intero
 * @param unread    gli esercizi non ancora letti, che il piano considera pesanti finché non si sa
 * @param origin    who wrote it, the group it stands in
 * @param born      the day it was made, «12 dic 2026», or null when the card does not know
 * @param lines     its exercises in order, read by opening the card
 * @param muscles   the muscles it works, or null when nothing can be drawn
 */
public record PlanGymCard(UUID id, String name, String kind, String exercises, int unread, Origin origin, String born,
        List<Line> lines, MuscleMap muscles) {

    /** Le collezioni ricevute, copiate (DECISIONI 2026-11-13 (17)). */
    public PlanGymCard {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /** Who wrote a card, in the order of the groups: the same three of «Scegli la scheda» ({@code StartChoice}). */
    public enum Origin {
        MINE, APP, IMPORTED;

        public static Origin of(TrainingPlanView card) {
            return card.myonoWrote() ? APP : card.imported() ? IMPORTED : MINE;
        }

        /** The end of the message keys, «mine», «app», «imported». */
        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** One exercise: its name, with the variant, how many sets and the reps of the first, or null. */
    public record Line(String name, int sets, String reps) {
    }
}
