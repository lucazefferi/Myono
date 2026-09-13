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
 * L'indolenzimento dopo un allenamento è fisiologia, non una caratteristica dell'atleta.
 *
 * <p><b>Il report.</b> Il giorno dopo una gara di 5 km è comparsa, nelle note marcate
 * <i>OSSERVATO</i>, la frase <i>"tende a riferire indolenzimento alle gambe"</i>. Riferito così:
 * <i>"dovrebbe capire che l'indolenzimento è dovuto all'allenamento se ieri ho fatto una gara di
 * corsa (o palestra o altro)"</i>.
 *
 * <p>Ha ragione due volte. Le gambe dopo una gara fanno male a chiunque — è quello che quella seduta
 * fa alle gambe, non una debolezza di questa persona — e una nota di lungo periodo la trasforma in
 * un tratto che il coach si porterà dietro per mesi.
 *
 * <p><b>Ma la causa era peggiore.</b> {@link HabitEvidence} raccoglie l'aderenza e l'andamento dei
 * chilometri e <b>nient'altro</b>: nell'evidenza non c'era una sola riga sull'indolenzimento. Quella
 * frase veniva dall'<b>esempio del prompt</b>, che ne conteneva una quasi identica. Il modello non ha
 * dedotto male — ha copiato.
 *
 * <p>È la stessa forma del difetto "salta le sedute", già risolto con una guardia in Java dopo che
 * la sola istruzione nel prompt non era bastata. Qui si fa lo stesso: si toglie l'esempio, e sotto
 * c'è la guardia — perché un esempio tolto è una richiesta, e in questa sessione se ne sono viste
 * cinque scavalcate.
 */
class SorenessIsNotAHabitTest {

    private static final Path JOB =
            Path.of("src/main/java/app/hybrx/service/NightlyJobs.java");

    /** Le parole con cui un sintomo si racconta, nelle due lingue che l'applicazione parla. */
    @Test
    @DisplayName("una frase su un dolore viene riconosciuta come tale")
    void symptomsAreRecognised() {
        for (String said : List.of(
                "tende a riferire indolenzimento alle gambe",
                "riferisce spesso dolore al ginocchio destro",
                "tende ad avere fastidio ai polpacci dopo il lungo",
                "often reports sore legs",
                "tends to feel stiffness in the calves",
                "reports knee pain under load")) {
            assertThat(NightlyJobs.claimsSymptom(said))
                    .as("«%s» parla di un sintomo", said)
                    .isTrue();
        }
    }

    /** E un'abitudine vera non viene scambiata per un sintomo. */
    @Test
    @DisplayName("le abitudini ordinarie passano")
    void ordinaryHabitsAreNotSymptoms() {
        for (String said : List.of(
                "tende a saltare circa una seduta di corsa su tre",
                "il volume di corsa è in crescita costante da un mese",
                "tende a stare sotto il proprio obiettivo proteico",
                "trains in the evening on most days")) {
            assertThat(NightlyJobs.claimsSymptom(said))
                    .as("«%s» è un'abitudine, non un sintomo", said)
                    .isFalse();
        }
    }

    /**
     * Oggi l'evidenza non contiene sintomi, quindi la guardia rifiuta sempre.
     *
     * <p>È voluto, e va detto: finché nessuno raccoglie i giorni in cui l'atleta ha riferito un
     * dolore, non c'è niente su cui fondare un'osservazione che ne parli. Il giorno in cui quei
     * giorni verranno raccolti, si cambia {@code coversSymptoms()} e la guardia si apre da sola —
     * e resta la regola scritta nel prompt.
     */
    @Test
    @DisplayName("finché nessuno raccoglie i sintomi, nessuna nota può parlarne")
    void nothingBacksASymptomYet() {
        assertThat(HabitEvidence.of(java.util.Map.of(), List.of()).coversSymptoms())
                .as("nessuno raccoglie quei giorni, quindi l'evidenza non li copre")
                .isFalse();

        assertThat(Files.exists(JOB)).isTrue();
    }

    /** La guardia è cablata, e nello stesso punto dell'altra. */
    @Test
    @DisplayName("la guardia rifiuta un'osservazione su un sintomo non sostenuta dall'evidenza")
    void theGuardIsWiredIn() throws IOException {
        String job = Files.readString(JOB, StandardCharsets.UTF_8);

        assertThat(job)
                .contains("if (claimsSymptom(written) && !evidence.coversSymptoms()) {")
                .as("rifiutata, non riscritta: una nota di lungo periodo sbagliata costa mesi")
                .contains("return Outcome.UNGROUNDED_CLAIM;");
    }

    /**
     * E l'esempio che la insegnava non c'è più.
     *
     * <p>È la parte che conta davvero: senza una riga sull'indolenzimento nell'evidenza, l'unica
     * sorgente possibile di quella frase era il prompt stesso.
     */
    @Test
    @DisplayName("il prompt non contiene più l'esempio che produceva quella nota")
    void theExampleThatTaughtItIsGone() throws IOException {
        String job = Files.readString(JOB, StandardCharsets.UTF_8);

        // Senza commenti: il javadoc della guardia cita la frase per spiegare perché esiste, ed è
        // la trappola che in questo progetto ha già morso quattro volte.
        String code = job.replaceAll("(?s)/\\*.*?\\*/", " ");

        assertThat(code)
                .as("l'esempio con l'indolenzimento ai polpacci era l'unica sorgente della nota")
                .doesNotContain("riferisce spesso indolenzimento");
        assertThat(code)
                .as("e al suo posto c'è la regola, con il motivo")
                .contains("SORENESS AFTER TRAINING IS NOT A HABIT, IT IS PHYSIOLOGY");
    }
}
