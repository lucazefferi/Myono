package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'andamento dei carichi di un esercizio, come lo legge il disegno.
 *
 * <p><b>Chiesto così:</b> <i>"aggiungi per ogni esercizio una voce «trend carichi» che apre un
 * grafico con l'andamento dei carichi nelle sedute, per vedere incrementi nel tempo"</i>. E poi la
 * domanda che ha deciso cosa ci va dentro: <i>"ma se il 20 settembre ho fatto 3 serie di panca
 * piana con pesi diversi, cosa metti nel trend? La serie con peso più alto?"</i> — sì, con le sue
 * ripetizioni accanto, perché è un numero misurato e le ripetizioni sono ciò che impedisce al
 * grafico di raccontare una salita che non c'è stata.
 */
class LoadTrendViewTest {

    private static LoadTrendView trend(String... kg) {
        List<LoadTrendView.Moment> sedute = new java.util.ArrayList<>();
        for (int i = 0; i < kg.length; i++) {
            sedute.add(new LoadTrendView.Moment(
                    LocalDate.of(2026, 9, 1).plusDays(i * 3L).atTime(18, 30),
                    new BigDecimal(kg[i]), "8"));
        }
        return LoadTrendView.fromMoments("Panca piana", sedute);
    }

    /**
     * Due sedute nello stesso giorno sono due sedute.
     *
     * <p>Scritto dopo che non lo erano: <i>"ho fatto due sedute, nella seconda ho aumentato i
     * carichi ma non vedo nulla in trend carichi"</i>. Il conto raggruppava per data solare, le due
     * sedute finivano nello stesso mucchio e il foglio diceva che ne servono almeno due — a chi ne
     * aveva appena fatte due. E le altre due viste sullo stesso dato, la miniatura nella carta e il
     * grafico della scheda, raggruppano per seduta nel database: il foglio era l'unico a contare in
     * un altro modo.
     *
     * <p>Il resto dell'invariante nello stesso test, perche' e' un pezzo solo: di ogni seduta si
     * tiene <b>la serie piu' pesante</b> con le sue ripetizioni, e l'ordine e' cronologico anche se
     * dal database le righe arrivano dalla piu' recente.
     */
    @Test
    @DisplayName("due sedute nello stesso giorno sono due punti, non uno")
    void twoSessionsInOneDayAreTwoSessions() {
        java.time.Instant mattina = java.time.Instant.parse("2026-09-21T08:00:00Z");
        java.time.Instant pomeriggio = java.time.Instant.parse("2026-09-21T16:00:00Z");
        java.util.UUID prima = java.util.UUID.randomUUID();
        java.util.UUID seconda = java.util.UUID.randomUUID();

        // Dalla piu' recente, come le manda il database, e con piu' serie per seduta.
        LoadTrendView trend = LoadTrendView.fromSets("Panca piana", List.of(
                new LoadSet(seconda, pomeriggio, new BigDecimal("80.00"), "4"),
                new LoadSet(seconda, pomeriggio, new BigDecimal("75.00"), "6"),
                new LoadSet(prima, mattina, new BigDecimal("72.50"), "4"),
                new LoadSet(prima, mattina, new BigDecimal("62.50"), "10")),
                java.time.ZoneId.of("Europe/Rome"), 8);

        assertThat(trend.hasTrend())
                .as("due sedute nello stesso giorno: il foglio ha un andamento da disegnare")
                .isTrue();
        assertThat(trend.sessions()).hasSize(2);
        assertThat(trend.first().kg()).as("la serie piu' pesante della prima").isEqualByComparingTo("72.50");
        assertThat(trend.first().reps()).as("con le ripetizioni di quella serie").isEqualTo("4");
        assertThat(trend.latest().kg()).as("e quella della seconda, che viene dopo").isEqualByComparingTo("80.00");
        assertThat(trend.deltaLabel(Locale.ITALIAN)).isEqualTo("+7,5");
        // *"Metti anche l'ora quando e' lo stesso giorno."* Due righe con la stessa data si
        // leggono come una ripetizione e non come due sedute.
        assertThat(trend.first().dayLabel(Locale.ITALIAN)).isEqualTo("21 set, 10:00");
        assertThat(trend.latest().dayLabel(Locale.ITALIAN)).isEqualTo("21 set, 18:00");
    }

    /** E su giorni diversi l'ora non c'e': sotto a un pallino sarebbe rumore. */
    @Test
    @DisplayName("su giorni diversi l'etichetta e' la sola data")
    void differentDaysCarryNoTime() {
        LoadTrendView trend = trend("60", "62.5");

        assertThat(trend.first().dayLabel(Locale.ITALIAN)).isEqualTo("1 set");
        assertThat(trend.latest().dayLabel(Locale.ITALIAN)).isEqualTo("4 set");
        assertThat(trend.sessions()).allSatisfy(seduta ->
                assertThat(seduta.withTime()).isFalse());
    }

    /** E la finestra si taglia dalla parte vecchia: le ultime, non le prime. */
    @Test
    @DisplayName("oltre la finestra si tengono le sedute piu' recenti")
    void theWindowKeepsTheRecentOnes() {
        List<LoadSet> righe = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            righe.add(new LoadSet(java.util.UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-01T08:00:00Z").plusSeconds(i * 86400L),
                    new BigDecimal(String.valueOf(60 + i)), "8"));
        }

        LoadTrendView trend = LoadTrendView.fromSets("Panca piana", righe,
                java.time.ZoneId.of("Europe/Rome"), 3);

        assertThat(trend.sessions()).hasSize(3);
        assertThat(trend.first().kg()).isEqualByComparingTo("62");
        assertThat(trend.latest().kg()).isEqualByComparingTo("64");
    }

    @Test
    @DisplayName("sotto due sedute non c'e' un andamento da disegnare")
    void oneSessionIsNotATrend() {
        assertThat(trend("60").hasTrend()).isFalse();
        assertThat(trend("60", "62.5").hasTrend()).isTrue();
    }

    @Test
    @DisplayName("lo scarto e' fra la prima seduta e l'ultima, e sa da che parte va")
    void theDeltaIsFirstToLast() {
        LoadTrendView su = trend("60", "62.5", "70");
        assertThat(su.deltaLabel(Locale.ITALIAN)).isEqualTo("+10");
        assertThat(su.isUp()).isTrue();
        assertThat(su.isDown()).isFalse();

        LoadTrendView giu = trend("70", "65");
        assertThat(giu.deltaLabel(Locale.ITALIAN)).isEqualTo("-5");
        assertThat(giu.isDown()).isTrue();
    }

    /**
     * <b>Le righe dell'asse portano i carichi veri</b>, non gli estremi della scala. La scala ha un
     * margine sopra e sotto — serve a non schiacciare la linea contro il bordo — e scriverlo
     * sull'asse darebbe numeri che l'atleta non ha mai sollevato: «71» e «59» accanto a una serie
     * fatta di 60 e 70.
     */
    @Test
    @DisplayName("l'asse segna i carichi fatti, non i bordi della scala")
    void theAxisShowsRealLoads() {
        List<LoadTrendView.Rule> righe = trend("60", "65", "70").grid(Locale.ITALIAN);

        assertThat(righe).extracting(LoadTrendView.Rule::kgLabel)
                .containsExactly("70", "65", "60");
    }

    /** La virgola dove si scrive la virgola, e nessuno zero di troppo. */
    @Test
    @DisplayName("62,5 e non 62.5 ne' 62,50")
    void itWritesTheNumberTheWayTheAthleteDoes() {
        LoadTrendView t = trend("60", "62.50");

        assertThat(t.latest().kgLabel(Locale.ITALIAN)).isEqualTo("62,5");
        assertThat(t.latest().kgLabel(Locale.ENGLISH)).isEqualTo("62.5");
        assertThat(t.deltaLabel(Locale.ITALIAN)).isEqualTo("+2,5");
    }

    /**
     * <b>La curva è una curva.</b> Il {@code d} è fatto di cubiche e non di segmenti: <i>"tutti i
     * grafici periodizzati in app devono avere andamento tangenziale curvo, non a linee rette"</i>.
     * Che non inventi picchi lo tiene fermo {@code SmoothPathTest}; qui si controlla solo che il
     * grafico la usi davvero, perché una vista che torna a una spezzata non lo dice a nessuno.
     */
    @Test
    @DisplayName("il disegno del foglio e' una curva")
    void theChartIsACurve() {
        LoadTrendView t = trend("60", "62.5", "65", "70");

        assertThat(t.path()).startsWith("M ").contains(" C ");
        assertThat(t.dots()).hasSize(4);
        assertThat(t.lastDot()).isEqualTo(t.dots().get(3));
    }

    /**
     * Dieci sedute allo stesso carico non sono una divisione per zero: la linea sta in mezzo al
     * riquadro, che è anche il posto giusto per un andamento piatto.
     */
    @Test
    @DisplayName("tutte le sedute allo stesso carico: una linea in mezzo, non un errore")
    void aFlatTrendIsDrawnInTheMiddle() {
        LoadTrendView t = trend("60", "60", "60");

        assertThat(t.dots()).extracting(app.myono.util.SmoothPath.Point::y)
                .containsOnly(55.0);
        assertThat(t.deltaLabel(Locale.ITALIAN)).isEqualTo("0");
        assertThat(t.isUp()).isFalse();
        assertThat(t.isDown()).isFalse();
    }

    /** Le sedute in elenco si leggono dalla più recente, come ogni elenco di date. */
    @Test
    @DisplayName("l'elenco parte dall'ultima seduta")
    void theListStartsFromTheNewest() {
        assertThat(trend("60", "65", "70").newestFirst())
                .extracting(seduta -> seduta.kg().toPlainString())
                .containsExactly("70", "65", "60");
    }

    /** 22/11, la regola dei grafici: tre settimane di pausa erano un passo come gli altri. */
    @Test
    @DisplayName("ogni seduta sta al suo giorno: tre settimane di pausa sono tre settimane di spazio")
    void aSessionStandsOnItsDay() {
        java.time.Instant day1 = java.time.Instant.parse("2026-10-01T17:00:00Z");
        LoadTrendView trend = LoadTrendView.fromSets("Panca piana", List.of(
                new LoadSet(java.util.UUID.randomUUID(), day1, new BigDecimal("60"), "8"),
                new LoadSet(java.util.UUID.randomUUID(), day1.plus(java.time.Duration.ofDays(1)), new BigDecimal("62.5"), "8"),
                new LoadSet(java.util.UUID.randomUUID(), day1.plus(java.time.Duration.ofDays(22)), new BigDecimal("65"), "6")),
                java.time.ZoneId.of("Europe/Rome"), 8);

        var dots = trend.dots();
        double oneDay = dots.get(1).x() - dots.get(0).x();
        assertThat(dots.get(2).x() - dots.get(1).x()).isCloseTo(21 * oneDay, org.assertj.core.data.Offset.offset(0.01));
    }
}
