package app.myono.dto;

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
 *                   le attive, mai una stima della giornata intera; dal 20/10, con il telefono che somma la
 *                   giornata, le attive del giorno misurate da lui ({@link DailyEnergy#wholeDay()})
 * @param wholeDay   se {@code burnedKcal} sono le attive della giornata intera, dal telefono: la riga del monitor
 *                   allora dice «Attive di oggi» e non «Allenamento (attive)»
 */
public record CalorieBalance(int intakeKcal, int burnedKcal, boolean wholeDay) {

    /** Gli allenamenti soli, com'era prima del telefono. */
    public CalorieBalance(int intakeKcal, int burnedKcal) {
        this(intakeKcal, burnedKcal, false);
    }

    /**
     * Assunte meno consumate: il numero grande, quando c'è una spesa da togliere.
     */
    public int netKcal() {
        return intakeKcal - burnedKcal;
    }

    /**
     * La barra delle calorie nel monitor: il netto sull'obiettivo del giorno, sopra le tre dei
     * macronutrienti (Davide, 25/09).
     *
     * <p>Il netto e non il mangiato, perché la barra segue la cifra grande: 910 mangiate e 389 spese
     * su 2300 sono 521 / 2300, il 23%. Senza allenamento il netto è il mangiato, e la barra è la
     * stessa. Un netto negativo - allenamento prima del primo pasto - è una barra vuota, mai una
     * larghezza negativa, mentre il numero accanto resta negativo come quello grande. Oltre
     * l'obiettivo la barra resta piena e il numero cambia colore, come per i macronutrienti
     * ({@link NutritionDay.Bar}).
     *
     * @param targetKcal l'obiettivo di calorie del giorno
     * @return null senza obiettivo - un profilo senza peso - e la carta non disegna la riga
     */
    public NutritionDay.Bar netBar(Integer targetKcal) {
        return targetKcal == null ? null : NutritionDay.Bar.of(netKcal(), targetKcal);
    }

    /**
     * Il tetto delle assunte di oggi: l'obiettivo più quello che l'allenamento ha speso. È il numero accanto al totale
     * mangiato nella riga «Calorie» (Davide, 20/11: <i>«questa sezione deve mostrare il totale delle assunte. Le effettive sono
     * già sopra»</i>): 2582 mangiate con 133 spese e 2600 di obiettivo sono 2582 su 2733, e il netto - 2449 su 2600 - sta nella
     * cifra grande, che non cambia.
     */
    public int allowanceKcal(int targetKcal) {
        return targetKcal + burnedKcal;
    }

    /**
     * La barra della riga «Calorie»: il mangiato sul suo tetto ({@link #allowanceKcal}). Oltre il tetto la barra resta piena e
     * il numero cambia colore, come per i macronutrienti. La cifra grande e il suo anello seguono ancora il netto
     * ({@link #netBar}).
     *
     * @return null senza obiettivo - un profilo senza peso - e la carta non disegna la riga
     */
    public NutritionDay.Bar intakeBar(Integer targetKcal) {
        return targetKcal == null ? null : NutritionDay.Bar.of(intakeKcal, allowanceKcal(targetKcal));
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
