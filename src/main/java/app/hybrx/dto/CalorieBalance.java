package app.hybrx.dto;

/**
 * Quanto ha mangiato oggi e quanto gli è costato allenarsi, con la differenza già fatta.
 *
 * <p>Esiste perché la differenza non va calcolata nella pagina. È la stessa regola per cui un
 * numero non lo deriva il modello: chi legge una sottrazione scritta in un attributo Thymeleaf non
 * può dire da dove vengono i due addendi, e nessun test può prenderla. Qui è un metodo, con il suo
 * nome, e {@code TheNutritionCardSubtractsTrainingTest} lo interroga.
 *
 * <p><b>Il netto può essere negativo, e resta negativo.</b> Un'ora di corsa prima di colazione è
 * meno 600, ed è un fatto vero della giornata; azzerarlo sarebbe inventare un pasto che non c'è
 * stato. Lo stesso motivo per cui {@link DailyEnergy} non somma il metabolismo basale: un numero
 * comodo messo accanto a quello che si è mangiato viene letto come un permesso.
 *
 * @param intakeKcal quello che ha mangiato, dalle righe registrate oggi
 * @param burnedKcal quello che gli sono costati gli allenamenti di oggi, da {@link DailyEnergy} —
 *                   solo allenamento, mai una stima della giornata intera
 */
public record CalorieBalance(int intakeKcal, int burnedKcal) {

    /**
     * Assunte meno consumate: il numero grande, quando c'è una spesa da togliere.
     */
    public int netKcal() {
        return intakeKcal - burnedKcal;
    }

    /**
     * Se oggi c'è stato un allenamento con un costo.
     *
     * <p>È quello che decide fra le due forme della carta: senza spesa il riquadro resta esattamente
     * quello di prima — un numero e il suo bersaglio — perché tre righe di cui due dicono zero sono
     * tre righe che spiegano una sottrazione che non è avvenuta.
     */
    public boolean hasBurn() {
        return burnedKcal > 0;
    }
}
