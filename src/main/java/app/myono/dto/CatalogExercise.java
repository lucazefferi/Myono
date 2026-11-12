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
 * @param id          l'id della sorgente ({@code Barbell_Squat}), o {@code own_…} per i nostri ({@code hybrx_…} fino al
 *                    12/11: quelli restano nel file, ritirati); non cambia mai
 * @param source      {@code free-exercise-db} o {@code own}
 * @param nameIt      il nome in italiano
 * @param nameEn      il nome in inglese
 * @param aliases     i sinonimi univoci, nelle due lingue: collegano un nome scritto a mano a questo esercizio
 * @param searchWords le parole di ricerca: suggeriscono soltanto, non collegano mai («panca» sta su più esercizi)
 * @param pattern     lo schema di movimento
 * @param equipment   l'attrezzo
 * @param level       il livello della sorgente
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
 *                         sé»</i>): almeno uno. Quelli di free-exercise-db, corretti dove la voce è un altro esercizio
 * @param secondaryMuscles i muscoli che aiutano: coinvolti meno, mai anche fra i principali
 * @param retired     tolto: non si propone più, ma un id pubblicato non sparisce mai
 */
public record CatalogExercise(String id, String source, String nameIt, String nameEn, List<String> aliases,
        List<String> searchWords, Pattern pattern, Equipment equipment, Level level, Role role, int technique,
        boolean unilateral, ExerciseLoad load, GymPlace minPlace, List<SportType> serves, Dose dose, String cueIt,
        String cueEn, List<Muscle> primaryMuscles, List<Muscle> secondaryMuscles, boolean retired) {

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
     * Ha le due foto, partenza e arrivo (26/10, Luca: «Vorrei mettere anche le img?»): tutti quelli di free-exercise-db,
     * scaricati da {@code tools/exercise-photos.py}; i nostri no. Che i file ci siano lo dice
     * {@code EveryCatalogPhotoIsThereTest}, non un controllo del disco a ogni pagina.
     */
    public boolean hasPhotos() {
        return PHOTO_SOURCE.equals(source);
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
