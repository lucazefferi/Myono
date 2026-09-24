package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Un numero di pagina scritto a mano non diventa un 500 (scan, giro 4).
 *
 * <p>{@code /sessions?page=214748365} moltiplicato per la pagina andava in overflow e dava un OFFSET
 * negativo; {@code /storico/gare?p=300000000} faceva lanciare a Spring Data «Page offset exceeds
 * Integer.MAX_VALUE». Solo i dati dell'atleta stesso, ma ogni volta un ERROR nei log e un 5xx nel
 * contatore. Una pagina oltre l'ultima è una pagina vuota, come quelle che mancano.
 */
class APageNumberStaysInScaleTest {

    @Test
    void anyNumberIsAPageTheDatabaseCanRead() {
        assertThat(Pages.within(null)).isZero();
        assertThat(Pages.within(-3)).isZero();
        assertThat(Pages.within(4)).isEqualTo(4);
        assertThat(Pages.within(Integer.MAX_VALUE)).isEqualTo(Pages.LAST);
        assertThat((long) Pages.LAST * 100).as("anche per cento righe a pagina").isLessThan(Integer.MAX_VALUE);
    }
}
