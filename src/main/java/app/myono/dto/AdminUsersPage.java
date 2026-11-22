package app.myono.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import app.myono.model.PlanInForce;

/**
 * Una pagina di «Utenti», com'è disegnata nella cattura approvata (lotto 2 di DA-FARE §97): i due totali, le righe in
 * attesa e quelle degli iscritti, e i due passi del pager.
 *
 * @param pending   quanti account sono in attesa, in tutto
 * @param enrolled  quanti sono iscritti, in tutto
 * @param waiting   le righe in attesa di questa pagina
 * @param members   le righe degli iscritti di questa pagina
 * @param page      il numero di questa pagina, da zero
 * @param previous  il numero della pagina prima, o null
 * @param next      il numero della pagina dopo, o null
 */
public record AdminUsersPage(long pending, long enrolled, List<Line> waiting, List<Line> members, int page,
        Integer previous, Integer next) {

    public AdminUsersPage {
        waiting = waiting == null ? null : Collections.unmodifiableList(new ArrayList<>(waiting));
        members = members == null ? null : Collections.unmodifiableList(new ArrayList<>(members));
    }

    /** Chi guarda la riga, e quindi cosa ci può fare. */
    public enum Who {
        /** L'admin che guarda: il suo piano, con «Senza limiti». */
        ME,
        /** Un altro admin: in sola lettura (DECISIONI 2026-11-22 (10), punto 7). */
        OTHER_ADMIN,
        /** Un atleta: il piano si cambia. */
        ATHLETE
    }

    /**
     * Una riga.
     *
     * @param plan        il piano in vigore
     * @param todayEuros  la spesa dell'AI di oggi
     * @param monthEuros  la spesa nel mese del piano, dal suo rinnovo (per «Senza limiti» dal primo del mese)
     * @param capEuros    il tetto al mese del piano, o null per «Senza limiti»
     * @param todayOpens  le aperture di oggi
     * @param monthOpens  le aperture nello stesso mese
     * @param daysSinceOpen da quanti giorni l'ultima apertura (0 oggi), o null se nei novanta giorni non ce n'è
     * @param daysSinceJoined da quanti giorni l'account c'è, per chi è in attesa
     * @param suspended   se l'account è sospeso
     * @param adminEmail  se l'account è in attesa con l'email di un admin: la riga non ha «Attiva» e dice che si attiva
     *                    solo a mano (Luca, 22/11; {@code AdminUsers#activate} lo rifiuta comunque)
     */
    public record Line(UUID id, String name, Who who, PlanInForce plan, BigDecimal todayEuros, BigDecimal monthEuros,
            BigDecimal capEuros, long todayOpens, long monthOpens, Long daysSinceOpen, long daysSinceJoined,
            boolean suspended, boolean adminEmail) {

        /** Se la riga apre il foglio del piano: la propria e quella di un atleta, mai quella di un altro admin. */
        public boolean changeable() {
            return who != Who.OTHER_ADMIN && !suspended;
        }

        /** Se il tetto è un numero intero di euro, che si scrive senza decimali («su 3 €», ma «su 1,50 €»). */
        public boolean capWhole() {
            return capEuros != null && capEuros.stripTrailingZeros().scale() <= 0;
        }

        /** La parola del piano in vigore, la stessa di «I tuoi consensi». */
        public String planKey() {
            return "privacy.plan." + plan.id();
        }
    }
}
