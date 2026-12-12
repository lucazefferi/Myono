package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La pagina di una scheda è la scheda, e nient'altro.
 *
 * <p><b>Da dove viene.</b> Era stato chiesto il contrario: <i>"le sezioni leggi scheda e fattela
 * scrivere da Myono devono essere per prime ma di default chiuse ma espandibili, poi ci deve essere
 * nome scheda e sotto inserisci esercizi"</i>. Due porte verso il modello in cima, chiuse, e sotto
 * il nome e gli esercizi.
 *
 * <p><b>E tutte e due se ne sono andate</b>, una per volta e per la stessa ragione: non è qui che si
 * chiedono. L'importazione da foto è scesa nella libreria quando ha smesso di modificare la scheda
 * aperta e ha cominciato a crearne una nuova. La scrittura di Myono è diventata il primo passo della
 * creazione guidata: stava in cima a <b>ogni</b> scheda, anche a quella che si apre tre volte a
 * settimana per allenarsi, e chi non ne aveva ancora una doveva prima crearne una vuota per
 * scoprirla.
 *
 * <p>Quello che resta è una regola sola, e questa classe la tiene ferma: qui dentro non c'è nessuna
 * porta verso il modello, e il nome viene prima degli esercizi.
 *
 * <p>Sul file e non su un render, perché lo sbaglio contro cui guarda è una modifica che rimette un
 * blocco dove stava — e i due ordini si disegnano benissimo tutti e due.
 */
class PlanBuilderOrderTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path WIZARD = Path.of("src/main/resources/templates/plan/new.html");

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String builder() throws IOException {
        return withoutComments(Files.readString(BUILDER, StandardCharsets.UTF_8));
    }

    /**
     * <b>I commenti si tolgono prima di cercare</b>, e qui più che altrove: il commento rimasto in
     * cima al costruttore <em>spiega</em> che la carta di Myono se n'è andata, quindi la nomina. Una
     * grep sul file intero troverebbe la spiegazione e direbbe che la carta c'è ancora — è la
     * trappola che questo repository ha già pagato una decina di volte, e morde sempre sulle
     * verifiche di assenza come questa.
     */
    @Test
    @DisplayName("nel costruttore non c'e' nessuna porta verso il modello")
    void noAiDoorsLeftInTheBuilder() throws IOException {
        String markup = builder();

        assertThat(markup)
                .as("ne' la fotocamera")
                .doesNotContain("id=\"magic-fill\"")
                .as("ne' la scrittura di Myono")
                .doesNotContain("id=\"magic-write\"")
                .doesNotContain("magic-write-form")
                .as("e nemmeno le tre domande, che vivono dove la scheda si chiede")
                .doesNotContain("fragments/intake");
    }

    @Test
    @DisplayName("il nome viene prima degli esercizi")
    void theNameComesBeforeTheExercises() throws IOException {
        String markup = builder();

        int name = markup.indexOf("class=\"plan-title-input\"");
        int exercises = markup.indexOf("th:fragment=\"card\"");

        assertThat(name).isGreaterThan(-1);
        assertThat(name).isLessThan(exercises);
    }

    /**
     * <b>E la porta non è sparita, si è spostata.</b> Metà del valore di questa classe è questa:
     * togliere un comando e non rimetterlo da nessuna parte è indistinguibile, in un diff, dal
     * toglierlo e basta — e chi non ha mai avuto una scheda resterebbe di nuovo senza la strada che
     * gli serve.
     */
    @Test
    @DisplayName("la scrittura di Myono e' il primo passo della creazione")
    void theWriterMovedToTheCreationWizard() throws IOException {
        String wizard = withoutComments(Files.readString(WIZARD, StandardCharsets.UTF_8));

        assertThat(wizard)
                .contains("data-plan-create-step=\"1\"")
                .contains("value=\"coach\"")
                .as("con le tre domande, che alla scheda servono prima di scriverla")
                // Dal 30/11 le domande della palestra di «Nuovo piano»; dal 05/12 a schermate, con la carta delle tre domande
                // nell'ultima.
                .contains("~{fragments/gym-brief :: goal}").contains("~{fragments/intake :: card}");
        assertThat(Files.readString(Path.of("src/main/resources/templates/training/plan-new.html"), StandardCharsets.UTF_8))
                .as("«Nuovo piano» has the card on a step of its own since 12/12")
                .contains("~{fragments/intake :: card}");
    }
}
