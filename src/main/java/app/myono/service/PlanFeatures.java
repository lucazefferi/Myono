package app.myono.service;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import app.myono.model.PlanInForce;

/**
 * Cosa può fare un piano, e il solo posto che lo decide (lotto 6 di DA-FARE §97, 22/11).
 *
 * <p><b>Perché una classe.</b> I tetti di un piano li conta {@link AiBudgetGuard}; le funzioni che un piano ha o non ha
 * non sono un tetto - non si consumano, ci sono o no - e prima di qui non le decideva nessuno: oggi tutti avevano tutto
 * (DECISIONI 2026-11-21 (6) «I piani» e (7), 2026-11-07 (27)). Ogni superficie che chiude una funzione - un servizio, uno strumento
 * del coach, un controller - chiede qui, e mai solo il template: la pagina che nasconde un comando è una comodità, il
 * confine è il server, che rifiuta la richiesta scritta a mano con la stessa frase.
 *
 * <p><b>Le regole</b>, dalla tabella della (7) e dai piani della (6):
 * <ul>
 *   <li>{@link Feature#HOME_COMMENTS}: i commenti della Home scritti dal modello, da Pro; il Gratuito ha il testo di base
 *       di Java (la leva 1 del business plan);</li>
 *   <li>{@link Feature#DAY_MESSAGES}: i messaggi della giornata in chat ({@link DayBookends}) - dal 01/12 il buongiorno di
 *       Java e la buonanotte del modello; fino ad allora anche il buongiorno e la risposta al check-up erano del modello -,
 *       da Pro; al Gratuito restano i messaggi di Java del mattino ({@link CoachNudges});</li>
 *   <li>{@link Feature#ADAPTIVE_WEEK}: la settimana che si riadatta da sola - la carta del mattino con condizione, sonno e
 *       Salute, le proposte per un dolore o per i DOMS, le corse saltate riprese sui lenti - da Pro;</li>
 *   <li>{@link Feature#COACH_REARRANGES}: riorganizzare la settimana parlando con il coach, da Pro;</li>
 *   <li>{@link Feature#RACE_PLANS}: i piani verso una gara, con avvicinamento e scarico, da Pro (fino al 24/11 solo
 *       Premium, che non c'è più: DECISIONI 2026-11-24 (6));</li>
 *   <li>{@link Feature#DIET_PLAN}: il piano alimentare caricato e il suo monitor, da Pro; l'alimentazione a parole resta a
 *       tutti;</li>
 *   <li>{@link Feature#VOICE_CHAT}: la chat vocale con il coach in chat (25/11, in prova: chi la vede lo decide
 *       {@link VoiceChat}), da Pro; la dettatura resta a tutti.</li>
 * </ul>
 * «Riorganizza la settimana» a mano, analisi, referti e integrazione non sono qui perché sono di tutti: una funzione che
 * nessun piano chiude non ha bisogno di una voce.
 *
 * <p><b>Il piano è quello in vigore</b> ({@link AthletePlans}), mai {@code users.plan}: la prova vale come il Pro, e
 * l'admin «Senza limiti» ha tutto. Un account che non c'è è il Gratuito, il lato chiuso.
 *
 * <p>Dipende solo da {@link AthletePlans}, che non porta al modello: la chiamano anche le classi sotto gli strumenti del
 * coach senza il cerchio fra bean di {@code TheBeansHaveNoCycleTest}.
 */
@Service
public final class PlanFeatures {

    /**
     * La pagina «I piani», dove porta ogni frase di una funzione chiusa e ogni «Vedi i piani» al limite (2026-11-22 (10),
     * punto 5). Un posto solo: la serve {@code PlansController} su questa costante, e i template la leggono da qui
     * ({@code fragments/plan-needed}). Non {@code /piani}, che sono i piani di allenamento.
     */
    public static final String PLANS_PAGE = "/abbonamento";

    /** Il piano più basso che ha una funzione: in ordine, così «da Pro in su» è un confronto. */
    public enum Tier {
        FREE, PRO;

        /** Il gradino di un piano in vigore: la prova come il Pro, «Senza limiti» sopra a tutto. */
        static int of(PlanInForce plan) {
            if (plan == null) {
                return FREE.ordinal();
            }
            return switch (plan) {
                case FREE -> FREE.ordinal();
                case PRO, TRIAL -> PRO.ordinal();
                case UNLIMITED -> Integer.MAX_VALUE;
            };
        }
    }

    /** Una funzione che non tutti i piani hanno, con il piano più basso che ce l'ha. */
    public enum Feature {
        HOME_COMMENTS(Tier.PRO),
        DAY_MESSAGES(Tier.PRO),
        ADAPTIVE_WEEK(Tier.PRO),
        COACH_REARRANGES(Tier.PRO),
        RACE_PLANS(Tier.PRO),
        DIET_PLAN(Tier.PRO),
        VOICE_CHAT(Tier.PRO);

        private final Tier from;

        Feature(Tier from) {
            this.from = from;
        }

        /** Il piano più basso che la ha. */
        public Tier from() {
            return from;
        }

        /**
         * La frase che la dice chiusa, al posto del comando: una per funzione, {@code plan.feature.<id>}, che nomina il
         * piano che serve. Sotto c'è sempre il collegamento a «I piani» ({@code fragments/plan-needed}).
         */
        public String messageKey() {
            return "plan.feature." + switch (this) {
                case HOME_COMMENTS -> "homeComments";
                case DAY_MESSAGES -> "dayMessages";
                case ADAPTIVE_WEEK -> "adaptiveWeek";
                case COACH_REARRANGES -> "coachRearranges";
                case RACE_PLANS -> "racePlans";
                case DIET_PLAN -> "dietPlan";
                case VOICE_CHAT -> "voiceChat";
            };
        }
    }

    /** Null solo in {@link #everything()}: allora ogni funzione è aperta. */
    private final AthletePlans plans;

    @Autowired
    public PlanFeatures(AthletePlans plans) {
        this.plans = plans;
    }

    /**
     * Tutto aperto, come prima del 22/11: per le prove che costruiscono un servizio a mano senza parlare di piani, e per i
     * costruttori di prova dei servizi che la usano. Spring non la usa mai.
     */
    public static PlanFeatures everything() {
        return new PlanFeatures(null);
    }

    /** Se il piano in vigore di questo atleta ha la funzione. */
    public boolean allows(UUID userId, Feature feature) {
        return plans == null || allows(plans.of(userId), feature);
    }

    /** La regola, senza leggere niente: per chi ha già il piano in vigore in mano. */
    public static boolean allows(PlanInForce plan, Feature feature) {
        return Tier.of(plan) >= feature.from().ordinal();
    }

    /** Il piano in vigore di questo atleta come lo legge una pagina: {@code ${planFeatures.allows('DIET_PLAN')}}. */
    public ForAthlete of(UUID userId) {
        return new ForAthlete(plans == null ? PlanInForce.UNLIMITED : plans.of(userId));
    }

    /**
     * Le funzioni di un atleta per un template, che sa i nomi e non le classi. Un nome che non è una funzione è aperto: la
     * pagina non chiude niente per un errore di battitura, e il server decide comunque.
     */
    public record ForAthlete(PlanInForce plan) {

        public boolean allows(String feature) {
            if (feature == null) {
                return true;
            }
            try {
                return PlanFeatures.allows(plan, Feature.valueOf(feature));
            } catch (IllegalArgumentException unknown) {
                return true;
            }
        }
    }
}
