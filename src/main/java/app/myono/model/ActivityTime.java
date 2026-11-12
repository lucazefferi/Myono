package app.myono.model;

/**
 * Il tempo di lavoro di un'attività: quello in movimento, e il trascorso solo quando manca.
 *
 * <p>Ogni attività porta due tempi: {@code duration_s}, il trascorso dal via allo stop con tutte le
 * pause, e {@code moving_time_s}, quello del timer - il «Tempo totale» di Garmin, «Moving time» di
 * Strava. Il passo e il carico usavano già il secondo, e quattro posti che mostrano un tempo il
 * primo. Davide, 25/09, con la foto di una ripetuta: <i>«ho stoppato il timer nei riposi tra
 * ripetute. Garmin legge effettivi 28 min ma app prende il tempo totale»</i> - la card diceva TEMPO
 * 36:23 accanto a PASSO 4:50/km, che su 6 km sono 28:59.
 *
 * <p>Una regola sola, in Java e in SQL, qui: ogni lettore che mostra un tempo di lavoro la chiama,
 * invece di scrivere a mano il suo COALESCE. Il trascorso resta a chi ha bisogno proprio di quello -
 * riconoscere due registrazioni dello stesso allenamento, la finestra del file importato - e le
 * calorie hanno il loro conto, che questa regola non tocca.
 */
public final class ActivityTime {

    private ActivityTime() {
    }

    /**
     * The effective time when they wrote one, else the moving time, else the elapsed
     * time. A moving time of zero is a provider that did not fill it in, not a workout that lasted
     * nothing.
     *
     * <p>The effective time is the athlete's own correction (V119) for when even the moving time is
     * wrong: the timer left running through the rests, auto-pause switched off. It wins wherever this
     * rule is read, which is everywhere a working time is shown.
     */
    public static Integer workSeconds(Integer effectiveSeconds, Integer movingSeconds,
            Integer elapsedSeconds) {
        if (effectiveSeconds != null && effectiveSeconds > 0) {
            return effectiveSeconds;
        }
        return movingSeconds != null && movingSeconds > 0 ? movingSeconds : elapsedSeconds;
    }

    /**
     * The same rule as an SQL expression over the {@code activities} columns.
     *
     * @param alias the table's alias in the query, or null when the columns are unqualified
     */
    public static String sql(String alias) {
        String prefix = alias == null ? "" : alias + ".";
        return "COALESCE(" + prefix + "effective_time_s, NULLIF(" + prefix + "moving_time_s, 0), "
                + prefix + "duration_s)";
    }
}
