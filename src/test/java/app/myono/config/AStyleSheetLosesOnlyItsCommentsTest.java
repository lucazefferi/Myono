package app.myono.config;

import static app.myono.config.StyleSheetsConfig.withoutComments;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a style sheet loses on its way to the browser: the comments, and nothing that changes a rule. */
class AStyleSheetLosesOnlyItsCommentsTest {

    @Test
    @DisplayName("via i commenti e le righe che lasciano vuote")
    void theCommentsGo() {
        assertThat(withoutComments("/* a */\n.x { color: red; /* b\n c */ }\n\n/* d */\n.y { top: 0 }\n"))
                .isEqualTo("\n.x { color: red;  }\n.y { top: 0 }\n");
        assertThat(withoutComments(".x { top: 0 } /* mai chiuso")).isEqualTo(".x { top: 0 } ");
    }

    @Test
    @DisplayName("il testo fra virgolette e un indirizzo restano com'erano")
    void theTextStays() {
        for (String rule : new String[] {".x::before { content: \"/* no */\"; }", ".x { content: 'l\\'a /* no */'; }",
                ".x { background: url(data:image/svg+xml;a/*b*/c); }", ".x { background: url( \"/a/*b*/.png\" ); }",
                ".w\\\"a { top: 0 }"}) {
            assertThat(withoutComments(rule)).isEqualTo(rule);
        }
    }

    @Test
    @DisplayName("un commento che separa due parole le tiene separate, senza diventare uno spazio")
    void twoWordsStayApart() {
        assertThat(withoutComments(".x { margin: 1px/* a */2px; }")).isEqualTo(".x { margin: 1px/**/2px; }");
        assertThat(withoutComments(".a/* b */.c { top: 0 }")).isEqualTo(".a/**/.c { top: 0 }");
    }
}
