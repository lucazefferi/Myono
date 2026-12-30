package app.myono.service;

import app.myono.dto.CalorieBalance;

/**
 * Quanto è costato allenarsi oggi, detto al coach insieme a quello che ha mangiato.
 *
 * <p><b>Il difetto che l'ha prodotta.</b> Il riquadro nutrizionale riceveva già «Burned in training
 * today: 391 kcal», eppure il consiglio sotto diceva <i>«Hai consumato finora 1900 kcal, rimanendo
 * a 100 kcal dal tuo obiettivo di 2000»</i> — cioè ignorava l'ora di corsa che aveva appena letto.
 * Riportato così: <i>«il coach deve considerare anche le calorie bruciate con allenamenti vari»</i>.
 *
 * <p>Non era disobbedienza: il prompt gli dava due numeri e gli lasciava la sottrazione, e la riga
 * subito dopo gli diceva «non sommarli». <b>Un numero che il modello deve ricavare è un numero che
 * il modello sbaglia</b>, ed è la regola di {@code AthleteMoment}: i conti si fanno in Java e si
 * consegna la risposta. Qui sono mangiate, bruciate, quanto le bruciate alzano il bersaglio e quanto resta
 * (dal 30/12, {@link CalorieBalance}), e arrivano già fatti.
 *
 * <p><b>È una classe e non un metodo privato</b>, per la regola che questo progetto ha già pagato
 * due volte: un blocco scritto dentro a un servizio raggiunge quella superficie e nessun'altra. Le
 * caselle della dashboard sapevano le calorie bruciate e la chat no, quindi alla domanda «quanto
 * posso ancora mangiare?» il coach rispondeva con un conto diverso da quello scritto sulla carta,
 * nella stessa applicazione e nello stesso minuto. Un test tiene che ci arrivino tutte e due.
 *
 * <p><b>Il limite resta scritto ogni volta.</b> Questa applicazione vede l'allenamento e nient'altro
 * — niente metabolismo basale, niente giornata fuori — e una spesa parziale presentata come totale,
 * accanto a quello che si è mangiato, viene letta come un permesso. Vedi {@code DailyEnergy}, dove
 * la stessa scelta è spiegata per esteso.
 */
final class EnergyBalanceFacts {

    /**
     * L'istruzione che fa la differenza fra avere il dato e usarlo.
     *
     * <p>È il punto di tutto il cambiamento: le calorie bruciate arrivavano già, e il consiglio
     * diceva comunque «1900 delle 2000». Un fatto senza la frase che dice cosa farne è un fatto che
     * il modello legge e non usa.
     *
     * <p>Pubblica al package perché entra nell'impronta del prompt insieme alle altre istruzioni —
     * vedi {@code DashboardCommentService.PROMPT_FINGERPRINT}. Riscriverla ritira da sola i
     * consigli scritti contro la versione precedente.
     */
    static final String INSTRUCTIONS =
            "- These figures are already worked out: use the \"leaves\" (or \"over\") figure as it is whenever you say where"
            + " they stand or what is left to eat. Never take the calories burned off what was eaten, and never add them to"
            + " the target: the target already holds the movement of an ordinary day.\n";

    /**
     * La riga che impedisce di trasformare una spesa parziale in un bilancio giornaliero.
     *
     * <p>Una costante e non due frasi simili in due punti: erano già due, scritte a mano nel
     * riquadro del carico e in quello del cibo, e due frasi che dicono la stessa cosa sono due
     * frasi che smettono di dirla insieme.
     */
    private static final String ONLY_TRAINING =
            "- Training only. Resting metabolism and everyday movement are invisible to us, so never"
            + " add them in, and never present any of these figures as the athlete's total"
            + " expenditure for the day.\n";

    /**
     * La riga per le attive di tutta la giornata, misurate dal telefono (20/10): non sono più solo l'allenamento, e il riposo
     * è ancora fuori - il bersaglio lo conta già. Senza, il coach avrebbe letto «Training only» sopra a un numero che non lo è.
     */
    private static final String WHOLE_DAY =
            "- The athlete's phone measured these active calories over the whole day so far, workouts included."
            + " Resting metabolism is not in them and the target already contains it, so never add it in.\n";

    private EnergyBalanceFacts() {
    }

    /** Come si chiama la spesa: degli allenamenti, o delle attive di tutta la giornata dal telefono. */
    private static String burnedLine(boolean wholeDay) {
        return wholeDay ? "- Active calories burned today (whole day, from the phone): " : "- Burned in training today: ";
    }

    /**
     * Il bilancio, o niente quando oggi non si è allenato.
     *
     * <p>Niente e non «zero bruciate»: un giorno senza allenamento non ha un bilancio da spiegare,
     * e tre righe che dicono zero sono tre righe pagate a ogni chiamata per non dire nulla. È la
     * stessa condizione che decide la forma della carta — {@link CalorieBalance#hasBurn()}.
     *
     * @param targetKcal il tetto giornaliero, o {@code null} quando il profilo non ne sostiene uno
     */
    static void appendTo(StringBuilder text, CalorieBalance balance, boolean measured,
            Integer targetKcal, boolean wholeDay) {
        if (balance == null || !balance.hasBurn()) {
            return;
        }
        text.append("- Eaten so far today: ").append(balance.intakeKcal()).append(" kcal\n");
        text.append(burnedLine(wholeDay)).append(balance.burnedKcal()).append(" kcal")
                .append(measured ? " (measured)" : " (our estimate)").append('\n');
        if (targetKcal != null) {
            int allowed = balance.allowedKcal(targetKcal);
            text.append(balance.extraKcal() > 0
                    ? "- That is " + balance.extraKcal() + " kcal beyond the movement their " + targetKcal
                            + " kcal target already holds, so today they can eat " + allowed + " kcal.\n"
                    : "- Their " + targetKcal + " kcal target already holds this movement: nothing is added to it.\n");
            int gap = allowed - balance.intakeKcal();
            text.append(gap >= 0 ? "- That leaves " + gap + " kcal to eat.\n" : "- That is " + (-gap) + " kcal over.\n");
        }
        text.append(INSTRUCTIONS);
        text.append(wholeDay ? WHOLE_DAY : ONLY_TRAINING);
    }

    /**
     * La sola spesa, per il riquadro del carico, che di quello che ha mangiato non sa niente.
     *
     * <p>Lì la domanda è «quanto ha allenato», non «quanto può ancora mangiare», e il netto
     * sarebbe una risposta a una domanda che nessuno ha fatto — più token su ogni chiamata. Passa
     * di qui lo stesso, perché la riga del limite è la stessa e deve restare la stessa.
     */
    static void appendSpendOnly(StringBuilder text, int burnedKcal, boolean measured, boolean wholeDay) {
        if (burnedKcal <= 0) {
            return;
        }
        text.append(burnedLine(wholeDay)).append(burnedKcal).append(" kcal")
                .append(measured ? " (measured)" : " (our estimate)").append('\n');
        text.append(wholeDay ? WHOLE_DAY : ONLY_TRAINING);
    }
}
