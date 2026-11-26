package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.controller.TesterWelcomeController;
import app.myono.model.Role;
import app.myono.repository.AgreementRepository.Accepted;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TesterAgreements;
import app.myono.service.TesterAgreements.Card;
import app.myono.service.TesterAgreements.Seen;

/**
 * Il percorso del test, una card alla volta (07/11, DA-FARE §67b): l'NDA per prima con le sue due spunte (Luca: «L'NDA va per
 * prima»), «1 di 4», «Accetta e continua» su ognuna, le frecce per rileggere quelle accettate, l'ultima con «Accetto le
 * condizioni» e «Accetta ed entra», e riletto dal menu tutte con la data e l'ora. Niente fine del test né offerta (Luca,
 * 07/11), WhatsApp quando non c'è un contatto, l'hashtag, e la firma «Il team di Myono». L'account da taggare è
 * {@code @myono_app} dal 12/11 (Luca: «Fatto account IG myono_app»); fino ad allora era quello con il nome di prima.
 */
class TheTesterMessageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant MORNING = Instant.parse("2026-11-07T09:42:00Z");

    private final TesterAgreements agreements = mock(TesterAgreements.class);

    private TesterWelcomeController controller(String contact, String instagram) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        app.myono.service.AthleteClock clock = mock(app.myono.service.AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(java.time.LocalDate.of(2026, 11, 7));
        app.myono.service.UserService users = mock(app.myono.service.UserService.class);
        return new TesterWelcomeController(agreements, current, clock, users, contact, instagram, "#betatester", "");
    }

    /** Le prime {@code accepted} card accettate stamattina, le altre no. */
    private void acceptedFirst(int accepted) {
        List<Seen> seen = new ArrayList<>();
        for (Card card : Card.values()) {
            seen.add(new Seen(card, card.ordinal() < accepted ? new Accepted(1, MORNING) : null));
        }
        when(agreements.seen(ATHLETE)).thenReturn(seen);
    }

    private String page(TesterWelcomeController controller, String card) {
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.page(card, model)).isEqualTo("user/tester-welcome");
        Map<String, Object> all = new HashMap<>(model);
        all.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TemplatePages.main("user/tester-welcome", all);
    }

    @Test
    @DisplayName("la prima card è l'NDA: «1 di 4», il testo, due spunte e «Accetta e continua», a schermo intero")
    void theNdaComesFirst() {
        acceptedFirst(0);
        TesterWelcomeController controller = controller("", "");
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.page(null, model);
        assertThat(model.getAttribute("fullScreen")).as("niente barre").isEqualTo(true);

        String page = page(controller, null);

        assertThat(page).contains("1 di 4").contains("Accordo di riservatezza").contains("Articolo 2-bis")
                .contains("action=\"/il-test/nda\"").contains("name=\"accetto\"").contains("name=\"approvo\"")
                .contains("articoli 1341 e 1342").contains(">Accetta e continua<");
        // Le caselle in fondo, dopo tutto l'accordo, e la fine del testo segnata per lo script (Luca, 07/11: «forza a scorrere
        // tutto fino in fondo prima di poter spuntare»).
        assertThat(page.indexOf("data-read-to-end")).as("la fine del testo, dopo l'ultimo articolo")
                .isGreaterThan(page.indexOf("Articolo 8")).isLessThan(page.indexOf("name=\"nome\""));
        assertThat(page.indexOf("name=\"nome\"")).as("chi accetta, prima delle caselle").isLessThan(page.indexOf("name=\"accetto\""));
        assertThat(page).contains("name=\"cognome\"").contains("type=\"date\" id=\"tester-nda-birth\" name=\"nascita\"");
        assertThat(page.indexOf("spunta le caselle in fondo per poter continuare")).as("in cima, prima del testo")
                .isPositive().isLessThan(page.indexOf("Articolo 1"));
        assertThat(page).as("le altre card non si vedono durante il percorso").doesNotContain("Ogni giorno, 2 minuti")
                .doesNotContain("Cosa segnalarci");
        assertThat(page).as("nessuna freccia per tornare prima della prima").doesNotContain("href=\"/il-test?card=");
    }

    /**
     * Chi rifirma la versione 2 dell'accordo (09/11, il nome nuovo) ritrova nome, cognome e data di nascita della firma di
     * prima: rilegge, controlla e spunta, invece di riscriverli.
     */
    @Test
    @DisplayName("chi rifirma l'NDA ritrova i dati della firma di prima, e in cima il perché della versione")
    void aResignerFindsTheirDetails() {
        acceptedFirst(0);
        when(agreements.identity(ATHLETE)).thenReturn(java.util.Optional.of(new TesterAgreements.Identity("Davide", "Rossi",
                java.time.LocalDate.of(1991, 2, 3))));

        String page = page(controller("", ""), null);

        assertThat(page).contains("id=\"tester-nda-first\"").contains("value=\"Davide\"").contains("value=\"Rossi\"")
                .contains("value=\"1991-02-03\"");
        assertThat(page.indexOf("Perché questa versione")).as("il perché, in cima all'accordo")
                .isPositive().isLessThan(page.indexOf("Le parti"));
        assertThat(page).contains("piattaforma «Myono» · versione 3");
    }

    @Test
    @DisplayName("la seconda: il benvenuto, la freccia per rileggere l'NDA, e la NDA riletta dice quando è stata accettata")
    void theArrowsReadAgain() {
        acceptedFirst(1);
        TesterWelcomeController controller = controller("", "");

        String daily = page(controller, null);
        assertThat(daily).contains("2 di 4").contains("Benvenuto nel test").contains("Ogni giorno, 2 minuti")
                .contains("Prova almeno una volta").contains("href=\"/il-test?card=nda\"").contains(">Accetta e continua<")
                .doesNotContain("Accordo di riservatezza");

        String nda = page(controller, "nda");
        assertThat(nda).contains("1 di 4").containsPattern("Accettata il 7 \\S+ 2026 alle 10:42")
                .contains("href=\"/il-test?card=daily\"").doesNotContain("action=\"/il-test/nda\"");
        assertThat(page(controller, "share")).as("una card non ancora accettata non si salta").contains("2 di 4");
    }

    @Test
    @DisplayName("«Cosa segnalarci» dice il gruppo WhatsApp; l'ultima ha Instagram con l'hashtag, la firma, e niente fine o offerta")
    void theWordsLucaChose() {
        acceptedFirst(2);
        assertThat(page(controller("", "@myono_app"), null)).contains("Scrivici sul gruppo WhatsApp.");

        acceptedFirst(3);
        String share = page(controller("", "@myono_app"), null);
        assertThat(share).contains("4 di 4").contains("taggando @myono_app con #betatester").contains("Il team di Myono")
                .contains("id=\"tester-accept\"").contains("Accetto le condizioni").contains(">Accetta ed entra<")
                .doesNotContain("Il test dura fino").doesNotContain("offerta riservata").doesNotContain("Luca e Davide");
        assertThat(page(controller("", ""), null)).as("senza l'account la riga di Instagram non c'è")
                .doesNotContain("Instagram taggando");
    }

    @Test
    @DisplayName("senza TESTER_INSTAGRAM l'account da taggare è @myono_app: su Railway la variabile non c'è, quindi è quello che si legge")
    void theAccountWhenNoVariableNamesOne() throws java.io.IOException {
        java.util.Properties committed = new java.util.Properties();
        try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(
                java.nio.file.Path.of("src/main/resources/application.properties"))) {
            committed.load(reader);
        }
        assertThat(committed.getProperty("app.tester.instagram")).isEqualTo("${TESTER_INSTAGRAM:@myono_app}");
    }

    @Test
    @DisplayName("riletto dal menu: una card per volta come nel percorso, ognuna con la data e l'ora, e il ritorno dall'ultima")
    void readAgainFromTheMenu() {
        acceptedFirst(4);
        when(agreements.finishedAt(ATHLETE)).thenReturn(java.util.Optional.of(MORNING));
        when(agreements.identity(ATHLETE)).thenReturn(java.util.Optional.of(new TesterAgreements.Identity("Davide", "Rossi",
                java.time.LocalDate.of(1991, 2, 3))));
        TesterWelcomeController controller = controller("", "@myono_app");
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.page(null, model);
        assertThat(model.getAttribute("fullScreen")).as("con le barre").isEqualTo(false);

        // Luca, 07/11: «Non deve essere una scheda unica lunghissima [...] In totale devono essere 4».
        String nda = page(controller, null);
        assertThat(nda).as("si comincia dall'NDA, sola").contains("1 di 4").contains("Accordo di riservatezza")
                .doesNotContain("Ogni giorno, 2 minuti").doesNotContain("Accetta e continua")
                .contains("Accettato da Davide Rossi, data di nascita 03/02/1991.")
                .contains("href=\"/il-test?card=daily\"").doesNotContain(">Torna a Myono<");
        assertThat(nda.split("Accettata il 7 \\S+ 2026 alle 10:42", -1)).as("la sua data").hasSize(2);
        assertThat(nda).as("ogni card comincia dall'alto ed entra da destra, anche dopo l'invio allo stesso indirizzo")
                .contains("data-starts-at-top").contains("tester-card tester-card-enter");
        assertThat(nda).as("riletta non chiede di spuntare caselle che non ci sono")
                .doesNotContain("spunta le caselle in fondo");

        String last = page(controller, "share");
        assertThat(last).contains("4 di 4").contains("Da sapere").doesNotContain("Accordo di riservatezza")
                .containsPattern("Hai accettato tutto il 7 \\S+ 2026 alle 10:42, versione " + app.myono.service.TesterAgreements.VERSION + "\\.")
                .contains(">Torna a Myono<").contains("href=\"/il-test?card=report\"");
    }

    @Test
    @DisplayName("senza le spunte non si va avanti, con la frase giusta; l'ultima apre l'app")
    void theTicksAreChecked() {
        TesterWelcomeController controller = controller("", "");
        when(agreements.accept(eq(ATHLETE), eq(Card.NDA), anyBoolean(), anyBoolean(), any(), any(), any()))
                .thenReturn(TesterAgreements.Outcome.NEEDS_TICK);
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.accept("nda", "si", null, "Davide", "Rossi", "1991-02-03", refused))
                .isEqualTo("redirect:/il-test#accetto");
        assertThat(refused.getFlashAttributes().get("testerError")).isEqualTo("tester.nda.missing");
        assertThat(refused.getFlashAttributes().get("ndaFirst")).as("torna com'era scritto").isEqualTo("Davide");
        assertThat(refused.getFlashAttributes().get("ndaBirth")).isEqualTo("1991-02-03");

        when(agreements.accept(eq(ATHLETE), eq(Card.NDA), anyBoolean(), anyBoolean(), any(), any(), any()))
                .thenReturn(TesterAgreements.Outcome.NEEDS_IDENTITY);
        RedirectAttributesModelMap who = new RedirectAttributesModelMap();
        controller.accept("nda", "si", "si", "", "Rossi", "non è una data", who);
        assertThat(who.getFlashAttributes().get("testerError")).isEqualTo("tester.nda.identity");

        // Chi non ha sedici anni (07/11, 16 dal 26/11): la sua frase, e torna com'era scritto.
        when(agreements.accept(eq(ATHLETE), eq(Card.NDA), anyBoolean(), anyBoolean(), any(), any(), any()))
                .thenReturn(TesterAgreements.Outcome.TOO_YOUNG);
        RedirectAttributesModelMap minor = new RedirectAttributesModelMap();
        controller.accept("nda", "si", "si", "Davide", "Rossi", "2010-05-01", minor);
        assertThat(minor.getFlashAttributes().get("testerError")).isEqualTo("tester.nda.tooYoung");
        assertThat(minor.getFlashAttributes().get("ndaBirth")).isEqualTo("2010-05-01");

        when(agreements.accept(eq(ATHLETE), eq(Card.SHARE), anyBoolean(), anyBoolean(), any(), any(), any()))
                .thenReturn(TesterAgreements.Outcome.DONE);
        assertThat(controller.accept("share", "si", null, null, null, null, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/dashboard");
        assertThat(controller.accept("altro", "si", "si", null, null, null, new RedirectAttributesModelMap()))
                .as("una card che non c'è").isEqualTo("redirect:/il-test");
    }
}
