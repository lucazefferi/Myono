package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.BodyArea;
import app.hybrx.service.PainFollowUp;

/**
 * «Come va?» sulla home (lotto 3, 06/10), come nel mock approvato da Luca: le stesse pillole della chat, e il numero va
 * a {@code /chat/pain}, che lo scrive nella conversazione e ci porta. Zona, lato e numero li controlla il server. Dal
 * 14/10 la carta sta in «Oggi» al posto di «Hybrx dice», finché il numero non è detto, con la zona in un riquadro suo
 * sopra alla scala (Luca: «evidenzia maggiormente a quale distretto corporeo si riferisce ogni scala di selezione»).
 */
class HowIsItGoingOnTheHomeTest {

    private static final PainFollowUp.Ask KNEE = new PainFollowUp.Ask(BodyArea.KNEE, BodyArea.Side.RIGHT,
            "Ginocchio, lato destro", "Sabato 03/10", 5, false, "martedì 29/09");

    @Test
    @DisplayName("la carta: in «Oggi» al posto di «Hybrx dice», la zona sopra alla scala, l'ultimo numero segnato, verso /chat/pain")
    void theCardAsks() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(KNEE));

        String page = home.render(Map.of());
        String card = TemplatePages.element(page, "<section class=\"home-pain-ask\"");

        assertThat(card).contains("Come va oggi?")
                .contains("Tocca il numero di adesso: la risposta va in chat. Finché non rispondi, questa carta resta qui.");
        String zone = TemplatePages.element(card, "<div class=\"home-pain-zone\"");
        assertThat(zone).as("la zona, in un riquadro suo sopra alla scala").contains("Ginocchio, lato destro")
                .contains("Sabato 03/10 era 5 su 10");
        assertThat(card.indexOf("home-pain-zone")).isLessThan(card.indexOf("pain-bar"));
        assertThat(card)
                .contains("action=\"/chat/pain\"").contains("name=\"area\" value=\"KNEE\"")
                .contains("name=\"side\" value=\"RIGHT\"");
        assertThat(card.split("name=\"decision\"", -1)).as("1-10 e «È passato»").hasSize(12);
        assertThat(card).as("il 5 di sabato, segnato sulla barra (06/10)").containsPattern("value=\"5\"[^>]*aria-current=\"true\"");
        assertThat(page.indexOf("home-pain-ask")).as("in «Oggi», prima di «Inizia un allenamento»")
                .isGreaterThan(page.indexOf("id=\"sezione-oggi\"")).isLessThan(page.indexOf("home-start-workout"));
        // Nella carta di «Oggi»: le altre carte della home hanno il loro «Hybrx dice», e restano.
        String today = TemplatePages.element(page, "<section class=\"card home-section\" id=\"sezione-oggi\"");
        assertThat(today).as("al posto di «Hybrx dice» (o della sua frase fissa), che non si chiede nemmeno")
                .contains("home-pain-ask").doesNotContain("readiness-note").doesNotContain("box-comment");

        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.empty());
        String without = home.render(Map.of());
        assertThat(without).doesNotContain("home-pain-ask");
        assertThat(TemplatePages.element(without, "<section class=\"card home-section\" id=\"sezione-oggi\""))
                .as("detto il numero, torna il commento").contains("readiness-note");
    }

    @Test
    @DisplayName("il tocco va in chat; una zona, un lato o un numero scritti a mano non arrivano al servizio")
    void theTapGoesToTheChat() {
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.painFromHome(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(ChatReply.answered(UUID.randomUUID()));

        BodyPages.Answer answer = chat.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "6");
        assertThat(answer.redirect()).isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).painFromHome(any(), org.mockito.ArgumentMatchers.eq(BodyArea.KNEE),
                org.mockito.ArgumentMatchers.eq(BodyArea.Side.RIGHT), org.mockito.ArgumentMatchers.eq(6));

        CoachPages.Chat other = new CoachPages.Chat();
        assertThat(other.post("/chat/pain", "area", "SPLEEN", "side", "RIGHT", "decision", "6").redirect())
                .isEqualTo("/");
        assertThat(other.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "11").redirect())
                .isEqualTo("/");
        assertThat(other.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "yes").redirect())
                .isEqualTo("/");
        verify(other.chat, never()).painFromHome(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("al settimo giorno la carta offre «Segnalo fra gli infortuni», che va in chat; prima no")
    void theSeventhDay() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(new PainFollowUp.Ask(BodyArea.KNEE,
                BodyArea.Side.RIGHT, "Ginocchio, lato destro", "Sabato 03/10", 5, true, "martedì 29/09")));

        String card = TemplatePages.element(home.render(Map.of()), "<section class=\"home-pain-ask\"");
        assertThat(card).contains("Fa male da martedì 29/09. Se non passa, segnalo fra i tuoi infortuni")
                .contains("action=\"/chat/pain/injury\"").contains(">Segnalo fra gli infortuni<");

        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(KNEE));
        assertThat(home.render(Map.of())).doesNotContain("/chat/pain/injury");

        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.injuryFromHome(any(), any(), any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        assertThat(chat.post("/chat/pain/injury", "area", "KNEE", "side", "RIGHT").redirect())
                .isEqualTo("/chat#chat-ultimo");
        assertThat(chat.post("/chat/pain/injury", "area", "SPLEEN", "side", "RIGHT").redirect()).isEqualTo("/");
        verify(chat.chat).injuryFromHome(any(), org.mockito.ArgumentMatchers.eq(BodyArea.KNEE),
                org.mockito.ArgumentMatchers.eq(BodyArea.Side.RIGHT));
    }

    @Test
    @DisplayName("i DOMS sulla home: la riga sopra «In programma» con «Proponimelo in chat», che va in chat")
    void theDomsLine() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.domsLine(any(), any(), any()))
                .thenReturn(Optional.of("Nel check-up di martedì 06/10 hai segnato DOMS 4 su 5 (gambe)."));

        String page = home.render(Map.of());
        String line = TemplatePages.element(page, "<div class=\"alert alert-notice home-pain home-doms\"");
        assertThat(line).contains("hai segnato DOMS 4 su 5 (gambe).").contains("action=\"/chat/doms\"")
                .contains(">Proponimelo in chat<");
        assertThat(page.indexOf("home-doms")).isLessThan(page.indexOf(">In programma</h2>"));

        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.domsFromHome(any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        assertThat(chat.post("/chat/doms").redirect()).isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).domsFromHome(any());
    }

    @Test
    @DisplayName("le sedute aggiunte dopo un dolore: la riga sopra «In programma», con «Proponimelo in chat» verso"
            + " /chat/pain/added; una zona scritta a mano non arriva al servizio")
    void theAddedLine() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.addedFor(any(), any(), any(), any())).thenReturn(Optional.of(new PainFollowUp.Added(
                BodyArea.KNEE, BodyArea.Side.RIGHT, "Ginocchio, lato destro, 5 su 10: da quando l'hai segnato hai"
                        + " aggiunto una seduta che carica la zona. Con questo dolore si fa più leggera.")));

        String page = home.render(Map.of());
        String line = TemplatePages.element(page, "<div class=\"alert alert-notice home-pain home-pain-added\"");
        assertThat(line).contains("hai aggiunto una seduta che carica la zona").contains("action=\"/chat/pain/added\"")
                .contains("name=\"area\" value=\"KNEE\"").contains("name=\"side\" value=\"RIGHT\"")
                .contains(">Proponimelo in chat<");
        assertThat(page.indexOf("home-pain-added")).isLessThan(page.indexOf(">In programma</h2>"));
        when(home.painFollowUp.addedFor(any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(home.render(Map.of())).doesNotContain("home-pain-added");

        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.addedSessionsFromHome(any(), any(), any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        assertThat(chat.post("/chat/pain/added", "area", "KNEE", "side", "RIGHT").redirect())
                .isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).addedSessionsFromHome(any(), org.mockito.ArgumentMatchers.eq(BodyArea.KNEE),
                org.mockito.ArgumentMatchers.eq(BodyArea.Side.RIGHT));
        CoachPages.Chat other = new CoachPages.Chat();
        assertThat(other.post("/chat/pain/added", "area", "SPLEEN", "side", "RIGHT").redirect()).isEqualTo("/");
        verify(other.chat, never()).addedSessionsFromHome(any(), any(), any());
    }
}
