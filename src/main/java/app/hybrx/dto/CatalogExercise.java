package app.hybrx.dto;

import java.util.List;

/**
 * Un esercizio del catalogo (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md`): una riga di
 * {@code src/main/resources/catalogo/esercizi.json}, l'unica sorgente.
 *
 * @param id          l'id della sorgente ({@code Barbell_Squat}), o {@code hybrx_…} per i nostri; non cambia mai
 * @param source      {@code free-exercise-db} o {@code hybrx}
 * @param nameIt      il nome in italiano
 * @param nameEn      il nome in inglese
 * @param aliases     i sinonimi univoci, nelle due lingue: collegano un nome scritto a mano a questo esercizio
 * @param searchWords le parole di ricerca: suggeriscono soltanto, non collegano mai («panca» sta su più esercizi)
 * @param pattern     lo schema di movimento
 * @param equipment   l'attrezzo
 * @param level       il livello della sorgente
 * @param retired     tolto: non si propone più, ma un id pubblicato non sparisce mai
 */
public record CatalogExercise(String id, String source, String nameIt, String nameEn, List<String> aliases,
        List<String> searchWords, Pattern pattern, Equipment equipment, Level level, boolean retired) {

    public CatalogExercise {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        searchWords = searchWords == null ? List.of() : List.copyOf(searchWords);
    }

    /** Il nome nella lingua dell'atleta: l'inglese per {@code en}, l'italiano per tutto il resto. */
    public String name(String language) {
        return "en".equals(language) ? nameEn : nameIt;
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
}
