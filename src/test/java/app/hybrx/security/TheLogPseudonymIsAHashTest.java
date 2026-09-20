package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quello che nel log si chiama «emailHash» è un hash.
 *
 * <p>Era {@code String.hashCode()}: 32 bit, senza sale, reversibile con una moltiplicazione — un
 * campo che prometteva una pseudonimizzazione che il valore non dava, e che permetteva a chi legge
 * il log di confermare che una persona nominata ha un account. Audit di sicurezza di settembre
 * 2026, B-3.
 */
class TheLogPseudonymIsAHashTest {

    @Test
    @DisplayName("stesso indirizzo, stesso pseudonimo nel processo; e non e' hashCode")
    void itIsStableWithinTheProcessAndNotHashCode() {
        String email = "mario@example.com";

        String once = LoginThrottleFilter.pseudonym(email);
        String again = LoginThrottleFilter.pseudonym(email);

        assertThat(once).isEqualTo(again);
        assertThat(once).hasSize(16).matches("[0-9a-f]+");
        assertThat(once).isNotEqualTo(String.valueOf(email.hashCode()));
        assertThat(LoginThrottleFilter.pseudonym("maria@example.com")).isNotEqualTo(once);
    }
}
