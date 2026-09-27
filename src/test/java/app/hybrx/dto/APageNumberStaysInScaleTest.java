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
        assertThat(Pages.within((Integer) null)).isZero();
        assertThat(Pages.within(-3)).isZero();
        assertThat(Pages.within(4)).isEqualTo(4);
        assertThat(Pages.within(Integer.MAX_VALUE)).isEqualTo(Pages.LAST);
        assertThat((long) Pages.LAST * 100).as("anche per cento righe a pagina").isLessThan(Integer.MAX_VALUE);
    }

    /**
     * La pagina che i moduli dello storico rimandano in un campo nascosto (taglio 8, E5): quello che non
     * si legge è la prima pagina, non una risposta 400, e un numero enorme è l'ultima.
     */
    @Test
    void aPageTypedInAFieldIsAPageToo() {
        assertThat(Pages.read(null)).isZero();
        assertThat(Pages.read("")).isZero();
        assertThat(Pages.read("-3")).isZero();
        assertThat(Pages.read("2.0")).isZero();
        assertThat(Pages.read("٣")).as("solo cifre ASCII").isZero();
        assertThat(Pages.read("2")).isEqualTo(2);
        assertThat(Pages.read("999999")).isEqualTo(Pages.LAST);
        assertThat(Pages.read("99999999999")).as("troppo lungo per un int").isZero();
    }
}
