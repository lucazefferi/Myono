package app.myono.dto;

import java.time.LocalDate;

/**
 * La barra di consumo dell'AI, una sola per tutti (28/11: <i>«un unica barra di consumo per tutti gli utenti, stile Claude,
 * che ti dice anche tra quante ore ripristina l'uso del coach»</i>; DECISIONI 2026-11-28): quanto della settimana è speso, e
 * sotto quando si ripristina. Prende il posto delle due barre degli admin (le domande e i commenti, dal 04/10) e ribalta la
 * regola 5 della 2026-11-21 (8), «mai una barra né una percentuale».
 *
 * <p>La percentuale è la spesa in dollari della settimana sulla sua parte del tetto al mese ({@code MonthlySpend}): una
 * domanda lunga o una foto pesano più di una domanda corta, come in Claude. Arrotondata al cinque perché la larghezza
 * arriva come classe ({@code fill-N}: la Content-Security-Policy non ammette lo stile in linea).
 *
 * @param percent quanto è speso, da 0 a 100 a passi di cinque
 * @param level   la classe del colore: vuota, {@code ai-left-fill--low} dal 70%, {@code ai-left-fill--spent} dal 90%
 * @param reset   che cosa dice la riga sotto: {@code TODAY} (finita la parte di oggi: fra ore e minuti, alla mezzanotte di
 *                Roma), {@code DAYS} (spesa oggi la parte di più giorni: il giorno in cui torna), {@code SOON} (il tetto in token del giorno, che si riempie da solo), {@code WEEK} (finita la
 *                settimana: il giorno), {@code MONTH} (finito il mese: il giorno), {@code RENEWS} (niente di fermo: quando si
 *                rinnova la settimana)
 * @param hours   con {@code TODAY}, le ore che mancano
 * @param minutes con {@code TODAY}, i minuti oltre le ore
 * @param day     con {@code DAYS}, {@code WEEK}, {@code MONTH} e {@code RENEWS}, il giorno; lo formatta la pagina nella lingua dell'atleta
 */
public record UsageBar(int percent, String level, String reset, long hours, long minutes, LocalDate day) {

    /** Una percentuale da 0 a 100 arrotondata al cinque, per le classi {@code fill-N}. */
    public static int rounded(int percent) {
        return (int) (Math.round(Math.max(0, Math.min(100, percent)) / 5.0) * 5);
    }

    /**
     * Il colore della barra, in tre gradini e non con una sfumatura: il punto di un colore è che si noti senza essere letto.
     * Giallo dal 70%, rosso dal 90%.
     */
    public static String levelFor(int used) {
        if (used >= 90) {
            return "ai-left-fill--spent";
        }
        return used >= 70 ? "ai-left-fill--low" : "";
    }

    /** La chiave della riga sotto la barra: {@code ai.usage.reset.<reset>}, e per oggi con o senza le ore. */
    public String resetKey() {
        if ("TODAY".equals(reset)) {
            return hours > 0 ? "ai.usage.reset.TODAY" : "ai.usage.reset.TODAY_MINUTES";
        }
        return "ai.usage.reset." + reset;
    }

    /** Come si scrive il giorno: «lunedì 1» per una settimana, «10 dicembre» per il mese; null senza giorno. */
    public String dayPattern() {
        if (day == null) {
            return null;
        }
        return "MONTH".equals(reset) ? "d MMMM" : "EEEE d";
    }
}
