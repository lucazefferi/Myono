package app.hybrx.dto;

import app.hybrx.model.SportType;
import java.math.BigDecimal;

/**
 * One sport the athlete trains, with what they mean to do in a week.
 *
 * <p>Exactly one of the two targets is ever set, and which one is not a choice made here — it comes
 * from {@link SportType#isDistanceBased()}. A swimmer's target is a distance, someone lifting counts
 * evenings, and a single number would have meant storing "3" without recording whether it was
 * kilometres or sessions.
 *
 * <p>Both may also be null: saying "I run" without committing to a number is a perfectly ordinary
 * thing to want, and forcing a target would push people into inventing one.
 *
 * <p>It may also carry the discipline it shares a day with. "Faccio palestra e poi camminata sempre
 * nello stesso giorno": that is not a fact about one week, it is how somebody trains, so it belongs
 * beside the discipline rather than on the form that asks for a week. One arrow per row, and at most
 * one partner: the athlete declares "the walk goes on the gym day", and a table of pairs would let
 * the same statement be made twice in opposite directions.
 *
 * <p>Since 09/10 no page asks for it and nothing decides with it: the form that wrote it and the
 * proposed week that read it left together (L7). What is stored ({@code user_disciplines.same_day_as},
 * V54) is carried through every save, so nothing is lost while Luca decides whether the column goes
 * (DA-FARE §37, L7, D1).
 *
 * @param sport          which sport, from the one vocabulary the whole application uses
 * @param weeklyKm       weekly distance target, for distance sports only
 * @param weeklySessions weekly session target, for the others
 * @param sameDayAs      the discipline this one shares a day with, or null
 * @param level          what the athlete says about how long they have trained this and how fast
 *     or strong they are. Never null; {@link Level#NOTHING_DECLARED} when they said nothing.
 */
public record AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions,
        SportType sameDayAs, Level level) {

    /**
     * Quello che l'atleta dichiara di se' in questa disciplina, e nient'altro.
     *
     * <p>Un oggetto suo e non quattro campi in piu' sulla riga, per una ragione sola: queste
     * quattro cose sono <b>dichiarate</b>, e i bersagli settimanali sono <b>concordati</b>. Tenerle
     * separate e' quello che permette di dire "stimato da quello che hai detto" invece di
     * confonderle con una misura - che e' la distinzione su cui poggia tutto il livello.
     *
     * <p>Tutte facoltative. Un atleta che non sa il proprio massimale il giorno dell'iscrizione non
     * e' un atleta con un massimale di zero.
     *
     * @param yearsTraining da quanti anni si allena in questa disciplina
     * @param paceOneKm     il passo sul chilometro secco, in secondi. E' quello che chiunque corra
     *     sa piu' o meno dire, quindi e' la domanda principale
     * @param paceFiveKm    il passo sui cinque chilometri, in secondi. Lo sa chi l'ha misurato:
     *     facoltativo dichiarato, e la distanza fra i due dice se e' veloce o resistente
     * @param bestSquatKg   massimale di squat, solo per la forza
     * @param bestBenchKg   massimale di panca piana, solo per la forza
     */
    public record Level(Integer yearsTraining, Integer paceOneKm, Integer paceFiveKm,
            BigDecimal bestSquatKg, BigDecimal bestBenchKg) {

        /** Chi non ha risposto. Non e' zero: e' che non lo sappiamo. */
        public static final Level NOTHING_DECLARED = new Level(null, null, null, null, null);

        /** Vero quando c'e' almeno una risposta da cui si possa stimare qualcosa. */
        public boolean saysAnything() {
            return yearsTraining != null || paceOneKm != null || paceFiveKm != null
                    || bestSquatKg != null || bestBenchKg != null;
        }

        /**
         * Un passo come lo si scrive, {@code 5:30}, o null.
         *
         * <p>Qui e non nel template: un'operazione su minuti e secondi scritta in una vista e' un
         * calcolo che vive nella vista, e questo progetto ha gia' pagato per averne fatti fare uno
         * al modello.
         */
        public static String asWritten(Integer seconds) {
            return seconds == null ? null
                    : seconds / 60 + ":" + String.format("%02d", seconds % 60);
        }

        public String oneKmAsWritten() {
            return asWritten(paceOneKm);
        }

        public String fiveKmAsWritten() {
            return asWritten(paceFiveKm);
        }
    }

    /** Without a partner, which is every caller that has nothing to say about pairing. */
    public AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions) {
        this(sport, weeklyKm, weeklySessions, null);
    }

    /** Senza niente di dichiarato, che e' ogni chiamante che del livello non sa nulla. */
    public AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions,
            SportType sameDayAs) {
        this(sport, weeklyKm, weeklySessions, sameDayAs, Level.NOTHING_DECLARED);
    }

    /**
     * Cosa ha chiesto la pagina che salva le discipline, e quindi cosa vuol dire un campo vuoto.
     *
     * <p>Le pagine sono due e ognuna chiede una parte diversa: il primo accesso il livello, gli
     * obiettivi niente. Un campo che la pagina non chiede arriva vuoto e deve lasciare stare il valore
     * salvato; uno che chiede e l'atleta ha svuotato lo deve togliere. Lo sa solo chi salva: prima un
     * vuoto ricadeva sempre sul valore di prima, e «Giorno suo» non toglieva più un abbinamento (scan
     * S-148). L'abbinamento lo chiedeva la terza, il modulo di «Programma una settimana», andato il
     * 09/10 con L7: nessuna pagina lo scrive più, e quello salvato resta com'è ({@link #sameDayAs}).
     */
    public enum Asked {
        /** Gli obiettivi: né l'abbinamento né il livello. */
        NOTHING,
        /** Il primo accesso, la pagina degli sport: il livello. */
        LEVEL
    }

    /** True when the athlete set a target at all, in whichever unit fits this sport. */
    public boolean hasTarget() {
        return weeklyKm != null || weeklySessions != null;
    }

    /**
     * The target as one short string for the coach's prompt, or {@code null} when there is none.
     *
     * <p>The unit is spelled out rather than implied: a bare number in a prompt is exactly the kind
     * of thing a model will confidently misread as the wrong quantity.
     */
    public String describeTarget() {
        if (weeklyKm != null) {
            return weeklyKm.stripTrailingZeros().toPlainString() + " km/week";
        }
        if (weeklySessions != null) {
            return weeklySessions + " sessions/week";
        }
        return null;
    }
}
