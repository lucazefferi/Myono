package app.myono.dto;

import app.myono.model.SportType;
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
 * <p>It used to carry the discipline it shared a day with ({@code same_day_as}, V54). The form that
 * wrote it and the proposed week that read it left on 09/10 (L7), and the column went with V153:
 * kept, it was a value nobody could see, change or use.
 *
 * @param sport          which sport, from the one vocabulary the whole application uses
 * @param weeklyKm       weekly distance target, for distance sports only
 * @param weeklySessions weekly session target, for the others
 * @param level          what the athlete says about how long they have trained this and how fast
 *     or strong they are. Never null; {@link Level#NOTHING_DECLARED} when they said nothing.
 * @param sportName      the name the athlete wrote for a discipline the app does not have, on the {@link SportType#OTHER}
 *     row only (28/11, V261); null everywhere else
 */
public record AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions,
        Level level, String sportName) {

    /** A discipline the app has: no name of its own. */
    public AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions, Level level) {
        this(sport, weeklyKm, weeklySessions, level, null);
    }

    /** The name the page and the coach say: the one written for «Altro», or null to use the sport's own. */
    public String ownName() {
        return sport == SportType.OTHER && sportName != null && !sportName.isBlank() ? sportName : null;
    }

    /** How long they have practised it, or null when they have not said. */
    public app.myono.model.Experience practised() {
        return level == null ? null : level.band();
    }

    /** The same sport, practised for this long. */
    public AthleteDiscipline practisedFor(app.myono.model.Experience said) {
        return new AthleteDiscipline(sport, weeklyKm, weeklySessions,
                (level == null ? Level.NOTHING_DECLARED : level).practisedFor(said), sportName);
    }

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
     * @param paceOneKm     il passo sul chilometro secco, in secondi: corsa e trail. E' quello che chiunque corra
     *     sa piu' o meno dire, quindi e' la domanda principale
     * @param paceFiveKm    il passo sui cinque chilometri, in secondi. Lo sa chi l'ha misurato:
     *     facoltativo dichiarato, e la distanza fra i due dice se e' veloce o resistente
     * @param bestSquatKg   massimale di squat, solo per la forza
     * @param bestBenchKg   massimale di panca piana, solo per la forza
     * @param paceHundredM  il passo sui 100 m, in secondi: il nuoto (V190, 31/10)
     * @param hyroxFull     il miglior tempo su Hyrox intero, in secondi (V190)
     * @param hyroxHalf     il miglior tempo su mezzo Hyrox, in secondi (V190)
     * @param skill         il livello di CrossFit e OCR, che non hanno un numero che lo misuri (V190)
     * @param experience    da quanto la pratica, una delle cinque fasce di «Obiettivi» (V293, 16/12)
     */
    public record Level(Integer yearsTraining, Integer paceOneKm, Integer paceFiveKm,
            BigDecimal bestSquatKg, BigDecimal bestBenchKg, Integer paceHundredM, Integer hyroxFull,
            Integer hyroxHalf, app.myono.model.SkillLevel skill, app.myono.model.Experience experience) {

        /** Chi non ha risposto. Non e' zero: e' che non lo sappiamo. */
        public static final Level NOTHING_DECLARED = new Level(null, null, null, null, null);

        /** Il livello di corsa e palestra, la forma di prima di V190: niente nuoto, Hyrox o livello a parole. */
        public Level(Integer yearsTraining, Integer paceOneKm, Integer paceFiveKm, BigDecimal bestSquatKg,
                BigDecimal bestBenchKg) {
            this(yearsTraining, paceOneKm, paceFiveKm, bestSquatKg, bestBenchKg, null, null, null, null, null);
        }

        /** The level before V293, without the band. */
        public Level(Integer yearsTraining, Integer paceOneKm, Integer paceFiveKm, BigDecimal bestSquatKg,
                BigDecimal bestBenchKg, Integer paceHundredM, Integer hyroxFull, Integer hyroxHalf,
                app.myono.model.SkillLevel skill) {
            this(yearsTraining, paceOneKm, paceFiveKm, bestSquatKg, bestBenchKg, paceHundredM, hyroxFull, hyroxHalf, skill,
                    null);
        }

        /** The band said, or the one the years written at sign-up fall in; null when neither is there. */
        public app.myono.model.Experience band() {
            return experience != null ? experience : app.myono.model.Experience.fromYears(yearsTraining);
        }

        /** The same, practised for this long. */
        public Level practisedFor(app.myono.model.Experience said) {
            return new Level(said.years(), paceOneKm, paceFiveKm, bestSquatKg, bestBenchKg, paceHundredM, hyroxFull, hyroxHalf,
                    skill, said);
        }

        /** Vero quando c'e' almeno una risposta da cui si possa stimare qualcosa. */
        public boolean saysAnything() {
            return yearsTraining != null || paceOneKm != null || paceFiveKm != null
                    || bestSquatKg != null || bestBenchKg != null || paceHundredM != null
                    || hyroxFull != null || hyroxHalf != null || skill != null || experience != null;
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

        /** Un tempo di gara come lo si scrive, {@code 1:25:00}, o null. */
        public static String timeAsWritten(Integer seconds) {
            return seconds == null ? null
                    : seconds / 3600 + ":" + String.format("%02d:%02d", seconds % 3600 / 60, seconds % 60);
        }

        /**
         * Il livello in una riga per il coach, in inglese come il resto del contesto, o null se non ha detto niente
         * (31/10): le unità scritte per esteso, perché un numero nudo in un prompt il modello lo legge per un'altra cosa.
         */
        public String describe() {
            java.util.List<String> said = new java.util.ArrayList<>();
            if (experience != null) {
                said.add(switch (experience) {
                    case JUST_STARTED -> "just started (newcomer)";
                    case UNDER_A_YEAR -> "under a year (beginner)";
                    case ONE_TO_TWO -> "1-2 years (amateur)";
                    case TWO_TO_FOUR -> "2-4 years (advanced)";
                    case OVER_FIVE -> "over 5 years (expert)";
                });
            } else if (yearsTraining != null) {
                said.add(yearsTraining + " years");
            }
            if (paceOneKm != null) {
                said.add("1 km at " + asWritten(paceOneKm) + "/km");
            }
            if (paceFiveKm != null) {
                said.add("5 km at " + asWritten(paceFiveKm) + "/km");
            }
            if (paceHundredM != null) {
                said.add(asWritten(paceHundredM) + "/100 m swimming");
            }
            if (bestSquatKg != null) {
                said.add("squat 1RM " + bestSquatKg.stripTrailingZeros().toPlainString() + " kg");
            }
            if (bestBenchKg != null) {
                said.add("bench 1RM " + bestBenchKg.stripTrailingZeros().toPlainString() + " kg");
            }
            if (hyroxFull != null) {
                said.add("HYROX best " + timeAsWritten(hyroxFull));
            }
            if (hyroxHalf != null) {
                said.add("half HYROX best " + timeAsWritten(hyroxHalf));
            }
            if (skill != null) {
                said.add(skill.name().toLowerCase(java.util.Locale.ROOT));
            }
            return said.isEmpty() ? null : String.join(", ", said);
        }

        public String oneKmAsWritten() {
            return asWritten(paceOneKm);
        }

        public String fiveKmAsWritten() {
            return asWritten(paceFiveKm);
        }

        /** L'esponente di Riegel: il tempo cresce con la distanza alla 1,06 (Riegel 1981). */
        public static final double RIEGEL = 1.06;

        /**
         * Il chilometro secco da cui escono i passi di piani, schede e test: quello detto, o ricavato dal passo sui 5 km con
         * Riegel (26/11, Luca: «calcolare tutti i valori dei test, delle soglie, delle ripetute [...] basandosi sul chilometro
         * secco o i 5 km, ricavando il chilometro secco»). Null quando l'atleta non ha detto nessuno dei due.
         */
        public Integer flatKilometre() {
            return paceOneKm != null ? paceOneKm : paceFiveKm == null ? null : flatKilometreOf(paceFiveKm * 5, 5000);
        }

        /** Il chilometro secco che vale una prova di {@code seconds} su {@code metres}, con Riegel: il passo per (1000 / metri)^0,06. */
        public static int flatKilometreOf(int seconds, double metres) {
            double pace = seconds / (metres / 1000.0);
            return (int) Math.round(pace * Math.pow(1000.0 / metres, RIEGEL - 1));
        }
    }

    /** Senza niente di dichiarato, che e' ogni chiamante che del livello non sa nulla. */
    public AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions) {
        this(sport, weeklyKm, weeklySessions, Level.NOTHING_DECLARED);
    }

    /**
     * Cosa ha chiesto la pagina che salva le discipline, e quindi cosa vuol dire un campo vuoto.
     *
     * <p>Le pagine sono due e ognuna chiede una parte diversa: il primo accesso il livello, gli
     * obiettivi niente. Un campo che la pagina non chiede arriva vuoto e deve lasciare stare il valore
     * salvato; uno che chiede e l'atleta ha svuotato lo deve togliere. Lo sa solo chi salva: prima un
     * vuoto ricadeva sempre sul valore di prima, e «Giorno suo» non toglieva più un abbinamento (scan
     * S-148).
     */
    public enum Asked {
        /** Una pagina che non chiede il livello. */
        NOTHING,
        /**
         * Il primo accesso, la pagina degli sport, e dal 16/12 «Obiettivi», che chiede da quanto (la tendina) e porta il resto
         * del livello nascosto: il livello.
         */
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
