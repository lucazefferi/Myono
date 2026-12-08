package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChatActionButtonsTest {

    private static final Path THREAD =
            Path.of("src/main/resources/templates/fragments/chat-messages.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/ChatController.java");
    private static final Path STYLES =
            Path.of("src/main/resources/static/css/app.css");
    private static final Path ENGLISH =
            Path.of("src/main/resources/messages.properties");
    private static final Path ITALIAN =
            Path.of("src/main/resources/messages_it.properties");

    /**
     * <b>Riscritta il 26/09 (taglio 7, D5).</b> I bottoni mandavano la parola tradotta come
     * {@code message}, e una parola su una proposta scaduta arrivava al modello come una domanda; ora
     * mandano una decisione chiusa ({@code decision=yes|no}) e la parola resta quello che mostrano.
     * Il comportamento a runtime è in {@code OneTapOneQuestionTest} e
     * {@code app.myono.service.AStaleYesNeverReachesTheModelTest}.
     */
    @Test
    @DisplayName("a live proposal renders two translated buttons that send a closed decision")
    void pendingActionHasUnambiguousYesAndNoButtons() throws IOException {
        String thread = Files.readString(THREAD, StandardCharsets.UTF_8);

        // Dal 16/11 i bottoni sono un frammento solo, «choices»: sotto la carta nel fumetto, o sotto il filo.
        assertThat(thread)
                .contains("th:fragment=\"choices\"")
                .contains("th:if=\"${hasPendingAction == true and (pendingCard == null or !pendingCard.inBubble())}\"")
                .contains("class=\"chat-action-choices\"")
                .contains("th:hx-post=\"@{/chat/messages}\"")
                .contains("name=\"conversationId\"")
                .contains("name=\"decision\" value=\"yes\"")
                .contains("name=\"decision\" value=\"no\"")
                .contains("#{chat.action.confirmYes}")
                .contains("#{chat.action.confirmNo}");
    }

    @Test
    @DisplayName("buttons appear only while this athlete conversation has a live proposal, and it was the coach's last word")
    void controllerUsesTheBoundPendingAction() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);
        assertThat(controller)
                .containsPattern("boolean answerable = live\\.isPresent\\(\\)\\s*"
                        + "&& actionTurns\\.answerable\\(userId, conversationId, live\\.get\\(\\)\\);")
                .contains("model.addAttribute(\"hasPendingAction\", answerable)")
                .contains("actionTurns.current(userId, conversationId)");
    }

    @Test
    @DisplayName("the choices are translated and displayed as compact theme buttons")
    void choicesAreTranslatedAndStyled() throws IOException {
        String english = Files.readString(ENGLISH, StandardCharsets.UTF_8);
        String italian = Files.readString(ITALIAN, StandardCharsets.UTF_8);
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);

        assertThat(english)
                .contains("chat.action.confirmYes=Confirm")
                .contains("chat.action.confirmNo=Cancel");
        assertThat(italian)
                .contains("chat.action.confirmYes=Confermo")
                .contains("chat.action.confirmNo=Annulla");
        assertThat(styles)
                .contains(".chat-action-choices {")
                .contains(".chat-action-choices .btn {");
    }

    /**
     * F6 (DA-FARE §49, 31/10): una proposta che sposta sedute si disegna con le due file e le frecce di «Riorganizza». Dal
     * 08/12 si risponde «Confermo» / «Annulla» come ogni altra proposta (Luca: «I bottoni sempre uguale»); fino ad allora
     * «Applica» / «Lascia com'è». Resa, non letta.
     */
    @Test
    @DisplayName("una proposta che sposta sedute: le due file con le frecce, «Confermo» e «Annulla» come le altre")
    void aProposalThatMovesIsDrawn() {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("messages", java.util.List.of());
        model.put("chatDays", java.util.List.of());
        model.put("hasPendingAction", true);
        model.put("pendingAsksARating", false);
        model.put("pendingOffersTwoWays", false);
        model.put("pendingOffersAWorkoutChoice", false);
        model.put("conversationId", java.util.UUID.randomUUID());
        model.put("pendingWeek", movedToMonday());
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        String drawn = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(drawn).contains("class=\"card adapt-card chat-week\"").contains("adapt-week-plan")
                .contains("Da martedì a lunedì.").contains(">Confermo<").contains(">Annulla<")
                .doesNotContain(">Applica<").doesNotContain(">Lascia com&#39;è<");

        model.put("pendingWeek", null);
        String lighter = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(lighter).as("una settimana alleggerita senza spostamenti: niente frecce, gli stessi due verbi")
                .doesNotContain("chat-week").contains(">Confermo<");
        String said = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(said).doesNotContain("chat-week").contains(">Confermo<").contains(">Annulla<");
    }

    /**
     * La carta della proposta (16/11, la vetrina): nel fumetto del coach che la porta, al posto del primo paragrafo; sotto il
     * resto della prosa di Java, «Confermi?», i bottoni - una volta sola, dentro al fumetto - e il collegamento alla sezione.
     */
    @Test
    @DisplayName("una proposta con la carta: le righe nel fumetto, la domanda, i bottoni una volta sola e il collegamento")
    void aProposalIsACardInItsBubble() {
        app.myono.dto.ChatMessageView said = new app.myono.dto.ChatMessageView(true,
                "<p>Per il dolore (femorale, lato sinistro) cambio così: Ripetute di oggi a 7,5 km.</p>",
                java.time.Instant.now(), java.util.List.of(), null, null, null, null);
        app.myono.dto.ProposalCard card = new app.myono.dto.ProposalCard("Per il dolore cambio così:", java.util.List.of(
                new app.myono.dto.ProposalCard.Row("sport-running", "Ripetute", "lunedì · ritmo facile", "9,5 km", "7,5 km",
                        null),
                new app.myono.dto.ProposalCard.Row("sport-strength", "Palestra", "martedì e sabato", null, null,
                        "più leggera")),
                null, app.myono.model.AppSection.SCHEDULED, "Apri il calendario", "",
                "<p>Il nuoto di giovedì resta com'è.</p>", true);
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("messages", java.util.List.of(said));
        model.put("chatDays", app.myono.dto.ChatDay.group(java.util.List.of(said), java.time.ZoneId.of("Europe/Rome")));
        model.put("hasPendingAction", true);
        model.put("pendingAsksARating", false);
        model.put("pendingOffersTwoWays", false);
        model.put("pendingOffersAWorkoutChoice", false);
        model.put("conversationId", java.util.UUID.randomUUID());
        model.put("pendingCard", card);
        model.put("pendingCardMessage", said);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        String drawn = TemplatePages.view("fragments/chat-messages :: thread", model);

        assertThat(drawn).contains("bubble-proposal").contains("Per il dolore cambio così:")
                .contains(">9,5 km<").contains(">7,5 km<").contains(">lunedì · ritmo facile<").contains(">più leggera<")
                .contains("Il nuoto di giovedì resta com'è.").contains(">Confermi?<").contains("href=\"/planned\"")
                .contains(">Apri il calendario<")
                .as("il paragrafo che la carta disegna non si ripete").doesNotContain("(femorale, lato sinistro)");
        assertThat(drawn.split("class=\"chat-action-choices", -1)).as("i bottoni una volta sola").hasSize(2);
        assertThat(drawn.indexOf("proposal-ask")).isLessThan(drawn.indexOf("chat-action-choices"));
        assertThat(drawn.indexOf("chat-action-choices")).isLessThan(drawn.indexOf("proposal-link"));
    }

    /**
     * Una cosa fatta in chat (08/12, mock approvato): la carta al passato al posto del «Fatto: ho applicato la modifica.», il
     * solo «Annulla» pieno nell'accento che manda l'id del messaggio, e il collegamento; annullata, la carta spenta con l'ora,
     * senza bottone e senza collegamento.
     */
    @Test
    @DisplayName("una cosa fatta: la carta al passato, il solo «Annulla» con l'id del messaggio; annullata, spenta con l'ora")
    void aDoneChangeHasItsUndo() {
        java.util.UUID id = java.util.UUID.randomUUID();
        app.myono.dto.ProposalCard card = new app.myono.dto.ProposalCard("Fatto, ho spostato:", java.util.List.of(
                new app.myono.dto.ProposalCard.Row("sport-running", "Corsa lenta", "gio · ritmo facile", "mer", "gio", null)),
                null, app.myono.model.AppSection.SCHEDULED, "Apri il calendario", "", "", false);
        app.myono.dto.ChatMessageView done = new app.myono.dto.ChatMessageView(true, "<p>Fatto: ho applicato la modifica.</p>",
                java.time.Instant.now(), java.util.List.of(app.myono.model.AppSection.THIS_WEEK), null, null, null, null, null,
                null, id, card, true, null);

        String drawn = threadOf(done);

        assertThat(drawn).contains(">Fatto, ho spostato:<").contains(">Corsa lenta<").contains("href=\"/planned\"")
                .containsPattern("class=\"chat-action-choices undo-choice\"[^>]*hx-post=\"/chat/undo\"")
                .contains("name=\"message\" value=\"" + id + "\"")
                .containsPattern("class=\"btn btn-primary btn-small\">Annulla<")
                .as("il testo che la carta dice non si ripete").doesNotContain("ho applicato la modifica")
                .doesNotContain(">Confermo<").doesNotContain("proposal-undone");

        app.myono.dto.ChatMessageView undone = new app.myono.dto.ChatMessageView(true, done.content(), done.createdAt(),
                done.links(), null, null, null, null, null, null, id, card, false,
                java.time.Instant.parse("2026-12-08T17:42:00Z"));
        String after = threadOf(undone);

        assertThat(after).contains("proposal-done proposal-undone").contains(">Annullato alle 18:42<")
                .doesNotContain("/chat/undo").doesNotContain("href=\"/planned\"");
    }

    private static String threadOf(app.myono.dto.ChatMessageView message) {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("messages", java.util.List.of(message));
        model.put("chatDays", app.myono.dto.ChatDay.group(java.util.List.of(message), java.time.ZoneId.of("Europe/Rome")));
        model.put("hasPendingAction", false);
        model.put("pendingAsksARating", false);
        model.put("pendingOffersTwoWays", false);
        model.put("pendingOffersAWorkoutChoice", false);
        model.put("conversationId", java.util.UUID.randomUUID());
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.view("fragments/chat-messages :: thread", model);
    }

    /**
     * La settimana con le linee dentro alla carta della proposta, senza la faccia di una carta (revisione del 16/11): con
     * {@code card} aveva metallo, ombra e otto punti in più per lato accanto alle righe a filo.
     */
    @Test
    @DisplayName("la settimana della proposta sta dentro alla carta, senza la faccia di una carta")
    void theWeekIsPartOfTheCard() {
        app.myono.dto.ProposalCard card = new app.myono.dto.ProposalCard("Riorganizzo così:", java.util.List.of(
                new app.myono.dto.ProposalCard.Row("sport-running", "Ripetute", "martedì → lunedì", null, null, "spostata")),
                movedToMonday(), app.myono.model.AppSection.REPLAN, "Apri «Riorganizza la settimana»", "", "", false);
        app.myono.dto.ChatMessageView said = new app.myono.dto.ChatMessageView(true, "<p>Riorganizzo la settimana.</p>",
                java.time.Instant.now(), java.util.List.of(), null, null, null, null);
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("messages", java.util.List.of(said));
        model.put("chatDays", app.myono.dto.ChatDay.group(java.util.List.of(said), java.time.ZoneId.of("Europe/Rome")));
        model.put("hasPendingAction", true);
        model.put("pendingAsksARating", false);
        model.put("pendingOffersTwoWays", false);
        model.put("pendingOffersAWorkoutChoice", false);
        model.put("conversationId", java.util.UUID.randomUUID());
        model.put("pendingCard", card.around("", "", true));
        model.put("pendingCardMessage", said);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        String drawn = TemplatePages.view("fragments/chat-messages :: thread", model);

        String inside = drawn.substring(drawn.indexOf("class=\"proposal-card\""));
        assertThat(inside).contains("class=\"adapt-card proposal-week\"").contains("adapt-week-plan");
        assertThat(drawn).doesNotContain("class=\"card adapt-card");
        assertThat(inside.indexOf("proposal-week")).as("dentro alla carta, dopo le righe")
                .isGreaterThan(inside.indexOf("proposal-rows"));
    }

    /**
     * «Com'è adesso?» su un dolore aperto (16/11, mock): la carta con la zona, «Rispetto all'ultima volta:» e tre decisioni
     * chiuse colorate, Migliorato, Peggiorato e Passato - nessun «Sì», nessuna parola al modello.
     */
    @Test
    @DisplayName("«com'è adesso?»: la zona nella carta e tre bottoni colorati che mandano una decisione chiusa")
    void aPainCheckHasThreeColouredDecisions() {
        app.myono.dto.ChatMessageView said = new app.myono.dto.ChatMessageView(true,
                "<p>Femorale, lato sinistro: com&#39;è adesso rispetto all&#39;ultima volta?</p>",
                java.time.Instant.now(), java.util.List.of(), null, null, null, null);
        app.myono.dto.ProposalCard card = new app.myono.dto.ProposalCard("Com'è adesso?", java.util.List.of(
                new app.myono.dto.ProposalCard.Row("pulse", "Femorale, lato sinistro", "dolore · 6 su 10 · dal 12/11", null,
                        null, null)),
                null, app.myono.model.AppSection.PAINS, "Apri «Dolori e infortuni»", "", "", true);
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("messages", java.util.List.of(said));
        model.put("chatDays", app.myono.dto.ChatDay.group(java.util.List.of(said), java.time.ZoneId.of("Europe/Rome")));
        model.put("hasPendingAction", true);
        model.put("pendingAsksARating", false);
        model.put("pendingOffersTwoWays", false);
        model.put("pendingOffersAWorkoutChoice", false);
        model.put("pendingChecksAPain", true);
        model.put("conversationId", java.util.UUID.randomUUID());
        model.put("pendingCard", card);
        model.put("pendingCardMessage", said);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        String drawn = TemplatePages.view("fragments/chat-messages :: thread", model);

        assertThat(drawn).contains(">Femorale, lato sinistro<").contains(">dolore · 6 su 10 · dal 12/11<")
                .contains(">Rispetto all&#39;ultima volta:<")
                .containsPattern("value=\"better\"[^>]*pain-check-better[^>]*>Migliorato<")
                .containsPattern("value=\"worse\"[^>]*pain-check-worse[^>]*>Peggiorato<")
                .containsPattern("value=\"gone\"[^>]*pain-check-gone[^>]*>Passato<")
                .contains("href=\"/storico/infortuni\"").doesNotContain(">Confermo<").doesNotContain(">Confermi?<");
    }

    /**
     * Le ripetute da martedì a lunedì, la palestra ferma il mercoledì. Stava in {@code TheLifestylePageRendersTest} fino al
     * 13/11, quando la pagina degli orari se n'è andata: la proposta della chat la disegna con lo stesso frammento.
     */
    static app.myono.dto.AdaptedWeek movedToMonday() {
        java.time.LocalDate monday = java.time.LocalDate.of(2026, 11, 2);
        var quality = new app.myono.dto.AdaptedWeek.Item(app.myono.model.SportType.RUNNING, new java.math.BigDecimal("8"),
                50, "c0", false, false);
        var gym = new app.myono.dto.AdaptedWeek.Item(app.myono.model.SportType.STRENGTH, null, 60, null, false, false);
        java.util.List<app.myono.dto.AdaptedWeek.Day> plan = new java.util.ArrayList<>();
        java.util.List<app.myono.dto.AdaptedWeek.Day> adapted = new java.util.ArrayList<>();
        for (int col = 0; col < 7; col++) {
            java.time.LocalDate date = monday.plusDays(col);
            plan.add(new app.myono.dto.AdaptedWeek.Day(col, date, col == 1 ? java.util.List.of(quality)
                    : col == 2 ? java.util.List.of(gym) : java.util.List.of(), col == 1 ? "c0" : null, col == 1 ? "0" : ""));
            adapted.add(new app.myono.dto.AdaptedWeek.Day(col, date, col == 0 ? java.util.List.of(quality)
                    : col == 2 ? java.util.List.of(gym) : java.util.List.of(), col == 0 ? "c0" : null, col <= 1 ? "0" : ""));
        }
        return new app.myono.dto.AdaptedWeek(monday, plan, adapted, java.util.List.of(new app.myono.dto.AdaptedWeek.Change(0,
                app.myono.dto.AdaptedWeek.Op.MOVE, 1, 0, "c0", "Le ripetute · 8 km",
                "Da martedì a lunedì. Martedì non ti alleni.")), "abc123");
    }
}
