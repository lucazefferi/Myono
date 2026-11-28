package app.myono.dto;

import java.util.List;
import java.util.Map;

import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;

/**
 * Un allenamento del catalogo di Hyrox, CrossFit e OCR, come sta nel file ({@code catalogo/allenamenti.json}; 24/11,
 * DA-FARE §108, lotto 1): cos'e', a cosa serve, e le sue tre versioni - una per livello - fatte di parti che una scheda a
 * blocchi sa tenere.
 *
 * <p><b>Perche' esiste.</b> Davide, 24/11: <i>«Abilitare Myono a generare schede per CrossFit, Hyrox e OCR [...] un
 * database di schede sensate da cui attingere»</i>. Per la palestra il coach progetta una scheda dal catalogo degli
 * esercizi ({@code GymDesigner}); per questi sport una seduta e' un allenamento intero - una simulazione, i giri di corsa e
 * stazione, le ripetute di una stazione - e si sceglie fra allenamenti gia' scritti, non si compone un pezzo alla volta.
 *
 * <p>I movimenti sono gli esercizi del catalogo ({@link CatalogExercise}), per id: un nome solo per lo stesso esercizio,
 * nella scheda di palestra e nell'allenamento. Le regole del file le controlla {@code WorkoutCatalog} all'avvio.
 *
 * @param id       la chiave, stabile: lettere minuscole, cifre e trattino basso
 * @param nameIt   il nome in italiano
 * @param nameEn   il nome in inglese
 * @param sports   le discipline a cui serve
 * @param format   com'e' fatto
 * @param stimulus cosa allena: e' quello che decide in che giorno del piano sta
 * @param whyIt    a cosa serve, in una frase, in italiano
 * @param whyEn    a cosa serve, in una frase, in inglese
 * @param versions le tre versioni, una per livello: tutte e tre, sempre
 * @param standIn  un allenamento di Hyrox al posto delle stazioni che mancano a chi non si allena in una palestra completa
 *                 (25/11): il piano lo dà solo a lui, e a lui al posto di quelli che non può fare. Nel file si può non
 *                 scrivere, e vale no
 */
public record CatalogWorkout(String id, String nameIt, String nameEn, List<SportType> sports, Format format,
        Stimulus stimulus, String whyIt, String whyEn, Map<SkillLevel, Version> versions, boolean standIn) {

    public CatalogWorkout {
        sports = sports == null ? List.of() : List.copyOf(sports);
        versions = versions == null ? Map.of() : Map.copyOf(versions);
    }

    /** Un allenamento per chi ha tutto: quelli scritti prima del 25/11, e le prove. */
    public CatalogWorkout(String id, String nameIt, String nameEn, List<SportType> sports, Format format,
            Stimulus stimulus, String whyIt, String whyEn, Map<SkillLevel, Version> versions) {
        this(id, nameIt, nameEn, sports, format, stimulus, whyIt, whyEn, versions, false);
    }

    /** Com'e' fatto un allenamento. Le regole di ogni forma le controlla {@code WorkoutCatalog}. */
    public enum Format {
        /** La gara o un suo pezzo: corsa e stazione, nell'ordine di gara, senza giri. */
        SIMULATION,
        /** Giri uguali di piu' cose di fila: corsa e stazione, o piu' stazioni. */
        ROUNDS,
        /** Ripetute di una cosa sola, con il recupero fra l'una e l'altra. */
        INTERVALS,
        /** Un lavoro continuo, senza giri: un lungo con le stazioni in fondo, un «21-15-9», una lista da finire. */
        CONTINUOUS,
        /** Più giri possibile in un tempo dato ({@link Part#amrapS}). */
        AMRAP,
        /** Un compito all'inizio di ogni finestra di tempo ({@link Part#everyS}): «ogni minuto, per dieci minuti». */
        EMOM
    }

    /** Cosa allena. */
    public enum Stimulus {
        /** Il ritmo e l'ordine della gara. */
        RACE_PACE,
        /** Un lavoro sostenuto, appena sotto il limite. */
        THRESHOLD,
        /** Volume facile: il motore. */
        AEROBIC,
        /** La forza che dura: slitte, trasporti, affondi, wall ball. */
        STRENGTH_ENDURANCE
    }

    /** Il passo di un tratto di corsa, rispetto ai passi dell'atleta: i secondi li mette chi scrive la scheda. */
    public enum Pace {
        /** La corsa lenta. */
        EASY,
        /** Il passo della corsa in gara. */
        RACE,
        /** Il passo della soglia. */
        THRESHOLD,
        /** Il passo delle ripetute. */
        FAST
    }

    /** Quanto forte si fa una stazione: il carico per quelle con un peso, il ritmo per le altre. */
    public enum Effort {
        /** Piu' leggero del peso di gara, o un ritmo facile. */
        EASY,
        /** Il peso e il ritmo di gara. */
        RACE,
        /** Piu' del peso di gara, o un ritmo forte. */
        HARD
    }

    /**
     * Una versione: quanto dura, piu' o meno, e le sue parti nell'ordine in cui si fanno.
     *
     * @param minutes la durata stimata, riscaldamento e defaticamento compresi
     */
    public record Version(int minutes, List<Part> parts) {

        public Version {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        /**
         * I metri della versione: la corsa e le stazioni a metri, per ogni giro (Luca, 25/11: <i>«I chilometri in una
         * scheda, sì, devono contare i metri delle stazioni»</i>). Un «più giri possibile» conta un giro, quello che la
         * scheda scrive: quanti ne verranno non lo sa nessuno prima. Un movimento che si conta non ha metri.
         */
        public int metres() {
            int metres = 0;
            for (Part part : parts) {
                int rounds = part.amrapS() != null ? 1 : part.rounds();
                for (Step step : part.steps()) {
                    metres += rounds * ((step.run() == null ? 0 : step.run()) + (step.metres() == null ? 0 : step.metres()));
                }
            }
            return metres;
        }

        /**
         * I metri di corsa della versione, i giri compresi, senza le stazioni (25/11, Luca: <i>«Allenamento hyrox se ci sono
         * km di corsa deve contarli»</i>): quelli che la settimana di corsa dell'atleta conta, quando la seduta è fatta.
         */
        public int runMetres() {
            int metres = 0;
            for (Part part : parts) {
                int rounds = part.amrapS() != null ? 1 : part.rounds();
                for (Step step : part.steps()) {
                    metres += rounds * (step.run() == null ? 0 : step.run());
                }
            }
            return metres;
        }
    }

    /**
     * Una parte: il riscaldamento, un lavoro, il defaticamento. Un lavoro con piu' di un giro ripete i suoi passi, con il
     * recupero fra un giro e l'altro.
     *
     * <p>Dal lotto 2 (24/11) un lavoro puo' essere a tempo in due modi, mai insieme: {@code amrapS}, i secondi in cui si
     * ripetono i passi piu' volte possibile, senza giri contati; {@code everyS}, la finestra all'inizio della quale si fa
     * ogni passo - sessanta secondi e' «ogni minuto» - per tanti giri quanti ne dice {@code rounds}.
     *
     * @param rounds quanti giri; nel file si puo' non scrivere, e vale uno
     * @param restS  il recupero fra un giro e l'altro, in secondi, o null
     * @param amrapS i secondi di un «piu' giri possibile», o null
     * @param everyS i secondi della finestra di ogni passo, o null
     */
    public record Part(TrainingPlanBlock.Kind kind, Integer rounds, Integer restS, Integer amrapS, Integer everyS,
            List<Step> steps) {

        public Part {
            rounds = rounds == null ? Integer.valueOf(1) : rounds;
            steps = steps == null ? List.of() : List.copyOf(steps);
        }

        /** Una parte che non e' a tempo: il riscaldamento, i giri, le ripetute. */
        public Part(TrainingPlanBlock.Kind kind, Integer rounds, Integer restS, List<Step> steps) {
            this(kind, rounds, restS, null, null, steps);
        }
    }

    /**
     * Un passo: un tratto di corsa ({@code run}, i metri, con il suo {@code pace}) oppure un esercizio del catalogo
     * ({@code exercise}, con una misura sola fra metri, secondi e ripetizioni, e quanto forte: il suo {@code effort} a
     * parole, oppure i chili, {@code kg}). Mai tutti e due.
     *
     * @param run      i metri di corsa, o null
     * @param pace     il passo della corsa
     * @param exercise l'id dell'esercizio nel catalogo, o null
     * @param metres   i metri dell'esercizio (la slitta, il vogatore)
     * @param seconds  i secondi dell'esercizio
     * @param reps     le ripetizioni dell'esercizio (i wall ball)
     * @param effort   quanto forte, a parole; null con i chili, e per un movimento a corpo libero che si conta e basta
     * @param kg       i chili del carico, per le donne e per gli uomini, in quest'ordine: due numeri, o null
     */
    public record Step(Integer run, Pace pace, String exercise, Integer metres, Integer seconds, Integer reps,
            Effort effort, List<java.math.BigDecimal> kg) {

        public Step {
            kg = kg == null ? null : List.copyOf(kg);
        }

        /** Un passo senza i chili: la corsa, una stazione di Hyrox, un movimento a corpo libero. */
        public Step(Integer run, Pace pace, String exercise, Integer metres, Integer seconds, Integer reps,
                Effort effort) {
            this(run, pace, exercise, metres, seconds, reps, effort, null);
        }

        /** Se e' un tratto di corsa. */
        public boolean isRun() {
            return run != null;
        }
    }
}
