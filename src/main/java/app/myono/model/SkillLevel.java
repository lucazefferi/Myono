package app.myono.model;

/**
 * Il livello dichiarato in una disciplina senza un numero che lo misuri: CrossFit e OCR (31/10, Luca: «livello principiante
 * intermedio e avanzato per CrossFit»). Scritto come testo in {@code user_disciplines.skill_level}, con il suo {@code CHECK}
 * (V190).
 */
public enum SkillLevel {
    BEGINNER,
    INTERMEDIATE,
    ADVANCED;

    /** Il valore del modulo, o null: vuoto, o una parola che non e' una delle tre, vuol dire «non l'ha detto». */
    public static SkillLevel fromForm(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        for (SkillLevel level : values()) {
            if (level.name().equals(typed.strip())) {
                return level;
            }
        }
        return null;
    }
}
