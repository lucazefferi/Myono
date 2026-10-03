package app.hybrx.service;

import java.util.Locale;

import app.hybrx.model.SorenessArea;
import app.hybrx.model.SportType;

/**
 * Un fatto sull'atleta che il suo registro regge, prima che diventi una frase.
 *
 * <p>Deciso da Luca il 03/10: <i>«le note devono diventare delle abitudini che il coach ha capito da
 * te, una derivata calcolata dai dati strutturati»</i>. Le classi {@code *Evidence} contano dalle
 * tabelle e producono questi; {@link HabitSentences} li scrive nella lingua dell'atleta; la notte li
 * salva in {@code ai_memory} con la chiave, una riga per chiave, e toglie quelli che non reggono più.
 *
 * <p>La chiave è stabile e dice tutto: {@code adherence.running.all}, {@code checkin.sore.calves}.
 * Lo stesso fatto non può esistere con due chiavi, ed è il registro dei fatti di {@code DA-FARE.md}
 * §1 in piccolo. Niente numeri nel fatto: una frase con dentro una cifra è una fotografia, e letta
 * fra un mese mente.
 *
 * @param key         la chiave, una per atleta in {@code ai_memory.habit_key}; al più 60 caratteri
 * @param sentenceKey la chiave del messaggio che la scrive ({@code habit.*} in {@code messages*.properties})
 * @param subjectKey  la chiave del messaggio per {@code {0}} nella frase - la disciplina, la zona - o null
 */
public record HabitFact(String key, String sentenceKey, String subjectKey) {

    /** Quanto può essere lunga una chiave: la colonna è {@code varchar(60)}. */
    static final int LONGEST_KEY = 60;

    public HabitFact {
        if (key == null || key.isBlank() || key.length() > LONGEST_KEY) {
            throw new IllegalArgumentException("a habit key is one to sixty characters: " + key);
        }
        if (sentenceKey == null || !sentenceKey.startsWith("habit.")) {
            throw new IllegalArgumentException("a habit sentence is a habit.* message: " + sentenceKey);
        }
    }

    /** Un fatto senza soggetto: «il peso scende da settimane». */
    public static HabitFact of(String key, String sentenceKey) {
        return new HabitFact(key, sentenceKey, null);
    }

    /** Un fatto su una disciplina: «tende a fare tutte le sedute di corsa che mette in agenda». */
    public static HabitFact about(String key, String sentenceKey, SportType sport) {
        return new HabitFact(key, sentenceKey, "sport." + sport.name().toLowerCase(Locale.ROOT));
    }

    /** Un fatto su una zona del corpo: «riporta spesso indolenzimento ai polpacci». */
    public static HabitFact about(String key, String sentenceKey, SorenessArea area) {
        return new HabitFact(key, sentenceKey, "checkin.area." + area.name().toLowerCase(Locale.ROOT));
    }
}
