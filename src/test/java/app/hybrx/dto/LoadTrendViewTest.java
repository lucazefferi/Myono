package app.hybrx.dto;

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
        List<LoadTrendView.Session> sedute = new java.util.ArrayList<>();
        for (int i = 0; i < kg.length; i++) {
            sedute.add(new LoadTrendView.Session(
                    LocalDate.of(2026, 9, 1).plusDays(i * 3L), new BigDecimal(kg[i]), "8"));
        }
        return new LoadTrendView("Panca piana", sedute);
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
    @DisplayName("il disegno e' una curva, sul grafico grande e sulla miniatura")
    void bothChartsAreCurves() {
        LoadTrendView t = trend("60", "62.5", "65", "70");

        assertThat(t.path()).startsWith("M ").contains(" C ");
        assertThat(t.sparkPath()).startsWith("M ").contains(" C ");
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

        assertThat(t.dots()).extracting(app.hybrx.util.SmoothPath.Point::y)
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
}
