package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La lettura dei {@code CHECK} di {@code EveryStoredEnumFitsItsCheckIT} vede ogni grafia che
 * PostgreSQL scrive (scan, giro 5): una guardia su un'assenza fallisce aperta, quindi il pattern si
 * prova con le forme che promette di vedere. Le definizioni sono quelle riscritte dal catalogo di
 * PostgreSQL 16, copiate da una tabella di prova.
 */
class TheEnumGuardReadsEveryCheckTest {

    @Test
    @DisplayName("varchar, text, un valore solo, OR, un array e due colonne: ogni valore alla sua colonna")
    void everySpelling() {
        assertThat(CheckLists.read("CHECK (((source)::text = ANY ((ARRAY['INSIGHT'::character varying,"
                + " 'CHAT_NOTE'::character varying])::text[])))"))
                .containsEntry("source", Set.of("INSIGHT", "CHAT_NOTE"));
        assertThat(CheckLists.read("CHECK ((a = ANY (ARRAY['x'::text, 'y'::text])))"))
                .containsEntry("a", Set.of("x", "y"));
        assertThat(CheckLists.read("CHECK (((d)::text = 'm'::text))"))
                .containsEntry("d", Set.of("m"));
        assertThat(CheckLists.read("CHECK ((((c)::text = 'p'::text) OR ((c)::text = 'q'::text)))"))
                .containsEntry("c", Set.of("p", "q"));
        assertThat(CheckLists.read("CHECK ((((d)::text = 'm'::text) AND ((e)::text = ANY"
                + " ((ARRAY['n'::character varying, 'o'::character varying])::text[]))))"))
                .containsEntry("d", Set.of("m"))
                .containsEntry("e", Set.of("n", "o"));
        assertThat(CheckLists.read("CHECK (((skip_reason IS NULL) OR ((skip_reason)::text = ANY"
                + " ((ARRAY['UNEXPECTED'::character varying])::text[]))))"))
                .containsOnlyKeys("skip_reason");
        assertThat(CheckLists.read("CHECK ((athlete_types <@ ARRAY['hybrid'::text, 'runner'::text]))"))
                .containsEntry("athlete_types", Set.of("hybrid", "runner"));
    }

    @Test
    @DisplayName("una colonna non si trova dentro un nome più lungo")
    void aNameInsideANameIsNotIt() {
        assertThat(CheckLists.read("CHECK (((athlete_plan)::text = ANY ((ARRAY['A'::character varying])::text[])))"))
                .containsOnlyKeys("athlete_plan");
    }

    @Test
    @DisplayName("il nome di un campo come lo scrive Spring")
    void theSpringName() {
        assertThat(CheckLists.column("sessionKind")).isEqualTo("session_kind");
        assertThat(CheckLists.column("zone2Type")).isEqualTo("zone2type");
        assertThat(CheckLists.column("area")).isEqualTo("area");
    }
}
