package app.myono.dto;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import app.myono.model.BodyArea;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymPlace;
import app.myono.model.SportType;

/**
 * Un esercizio del catalogo (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md`): una riga di
 * {@code src/main/resources/catalogo/esercizi.json}, l'unica sorgente.
 *
 * @param id          l'id della sorgente ({@code Barbell_Squat}, e dal 24/11 di RepDB, {@code kettlebell-swing-clean}), o
 *                    {@code own_…} per i nostri (dal 12/11; gli id di prima sono usciti il 14/11, V228); non cambia mai
 * @param source      {@code free-exercise-db}, {@code own} o, dal 24/11, {@code repdb}: i 78 presi interi da RepDB, con
 *                    il nome inglese, il livello e i muscoli della sorgente, e il resto scritto da noi
 * @param nameIt      il nome in italiano
 * @param nameEn      il nome in inglese
 * @param aliases     i sinonimi univoci, nelle due lingue: collegano un nome scritto a mano a questo esercizio
 * @param searchWords le parole di ricerca: suggeriscono soltanto, non collegano mai («panca» sta su più esercizi)
 * @param pattern     lo schema di movimento
 * @param equipment   l'attrezzo
 * @param level       il livello della sorgente, quella del disegno per i {@code repdb}
 * @param role        il suo posto in una seduta (lotto 2, §5.4 del piano): principale, secondario, accessorio
 * @param technique   quanta tecnica chiede, da 1 a 3: un principiante non parte da un 3
 * @param unilateral  un lato alla volta: fuori dallo spazio a una gamba, a pari merito viene prima il gemello a due
 *                    lati ({@code GymCandidates.score}); lo spazio a una gamba conta già il lavoro due volte
 *                    ({@code GymSkeleton.Slot.seconds})
 * @param load        cosa carica, come gli esercizi delle schede ({@link ExerciseLoad}): le gambe pesanti non vanno
 *                    il giorno prima di una seduta dura di corsa
 * @param minPlace    il luogo più povero dove si fa: una trazione vuole una sbarra, quindi non il corpo libero
 * @param serves      le discipline dell'app che serve (§5.9): la palestra di chi corre non è quella di chi nuota
 * @param dose        come si conta una serie: ripetizioni, secondi (un plank, il vogatore) o metri (la slitta)
 * @param cueIt       come si esegue, in italiano: una o due frasi, scritte una volta e riviste da Davide
 * @param cueEn       come si esegue, in inglese
 * @param primaryMuscles   i muscoli che fanno il lavoro (dal 10/10; Luca: <i>«categorizzare ogni esercizio con i
 *                         gruppi muscolari coinvolti e quanto viene coinvolto, così il modello non deve capirlo da
 *                         sé»</i>): almeno uno. Quelli di free-exercise-db, corretti dove la voce è un altro esercizio;
 *                         per i {@code repdb} quelli di RepDB, portati sui nostri diciotto
 * @param secondaryMuscles i muscoli che aiutano: coinvolti meno, mai anche fra i principali
 * @param retired     tolto: non si propone più, ma un id pubblicato non sparisce mai
 * @param illustration il disegno di RepDB (24/11), o null. Prima i nostri del CrossFit, che free-exercise-db non ha;
 *                     poi, lo stesso giorno, tutti quelli che in RepDB hanno un equivalente o una variante vicina, al
 *                     posto della foto, per avere uno stile solo; e i {@code repdb}, con il loro id. Null solo sui
 *                     sedici di free-exercise-db senza equivalente, che tengono la loro foto
 */
public record CatalogExercise(String id, String source, String nameIt, String nameEn, List<String> aliases,
        List<String> searchWords, Pattern pattern, Equipment equipment, Level level, Role role, int technique,
        boolean unilateral, ExerciseLoad load, GymPlace minPlace, List<SportType> serves, Dose dose, String cueIt,
        String cueEn, List<Muscle> primaryMuscles, List<Muscle> secondaryMuscles, boolean retired,
        Illustration illustration) {

    public CatalogExercise {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        primaryMuscles = primaryMuscles == null ? List.of() : List.copyOf(primaryMuscles);
        secondaryMuscles = secondaryMuscles == null ? List.of() : List.copyOf(secondaryMuscles);
        searchWords = searchWords == null ? List.of() : List.copyOf(searchWords);
        serves = serves == null ? List.of() : List.copyOf(serves);
    }

    /** Il nome nella lingua dell'atleta: l'inglese per {@code en}, l'italiano per tutto il resto. */
    public String name(String language) {
        return "en".equals(language) ? nameEn : nameIt;
    }

    /** Come si esegue, nella lingua dell'atleta, con la stessa regola del nome. */
    public String cue(String language) {
        return "en".equals(language) ? cueEn : cueIt;
    }

    /** La sorgente che ha le foto: le sue due, partenza e arrivo, sono in {@code static/img/esercizi}. */
    public static final String PHOTO_SOURCE = "free-exercise-db";

    /**
     * Dove stanno i disegni di RepDB: una cartella loro, perché le immagini restano in cache un anno
     * ({@code src/main/resources/static/CLAUDE.md}) e i 153 esercizi che avevano la foto hanno cambiato immagine con lo
     * stesso id: con lo stesso nome il telefono avrebbe tenuto la foto.
     */
    public static final String DRAWINGS = "/img/esercizi/disegni/";

    /** Dove stanno le foto di free-exercise-db, da sempre: dal 24/11 solo i sedici senza un disegno in RepDB. */
    public static final String PHOTOS = "/img/esercizi/";

    /**
     * Ha la sua immagine: il disegno di RepDB, o la foto di free-exercise-db dove il disegno non c'è (26/10, Luca: «Vorrei
     * mettere anche le img?»; 24/11, uno stile solo). Dal 24/11 vero per ogni esercizio del catalogo - «Ogni esercizio
     * deve avere un immagine correlata SEMPRE» - e lo tiene {@code EveryCatalogPhotoIsThereTest}, con i file: un
     * controllo del disco a ogni pagina no. Il manubrio resta per i nomi scritti a mano, che il catalogo non ha.
     */
    public boolean hasPhotos() {
        return illustration != null || PHOTO_SOURCE.equals(source);
    }

    /**
     * L'immagine grande di una posa, da {@code static}: {@code 0} la partenza (o la posa sola), {@code 1} l'arrivo. Il
     * disegno vince sulla foto.
     */
    public String picture(int pose) {
        return folder() + id + "-" + pose + ".webp";
    }

    /** La stessa posa nella misura della miniatura, nella cartella {@code mini/} accanto. */
    public String thumbnail(int pose) {
        return folder() + "mini/" + id + "-" + pose + ".webp";
    }

    private String folder() {
        return illustration != null ? DRAWINGS : PHOTOS;
    }

    /**
     * Un'immagine sola, senza partenza e arrivo: l'illustrazione che la sorgente disegna in una posa (la wall ball, il
     * burpee, la corda, le tenute). La miniatura non si alterna, e il foglio non dice «Partenza» e «Arrivo».
     */
    public boolean onePose() {
        return illustration != null && illustration.poses() == 1;
    }

    /**
     * Il disegno di un esercizio, da RepDB (24/11, «Trova un GitHub per CrossFit con immagini degli esercizi e caricalo
     * sull'app», poi «Sostituisci tutte le immagini realistiche per avere un solo stile»): il suo id nella sorgente, e
     * quante pose ha - due, partenza e arrivo, o una. La licenza permette l'uso nell'app, anche a pagamento, con la
     * citazione visibile, che sta nel piè di pagina ({@code footer.exerciseData}); niente ridistribuzione dei file come
     * raccolta, e niente modelli generativi: non si mandano al modello, e non se ne fanno altri a loro somiglianza.
     *
     * @param repdb l'id nella sorgente ({@code wall-ball}): solo lo strumento lo legge, i file prendono l'id nostro
     * @param poses 2 ({@code -start} e {@code -peak}) o 1 ({@code -main})
     */
    public record Illustration(String repdb, int poses) {
    }

    /** Lo schema di movimento: un personal trainer riempie una seduta per schemi, e solo dopo pensa ai muscoli. */
    public enum Pattern {
        SQUAT, HINGE, SINGLE_LEG, KNEE_ISOLATION, CALVES, HORIZONTAL_PUSH, CHEST_ISOLATION, VERTICAL_PUSH,
        SHOULDER_ISOLATION, HORIZONTAL_PULL, VERTICAL_PULL, BICEPS, TRICEPS, CORE, CARRY, POWER, CONDITIONING
    }

    /** L'attrezzo, con i nomi della sorgente. */
    public enum Equipment {
        BARBELL, DUMBBELL, BODY_ONLY, CABLE, MACHINE, KETTLEBELL, BANDS, MEDICINE_BALL, EXERCISE_BALL, EZ_BAR, OTHER,
        NONE
    }

    /** Il livello della sorgente. */
    public enum Level {
        BEGINNER, INTERMEDIATE, EXPERT
    }

    /**
     * Il posto in una seduta (NSCA, ACSM 2009): prima i principali, multiarticolari pesanti; poi i secondari,
     * multiarticolari di supporto e una gamba; in fondo gli accessori, isolamento, core e condizionamento. Quando i
     * minuti non bastano si toglie un accessorio, mai un principale.
     */
    public enum Role {
        MAIN, ASSISTANCE, ACCESSORY
    }

    /** Come si conta una serie: un plank non si fa «dieci volte», e una slitta si spinge per metri. */
    public enum Dose {
        REPS, SECONDS, METRES
    }

    /**
     * I gruppi muscolari: i diciassette di free-exercise-db, più il tibiale, che la fonte non ha e che serve al «Tibial
     * raise». Ognuno dice in quali zone del corpo del dolore ({@link BodyArea}) lavora: è così che i principali di un
     * esercizio si aggiungono alle zone del suo schema ({@code PainAdaptation.loadedBy}). Gli avambracci sono il polso e
     * il gomito: la presa li carica tutti e due.
     */
    public enum Muscle {
        ABDOMINALS(BodyArea.CORE), ABDUCTORS(BodyArea.HIP), ADDUCTORS(BodyArea.HIP), BICEPS(BodyArea.BICEPS),
        CALVES(BodyArea.CALF), CHEST(BodyArea.CHEST), FOREARMS(BodyArea.WRIST, BodyArea.ELBOW),
        GLUTES(BodyArea.GLUTES), HAMSTRINGS(BodyArea.HAMSTRINGS), LATS(BodyArea.UPPER_BACK),
        LOWER_BACK(BodyArea.LOWER_BACK), MIDDLE_BACK(BodyArea.UPPER_BACK), NECK(BodyArea.NECK),
        QUADRICEPS(BodyArea.QUADS), SHOULDERS(BodyArea.SHOULDER), TRAPS(BodyArea.UPPER_BACK),
        TRICEPS(BodyArea.TRICEPS), TIBIALIS(BodyArea.ANKLE_FOOT);

        private final Set<BodyArea> areas;

        Muscle(BodyArea first, BodyArea... more) {
            this.areas = EnumSet.of(first, more);
        }

        /** Le zone del corpo in cui lavora. */
        public Set<BodyArea> areas() {
            return EnumSet.copyOf(areas);
        }
    }
}
