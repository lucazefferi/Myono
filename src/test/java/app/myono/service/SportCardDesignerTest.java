package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import app.myono.TestJson;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.SportCardBrief;
import app.myono.dto.SportCardDraft;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.service.SportCardDesigner.Written;

/**
 * A card of a sport the app does not have, written by the model (12/12, Luca: «modello deve capire che disciplina e creare
 * delle schede opportune»): a name of ours goes to that sport, the blocks are told in words, Java checks them and fits the
 * length, and the words pass the health boundary before the athlete reads them.
 */
class SportCardDesignerTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static SportCardBrief brief(int minutes) {
        return new SportCardBrief("MMA", minutes, SportCardBrief.Focus.ANY, SportCardBrief.Level.INTERMEDIATE, "");
    }

    private static Written block(Kind kind, String title, int repeats, Integer seconds, Integer rest) {
        return new Written(kind, title, "Guardia alta, colpi dritti e passi laterali.", repeats, null, seconds, rest);
    }

    /** The model of these tests: it answers the replies in order, and keeps the last user message it was sent. */
    static final class Model implements ChatModel {
        final Deque<String> replies;
        String lastUser = "";
        int calls;

        Model(String... replies) {
            this.replies = new ArrayDeque<>(List.of(replies));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            calls++;
            lastUser = prompt.getInstructions().stream().filter(message -> message.getMessageType() == MessageType.USER)
                    .map(message -> message.getText()).reduce("", (a, b) -> b);
            String reply = replies.size() > 1 ? replies.poll() : replies.peek();
            return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
        }
    }

    private static SportCardDesigner designer(Model model) {
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        return new SportCardDesigner(coach, budget, mock(AthleteLanguage.class), mock(UserService.class),
                mock(AthleteClock.class), mock(AthletePortrait.class), new CoachTopicPolicy(), SecondChecks.off(),
                TestJson.mapper());
    }

    private static final String MMA = "{\"why\":\"Un'ora di tecnica e fiato, al tuo livello.\",\"blocks\":["
            + "{\"kind\":\"WARMUP\",\"title\":\"Mobilità e corda\",\"how\":\"Corda leggera e mobilità di anche e spalle.\","
            + "\"repeats\":1,\"seconds\":600},"
            + "{\"kind\":\"WORK\",\"title\":\"Shadow boxing\",\"how\":\"Combinazioni jab-diretto-gancio, guardia alta.\","
            + "\"repeats\":5,\"seconds\":180,\"recoverySeconds\":60},"
            + "{\"kind\":\"WORK\",\"title\":\"Lotta a terra\",\"how\":\"Passaggi di guardia e sprawl, ritmo costante.\","
            + "\"repeats\":1,\"seconds\":900},"
            + "{\"kind\":\"COOLDOWN\",\"title\":\"Defaticamento\",\"how\":\"Respirazione e allungamento.\","
            + "\"repeats\":1,\"seconds\":420}]}";

    @Test
    @DisplayName("un nome che è un nostro sport va lì: «corsa a ostacoli» è OCR, «calisthenics» la palestra con il suo luogo")
    void aNameOfOursGoesThere() {
        assertThat(SportCardBrief.ours("Corsa a ostacoli")).contains(new SportCardBrief.Ours(SportType.OCR, null));
        assertThat(SportCardBrief.ours("trail running")).contains(new SportCardBrief.Ours(SportType.TRAIL, null));
        assertThat(SportCardBrief.ours("CALISTHENICS")).contains(new SportCardBrief.Ours(SportType.STRENGTH, "calisthenics"));
        assertThat(SportCardBrief.ours("MMA")).isEmpty();
        assertThat(SportCardBrief.ours("Discorsa")).as("parole intere, non pezzi di parole").isEmpty();
    }

    @Test
    @DisplayName("il brief si legge dalla pagina: i minuti fra quelli offerti, il resto con il suo default o rifiutato")
    void theBriefIsRead() {
        SportCardBrief.Read read = SportCardBrief.read("  Calcio  a 5 ", "75", "technique", "", "Solo pallone");
        assertThat(read.brief()).isEqualTo(new SportCardBrief("Calcio a 5", 75, SportCardBrief.Focus.TECHNIQUE,
                SportCardBrief.Level.INTERMEDIATE, "Solo pallone"));
        assertThat(SportCardBrief.read("", "60", null, null, null).errorKey()).isEqualTo("sportCard.error.name");
        assertThat(SportCardBrief.read("Nuoto", "50", null, null, null).errorKey()).isEqualTo("sportCard.error.brief");
        assertThat(SportCardBrief.read("Nuoto", "60", "SPEED", null, null).errorKey()).isEqualTo("sportCard.error.brief");
        assertThat(SportCardBrief.read("x".repeat(80), "60", null, null, null).brief().sportName()).hasSize(40);
    }

    @Test
    @DisplayName("Java rifiuta quello che non va, con le parole per il modello")
    void javaRefuses() {
        assertThat(SportCardDesigner.faults(List.of(), "perché", brief(60))).hasSize(1);
        List<Written> good = List.of(block(Kind.WARMUP, "Riscaldamento", 1, 600, null),
                block(Kind.WORK, "Sacco", 6, 300, 60), block(Kind.COOLDOWN, "Defaticamento", 1, 600, null));
        assertThat(SportCardDesigner.faults(good, "perché", brief(60))).isEmpty();
        assertThat(SportCardDesigner.faults(good, null, brief(60))).contains("\"why\" is missing");
        assertThat(SportCardDesigner.faults(List.of(block(Kind.WARMUP, "A", 1, 600, null),
                block(Kind.COOLDOWN, "B", 1, 600, null), block(Kind.COOLDOWN, "C", 1, 600, null)), "perché", brief(30)))
                .contains("there is no WORK block");
        assertThat(SportCardDesigner.faults(List.of(block(Kind.WARMUP, "x".repeat(61), 1, 600, null),
                block(Kind.WORK, "Sacco", 1, 1200, null), block(Kind.COOLDOWN, "B", 1, 600, null)), "perché", brief(45)))
                .anyMatch(fault -> fault.contains("a title of at most 60"));
        assertThat(SportCardDesigner.faults(good, "perché", brief(120))).as("cinquanta minuti per due ore")
                .anyMatch(fault -> fault.contains("must last about 120"));
    }

    @Test
    @DisplayName("la lunghezza la mette Java: chiesta un'ora, il lavoro continuo si allunga, le riprese restano")
    void javaFitsTheLength() {
        List<Written> written = List.of(block(Kind.WARMUP, "Riscaldamento", 1, 600, null),
                block(Kind.WORK, "Sacco", 5, 180, 60), block(Kind.WORK, "Lotta a terra", 1, 600, null),
                block(Kind.COOLDOWN, "Defaticamento", 1, 300, null));
        assertThat(SportCardDesigner.faults(written, "perché", brief(90))).anyMatch(fault -> fault.contains("about 90"));
        List<Written> fitted = SportCardDesigner.fitted(written, brief(90));
        assertThat(SportCardDesigner.faults(fitted, "perché", brief(90))).isEmpty();
        assertThat(fitted.get(1)).as("le riprese non cambiano").isEqualTo(written.get(1));
        assertThat(fitted.get(2).seconds() % 60).as("minuti interi").isZero();
        assertThat(fitted.get(2).title()).isEqualTo("Lotta a terra");
    }

    @Test
    @DisplayName("la risposta del modello: le parole dei blocchi, un sport nostro detto con «ours», e niente se non è JSON")
    void theAnswerIsRead() {
        SportCardDesigner designer = designer(new Model("{}"));
        SportCardDesigner.Reading read = designer.read("```json\n" + MMA + "\n```");
        assertThat(read.ours()).isNull();
        assertThat(read.why()).startsWith("Un'ora");
        assertThat(read.blocks()).hasSize(4);
        assertThat(read.blocks().get(1)).isEqualTo(new Written(Kind.WORK, "Shadow boxing",
                "Combinazioni jab-diretto-gancio, guardia alta.", 5, null, 180, 60));
        assertThat(designer.read("{\"ours\":\"OCR\"}").ours()).isEqualTo(SportType.OCR);
        assertThat(designer.read("{\"ours\":\"SWIMMING\"}").ours()).as("solo i nostri sei").isNull();
        assertThat(designer.read("non è JSON").blocks()).isEmpty();
    }

    @Test
    @DisplayName("la proposta: il nome lo scrive Java, i blocchi in parole riempiono il passo «Scheda» di «Altro»")
    void theDraftFillsTheStep() {
        Model model = new Model(MMA);
        SportCardDraft draft = designer(model).design(ATHLETE, brief(60));
        assertThat(draft.failed()).isFalse();
        assertThat(draft.name()).isEqualTo("MMA · 60′");
        assertThat(draft.blocks()).hasSize(4);
        assertThat(model.lastUser).contains("the sport, as the athlete wrote it: \"MMA\"").contains("about 60 minutes");
        PlanBlocksForm form = draft.toForm();
        assertThat(form.getSport()).isEqualTo("OTHER");
        assertThat(form.getSportName()).isEqualTo("MMA");
        assertThat(form.getBlocks().get(1).getTitle()).isEqualTo("Shadow boxing");
        assertThat(form.getBlocks().get(1).getHow()).startsWith("Combinazioni");
        assertThat(form.getBlocks().get(1).getSets()).hasSize(5);

        SportCardDraft ours = designer(new Model("{\"ours\":\"TRAIL\"}")).design(ATHLETE,
                new SportCardBrief("Skyrunning", 60, SportCardBrief.Focus.ANY, SportCardBrief.Level.BEGINNER, ""));
        assertThat(ours.ours()).as("il modello riconosce un nostro sport che Java non sa").isEqualTo(SportType.TRAIL);
    }

    @Test
    @DisplayName("un blocco rifiutato si richiede una volta, con il perché e la risposta di prima; poi la pagina lo dice")
    void aRefusedCardIsAskedAgain() {
        String tooShort = "{\"why\":\"Breve.\",\"blocks\":[{\"kind\":\"WORK\",\"title\":\"Sacco\",\"how\":\"Colpi.\","
                + "\"repeats\":3,\"seconds\":60}]}";
        Model fixed = new Model(tooShort, MMA);
        assertThat(designer(fixed).design(ATHLETE, brief(60)).failed()).isFalse();
        assertThat(fixed.calls).isEqualTo(2);
        assertThat(fixed.lastUser).contains("YOUR LAST ANSWER:").contains("write 3 to 10 blocks");

        Model stubborn = new Model(tooShort);
        assertThat(designer(stubborn).design(ATHLETE, brief(60)).errorKey()).isEqualTo("plan.write.error.notUsable");
        assertThat(stubborn.calls).isEqualTo(1 + SportCardDesigner.REPAIRS);
    }

    @Test
    @DisplayName("le parole passano il confine della salute: un integratore si richiede, e se resta non si mostra")
    void theWordsKeepTheHealthBoundary() {
        String supplement = MMA.replace("Respirazione e allungamento.",
                "Prendi 5 g di creatina e un ibuprofene prima di dormire.");
        Model stubborn = new Model(supplement);
        SportCardDraft draft = designer(stubborn).design(ATHLETE, brief(60));
        assertThat(draft.errorKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
        assertThat(stubborn.lastUser).contains(SportCardDesigner.CROSSED);
    }
}
