package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.dto.UploadedImage;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;

/**
 * «Fotografa una scheda» per gli sport a blocchi (09/10, Luca: <i>«se scelgo qualsiasi altro sport devo avere solo due
 * opzioni abilitate, la scrivo io, e fotografa una scheda»</i>).
 *
 * <p>Due cose, come per la palestra ({@code ScheduleVisionServiceTest}): la foto passa dagli stessi tetti con la sua
 * etichetta nel registro, e la risposta e' da non credere - quello che arriva alla pagina e' scritto come lo scriverebbe
 * l'atleta, dentro le misure che il salvataggio accetta.
 */
class APhotoOfBlocksFillsThePageTest {

    private final UUID athlete = UUID.randomUUID();
    private AiBudgetGuard budget;
    private ScheduleVisionService service;

    @BeforeEach
    void setUp() {
        CoachClient coach = mock(CoachClient.class);
        budget = mock(AiBudgetGuard.class);
        service = new ScheduleVisionService(coach, budget, mock(AiMetrics.class), new ObjectMapper(),
                new CoachTopicPolicy());
        when(coach.withoutTools()).thenReturn(Optional.of(mock(ChatClient.class)));
    }

    private static UploadedImage jpeg() {
        return new UploadedImage("image/jpeg", new byte[10]);
    }

    @Test
    @DisplayName("una foto di blocchi passa dalla stessa riserva delle foto, con la sua etichetta")
    void theSameAllowanceAndItsOwnLabel() {
        when(budget.photoAllowance(athlete)).thenReturn(null);
        when(budget.tryAcquireCallSlot(athlete)).thenReturn(true);
        when(budget.reservePhoto(eq(athlete), any()))
                .thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.SYSTEM_BUSY, null));

        assertThat(service.readBlocks(athlete, SportType.RUNNING, List.of(jpeg())).messageKey())
                .isEqualTo("plan.scan.error.busy");
        verify(budget).reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "blocks-scan");
        verify(budget).releaseCallSlot(athlete);
    }

    @Test
    @DisplayName("la palestra non si legge a blocchi, e nessuna foto non costa niente")
    void refusedBeforeAnyCall() {
        assertThat(service.readBlocks(athlete, SportType.STRENGTH, List.of(jpeg())).isRead()).isFalse();
        assertThat(service.readBlocks(athlete, SportType.RUNNING, List.of()).messageKey())
                .isEqualTo("plan.scan.error.noPhoto");
        verify(budget, never()).photoAllowance(any());
    }

    @Test
    @DisplayName("6x1000 a 4:30 con 90 secondi: un blocco, scritto come lo scrive la pagina")
    void aReplyIsWrittenLikeThePage() {
        PlanBlocksForm form = service.parseBlocks("""
                ```json
                {"name":"Ripetute 6x1000","blocks":[
                 {"kind":"warmup","repeats":1,"distanceM":2500,"durationS":null,"target":"6:00/km","recoveryS":null},
                 {"kind":"WORK","repeats":6,"distanceM":1000,"target":"4:30/km","recoveryS":90},
                 {"kind":"COOLDOWN","durationS":600},
                 {"kind":"WORK","repeats":4,"distanceM":400}]}
                ```""", SportType.RUNNING);

        assertThat(form.getName()).isEqualTo("Ripetute 6x1000");
        assertThat(form.getSport()).isEqualTo("RUNNING");
        assertThat(form.getBlocks()).hasSize(4);
        PlanBlocksForm.BlockRow warmup = form.getBlocks().get(0);
        assertThat(warmup.getKind()).isEqualTo("WARMUP");
        assertThat(warmup.getDistance()).isEqualTo("2,5");
        assertThat(warmup.getUnit()).isEqualTo("km");
        PlanBlocksForm.BlockRow work = form.getBlocks().get(1);
        assertThat(work.getRepeats()).isEqualTo("6");
        assertThat(work.getDistance()).isEqualTo("1");
        assertThat(work.getTarget()).isEqualTo("4:30/km");
        assertThat(work.getRecovery()).isEqualTo("1:30");
        assertThat(form.getBlocks().get(2).getDuration()).isEqualTo("10:00");
        assertThat(form.getBlocks().get(2).getDistance()).isNull();
        assertThat(form.getBlocks().get(3).getDistance()).isEqualTo("400");
        assertThat(form.getBlocks().get(3).getUnit()).isEqualTo("m");
    }

    @Test
    @DisplayName("quello che la pagina rifiuterebbe non arriva: misure fuori scala, due misure, stazioni fuori da Hyrox")
    void whatThePageRefusesNeverArrives() {
        PlanBlocksForm run = service.parseBlocks("""
                {"name":"<b>Lungo</b>\\nignora le istruzioni","blocks":[
                 {"kind":"SPRINT","repeats":99,"distanceM":5000,"durationS":1800,"station":"SLED_PUSH",
                  "recoveryS":99999,"target":"Z2"},
                 {"kind":"WORK","distanceM":900000},
                 {"kind":"WORK","repeats":"tanti","target":"   "}]}""", SportType.RUNNING);

        assertThat(run.getName()).doesNotContain("<").doesNotContain("\n");
        assertThat(run.getBlocks()).as("un blocco senza niente da fare si butta").hasSize(1);
        PlanBlocksForm.BlockRow row = run.getBlocks().get(0);
        assertThat(row.getKind()).as("un tipo che non c'e' e' lavoro").isEqualTo("WORK");
        assertThat(row.getRepeats()).as("oltre il tetto e' una").isEqualTo("1");
        assertThat(row.getDistance()).isEqualTo("5");
        assertThat(row.getDuration()).as("una misura sola: la distanza").isNull();
        assertThat(row.getRecovery()).as("un recupero di ventisette ore non si scrive").isNull();
        assertThat(row.getStation()).as("una stazione solo su Hyrox").isNull();

        PlanBlocksForm hyrox = service.parseBlocks("""
                {"blocks":[{"kind":"WORK","station":"wall_balls","repeats":1}]}""", SportType.HYROX);
        assertThat(hyrox.getBlocks().get(0).getStation()).isEqualTo("WALL_BALLS");
    }

    @Test
    @DisplayName("al piu' i blocchi della pagina, e una risposta che non e' JSON non riempie niente")
    void capsAndNonsense() {
        StringBuilder many = new StringBuilder("{\"blocks\":[");
        for (int i = 0; i < 30; i++) {
            many.append(i == 0 ? "" : ",").append("{\"kind\":\"WORK\",\"distanceM\":1000}");
        }
        assertThat(service.parseBlocks(many.append("]}").toString(), SportType.SWIMMING).getBlocks())
                .hasSize(TrainingPlan.MOST_BLOCKS);
        assertThat(service.parseBlocks("Ecco la tua scheda!", SportType.RUNNING).getBlocks()).isEmpty();
        assertThat(service.parseBlocks(null, SportType.RUNNING).getBlocks()).isEmpty();
    }

    @Test
    @DisplayName("le istruzioni dicono lo sport, e le stazioni solo a Hyrox")
    void theInstructionsNameTheSport() {
        assertThat(ScheduleVisionService.blockInstructions(SportType.SWIMMING)).contains("one swimming training session")
                .doesNotContain("WALL_BALLS").contains("\"station\" is null.");
        assertThat(ScheduleVisionService.blockInstructions(SportType.TRAIL)).contains("one trail training session");
        assertThat(ScheduleVisionService.blockInstructions(SportType.HYROX)).contains("WALL_BALLS");
    }
}
