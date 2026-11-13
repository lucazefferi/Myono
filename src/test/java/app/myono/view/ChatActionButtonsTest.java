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

        assertThat(thread)
                .contains("th:if=\"${hasPendingAction}\"")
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
                .contains("chat.action.confirmYes=Yes")
                .contains("chat.action.confirmNo=No");
        assertThat(italian)
                .contains("chat.action.confirmYes=Sì")
                .contains("chat.action.confirmNo=No");
        assertThat(styles)
                .contains(".chat-action-choices {")
                .contains(".chat-action-choices .btn {");
    }

    /**
     * F6 (DA-FARE §49, 31/10): una proposta che sposta sedute si disegna con le due file e le frecce di «Riorganizza», e si
     * risponde «Applica» / «Lascia com'è»; le altre restano «Sì» / «No». Resa, non letta.
     */
    @Test
    @DisplayName("una proposta che sposta sedute: le due file con le frecce, «Applica» e «Lascia com'è»")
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
        model.put("pendingIsWeek", true);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        String drawn = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(drawn).contains("class=\"adapt-card chat-week\"").contains("adapt-week-plan")
                .contains("Da martedì a lunedì.").contains(">Applica<").contains(">Lascia com&#39;è<")
                .doesNotContain(">Sì<");

        model.put("pendingWeek", null);
        String lighter = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(lighter).as("una settimana alleggerita senza spostamenti: niente frecce, gli stessi due verbi")
                .doesNotContain("chat-week").contains(">Applica<");

        model.put("pendingIsWeek", false);
        String said = TemplatePages.view("fragments/chat-messages :: thread", model);
        assertThat(said).doesNotContain("chat-week").contains(">Sì<").contains(">No<");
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
