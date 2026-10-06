package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni superficie che scrive un consiglio per l'atleta chiede anche il secondo controllo, dopo le
 * regole (§13.10, 25/09). Le altre - una trascrizione, il nome di un esercizio, il riassunto delle
 * parole dell'atleta - restano alle regole: il secondo controllo cerca diete, farmaci e diagnosi
 * scritte dal modello, e lì il testo non è un consiglio suo. Fra queste, dal 02/10, la stima del pasto:
 * il parere sul pasto se n'è andato (Luca, per il costo) e resta la descrizione, che è il pasto
 * dell'atleta detto di nuovo ({@code CoachTopicPolicy.mealToldBack}), e riscritto con la stessa regola
 * ({@code SafeRewrite.mealWithinTheBoundary}, 06/10).
 *
 * <p>Sul sorgente senza commenti, perché la domanda è «la chiamata c'è»: che cosa fa quando c'è lo
 * dicono {@link SecondCheckTest} e le prove della chat.
 */
class EverySurfaceAsksTheSecondCheckTest {

    private static final List<String> ADVICE_SURFACES = List.of(
            "ChatService", "OneShotCoach", "PlanProposalService", "GymPlanWriter", "GymPlanFromCatalog");

    @Test
    @DisplayName("chat, home e coach della palestra, i due piani e l'osservazione notturna")
    void everyAdviceSurface() throws IOException {
        for (String surface : ADVICE_SURFACES) {
            String source = Files.readString(Path.of("src/main/java/app/hybrx/service/" + surface + ".java"),
                            StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
            assertThat(source).as("%s chiede il secondo controllo", surface).contains("secondCheck.");
        }
    }
}
