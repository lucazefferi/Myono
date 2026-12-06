package app.myono.view;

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

import app.myono.dto.ChatReply;
import app.myono.model.BodyArea;
import app.myono.service.PainFollowUp;

/**
 * «Come va?» sulla home (lotto 3, 06/10), come nel mock approvato da Luca: le stesse pillole della chat, e il numero va
 * a {@code /chat/pain}; dal 15/10 resta sulla home, un dolore dopo l'altro, e la chat arriva alla fine
 * ({@code PainsOneAfterTheOtherTest}). Zona, lato e numero li controlla il server. Dal
 * 14/10 la carta sta in «Oggi» al posto di «Myono dice», finché il numero non è detto, e il nome della zona da solo è
 * nell'accento (Luca: «scrivi solo il nome polpaccio, ginocchio e non tutta la frase lo scrivi in colore accento»).
 */
class HowIsItGoingOnTheHomeTest {

    private static final PainFollowUp.Ask KNEE = new PainFollowUp.Ask(BodyArea.KNEE, BodyArea.Side.RIGHT, "Ginocchio",
            "Ginocchio, lato destro", "Sabato 03/10", 5, false, "martedì 29/09");

    @Test
    @DisplayName("la carta: in «Oggi» al posto di «Myono dice», la zona nell'accento, l'ultimo numero segnato, verso /chat/pain")
    void theCardAsks() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(KNEE));

        String page = home.render(Map.of());
        String card = TemplatePages.element(page, "<section class=\"home-pain-ask\"");

        assertThat(card).as("solo il nome della zona nell'accento, il resto della frase no")
                .contains("<span class=\"home-pain-ask-zone\">Ginocchio</span>, lato destro: come va?")
                .contains("Sabato 03/10 era 5 su 10. Tocca il numero di adesso: alla fine dei dolori di oggi il coach ti risponde in chat.");
        assertThat(card)
                .contains("action=\"/chat/pain\"").contains("hx-post=\"/chat/pain\"")
                .contains("hx-target=\"closest .home-pain-ask\"").contains("name=\"area\" value=\"KNEE\"")
                .contains("name=\"side\" value=\"RIGHT\"");
        assertThat(card.split("name=\"decision\"", -1)).as("1-10 e «È passato»").hasSize(12);
        assertThat(card).as("il 5 di sabato, segnato sulla barra (06/10)").containsPattern("value=\"5\"[^>]*aria-current=\"true\"");
        assertThat(page.indexOf("home-pain-ask")).as("in «Oggi», prima di «Inizia un allenamento»")
                .isGreaterThan(page.indexOf("id=\"sezione-oggi\"")).isLessThan(page.indexOf("id=\"sezione-programma\""));
        // Nella carta di «Oggi»: le altre carte della home hanno il loro «Myono dice», e restano.
        String today = TemplatePages.element(page, "<section class=\"card home-section\" id=\"sezione-oggi\"");
        assertThat(today).as("al posto di «Myono dice» (o della sua frase fissa), che non si chiede nemmeno")
                .contains("home-pain-ask").doesNotContain("readiness-note").doesNotContain("box-comment");

        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.empty());
        String without = home.render(Map.of());
        assertThat(without).doesNotContain("home-pain-ask");
        assertThat(TemplatePages.element(without, "<section class=\"card home-section\" id=\"sezione-oggi\""))
                .as("detto il numero, torna il commento").contains("readiness-note");
    }

    @Test
    @DisplayName("al settimo giorno la carta offre «Segnalo fra gli infortuni», che va in chat; prima no")
    void theSeventhDay() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(new PainFollowUp.Ask(BodyArea.KNEE,
                BodyArea.Side.RIGHT, "Ginocchio", "Ginocchio, lato destro", "Sabato 03/10", 5, true, "martedì 29/09")));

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
    @DisplayName("i DOMS sulla home: una riga di «Myono propone», in «Oggi» con il posto del mattino, che va in chat")
    void theDomsLine() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.domsLine(any(), any(), any(), any()))
                .thenReturn(Optional.of("Nel check-up di martedì 06/10 hai segnato DOMS 4 su 5 (gambe)."));

        String page = home.render(Map.of());
        // F5 (31/10): le proposte in una carta sola, il mattino dentro come prima proposta e le altre in righe.
        String card = TemplatePages.element(page, "<section class=\"card proposals\"");
        assertThat(card).contains("id=\"mattino\"").contains(">Myono propone<").contains(">Le altre<")
                .contains("action=\"/chat/doms\"").contains(">DOMS: più leggere<")
                .contains("aria-label=\"Nel check-up di martedì 06/10 hai segnato DOMS 4 su 5 (gambe).\"");
        assertThat(page.indexOf("class=\"card proposals\"")).isLessThan(page.indexOf("id=\"sezione-programma\""));
        assertThat(page).as("il posto del mattino una volta sola").containsOnlyOnce("id=\"mattino\"");

        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.domsFromHome(any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        assertThat(chat.post("/chat/doms").redirect()).isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).domsFromHome(any());
    }

    @Test
    @DisplayName("le sedute aggiunte dopo un dolore: una riga di «Myono propone» verso /chat/pain/added; una zona"
            + " scritta a mano non arriva al servizio")
    void theAddedLine() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.addedFor(any(), any(), any(), any())).thenReturn(Optional.of(new PainFollowUp.Added(
                BodyArea.KNEE, BodyArea.Side.RIGHT, "Ginocchio, lato destro, 5 su 10: da quando l'hai segnato hai"
                        + " aggiunto una seduta che carica la zona. Con questo dolore si fa più leggera.")));

        String page = home.render(Map.of());
        String card = TemplatePages.element(page, "<section class=\"card proposals\"");
        assertThat(card).contains("hai aggiunto una seduta che carica la zona").contains("action=\"/chat/pain/added\"")
                .contains("name=\"area\" value=\"KNEE\"").contains("name=\"side\" value=\"RIGHT\"")
                .contains(">Dolore: più leggere<");
        assertThat(page.indexOf("class=\"card proposals\"")).isLessThan(page.indexOf("id=\"sezione-programma\""));
        when(home.painFollowUp.addedFor(any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(home.render(Map.of())).as("senza righe il mattino è la carta da solo").doesNotContain("card proposals")
                .containsOnlyOnce("id=\"mattino\"");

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
