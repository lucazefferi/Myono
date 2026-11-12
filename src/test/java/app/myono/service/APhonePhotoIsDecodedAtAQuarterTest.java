package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una foto da 48 megapixel per il modello si decodifica a un quarto dei pixel.
 *
 * <p><b>Scan S-140.</b> Il javadoc lo diceva e il conto no: il passo era {@code lato / (2 × 2048)} in
 * divisione intera, cioè 1 per ogni lato fino a 8191 pixel - e una foto da 48 MP ne ha 8064. Veniva
 * decodificata intera: misurati 328 MB allocati per ridurla a 2048 pixel, contro un heap di 1536.
 * Arrotondato per eccesso sono 118 MB, quanto una foto da 12 MP. Qui l'aritmetica, su ogni lato fino
 * al tetto dei 50 megapixel: la foto decodificata non scende mai sotto il lato che si vuole (niente
 * qualità persa) e, sopra il doppio, non lo supera mai di più del doppio (la memoria).
 */
class APhonePhotoIsDecodedAtAQuarterTest {

    private static final int EDGE = ImageShrink.MODEL_EDGE_PX;

    @Test
    @DisplayName("48 MP si leggono a un pixel su due per lato, 12 MP interi")
    void theCommonPhoneSizes() {
        assertThat(ImageShrink.subsampling(8064, 6048, EDGE)).isEqualTo(2);
        assertThat(ImageShrink.subsampling(4032, 3024, EDGE)).isEqualTo(1);
    }

    @Test
    @DisplayName("per ogni lato, la foto letta sta fra il lato voluto e il suo doppio")
    void theDecodedEdgeStaysBetweenOnceAndTwiceTheTarget() {
        for (int longEdge = 1; longEdge <= 50_000; longEdge++) {
            int step = ImageShrink.subsampling(longEdge, 1, EDGE);
            int decoded = Math.ceilDiv(longEdge, step);
            assertThat(decoded).as("lato %d, passo %d", longEdge, step).isGreaterThanOrEqualTo(Math.min(longEdge, EDGE));
            if (longEdge > 2 * EDGE) {
                assertThat(decoded).as("lato %d, passo %d", longEdge, step).isLessThanOrEqualTo(2 * EDGE);
            }
        }
    }
}
