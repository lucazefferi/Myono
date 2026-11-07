package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;

/**
 * La chiave di una versione: il commit di Railway, o l'ora della build dove il commit non c'e' (04/11, V202).
 */
class ReleaseNumberTest {

    @Test
    @DisplayName("il commit vince sull'ora della build, e una chiave non supera la colonna")
    void theCommitIsTheKey() {
        Properties p = new Properties();
        p.setProperty("time", Instant.parse("2026-11-04T17:00:00Z").toString());
        BuildProperties build = new BuildProperties(p);

        assertThat(ReleaseNumber.keyOf("730ea7608bf2b6f5945a5df69eaa7d5018eefe0e", build))
                .isEqualTo("730ea7608bf2b6f5945a5df69eaa7d5018eefe0e");
        assertThat(ReleaseNumber.keyOf("  ", build)).isEqualTo("build-2026-11-04T17:00:00Z");
        assertThat(ReleaseNumber.keyOf(null, null)).isEqualTo("local");
        assertThat(ReleaseNumber.keyOf("x".repeat(80), null)).hasSize(ReleaseNumber.LONGEST_KEY);
    }

    @Test
    @DisplayName("il numero ha tre cifre: «v1.8.9» (Luca, 07/11)")
    void theNumberEndsWithAPoint() {
        org.springframework.jdbc.core.JdbcTemplate jdbc = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        org.mockito.Mockito.when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(Integer.class), org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(15);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<BuildProperties> noBuild =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(java.util.List.of(java.util.Map.of("major", 1, "minor", 8, "patch", 9)));
        ReleaseNumber release = new ReleaseNumber(jdbc, "730ea7608bf2b6f5945a5df69eaa7d5018eefe0e", "", noBuild);
        release.register();

        assertThat(release.label()).isEqualTo("v1.8.9");
        assertThat(ReleaseNumber.isMajor("Hybrx 2\n\nVersione: maggiore\n")).isTrue();
        assertThat(ReleaseNumber.isMajor("Nuova pagina\n\nVersione: grande\n")).isFalse();
        assertThat(ReleaseNumber.isBig("Nuova pagina\n\nVersione: grande\nCo-Authored-By: x")).isTrue();
        assertThat(ReleaseNumber.isBig("Una correzione, non grande")).as("solo la riga apposta").isFalse();
        assertThat(ReleaseNumber.isBig(null)).isFalse();
    }
}
