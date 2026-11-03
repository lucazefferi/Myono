package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.model.SportType;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Le schede che propone Hybrx le scrive Java, con i passi dell'atleta</b> (DA-FARE §37 L6): le ripetute al passo
 * del chilometro secco piu' lo scarto dei piani ({@link PlanWriter#INTERVALS_OFFSET}), e ogni modello si salva come
 * se l'avesse scritto l'atleta - un modello che il salvataggio rifiuta sarebbe una pagina che non si salva.
 */
class ScheduleTemplatesTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ScheduleTemplates templates(Integer paceOneKm) {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(paceOneKm == null ? List.of()
                : List.of(new AthleteDiscipline(SportType.RUNNING, null, 3,
                        new AthleteDiscipline.Level(null, paceOneKm, null, null, null))));
        return new ScheduleTemplates(disciplines, new StaticMessageSource());
    }

    @Test
    @DisplayName("le ripetute al passo dell'atleta: chilometro secco 4:30, ripetute a 4:40, lento a 6:05")
    void theIntervalsTakeTheAthletesPace() {
        PlanBlocksForm intervals = templates(270).fill(ATHLETE, ScheduleTemplates.Template.RUN_INTERVALS,
                Locale.ITALIAN);
        assertThat(intervals.getSport()).isEqualTo("RUNNING");
        assertThat(intervals.getBlocks()).extracting(block -> block.getSets().get(0).getTarget())
                .containsExactly("6:05/km", "4:40/km", "6:05/km");
        assertThat(intervals.getBlocks().get(1).getSets()).as("sei serie da mille").hasSize(6)
                .allSatisfy(set -> assertThat(set.getAmount()).isEqualTo("1000"));

        assertThat(templates(null).fill(ATHLETE, ScheduleTemplates.Template.RUN_INTERVALS, Locale.ITALIAN)
                .getBlocks().get(1).getSets().get(0).getTarget()).as("chi non l'ha detto: 5:00 al chilometro")
                .isEqualTo("5:10/km");
    }

    /**
     * Il passo del nuoto si dichiara sui 100 m dal 31/10 (V190, «Cosa alleni»), e il passo sul km del nuoto non c'e' piu':
     * i modelli lo leggevano da li', diviso dieci, e davano a tutti il ripiego di 2:00 (trovato rileggendo, 03/11).
     */
    @Test
    @DisplayName("il nuoto al passo dichiarato sui 100 m: 1:45, le serie a 1:40, il lento a 1:55")
    void theSwimTakesThePaceOverAHundred() {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of(new AthleteDiscipline(SportType.SWIMMING, null, 3,
                new AthleteDiscipline.Level(null, null, null, null, null, 105, null, null, null))));
        ScheduleTemplates templates = new ScheduleTemplates(disciplines, new StaticMessageSource());

        assertThat(templates.fill(ATHLETE, ScheduleTemplates.Template.SWIM_PACE, Locale.ITALIAN).getBlocks().get(1)
                .getSets().get(0).getTarget()).isEqualTo("1:40/100m");
        assertThat(templates.fill(ATHLETE, ScheduleTemplates.Template.SWIM_EASY, Locale.ITALIAN).getBlocks().get(1)
                .getSets().get(0).getTarget()).isEqualTo("1:55/100m");
        assertThat(templates(null).fill(ATHLETE, ScheduleTemplates.Template.SWIM_PACE, Locale.ITALIAN).getBlocks()
                .get(1).getSets().get(0).getTarget()).as("chi non l'ha detto: 2:00 sui 100 m").isEqualTo("1:55/100m");
    }

    @Test
    @DisplayName("il fartlek (Luca, 09/10): a tempo, otto tratti svelti da due minuti al passo della soglia, due di corsa lenta fra uno e l'altro")
    void theFartlekRunsByTheClock() {
        PlanBlocksForm fartlek = templates(270).fill(ATHLETE, ScheduleTemplates.Template.RUN_FARTLEK, Locale.ITALIAN);
        assertThat(ScheduleTemplates.Template.of(SportType.RUNNING)).contains(ScheduleTemplates.Template.RUN_FARTLEK);
        assertThat(fartlek.getBlocks()).extracting(PlanBlocksForm.BlockRow::getKind)
                .containsExactly("WARMUP", "WORK", "COOLDOWN");
        PlanBlocksForm.BlockRow fast = fartlek.getBlocks().get(1);
        assertThat(fast.getSets()).hasSize(8);
        assertThat(fast.byTime()).as("a tempo, non a distanza").isTrue();
        assertThat(fast.getSets().get(0).getAmount()).isEqualTo("2:00");
        assertThat(fast.getSets().get(0).getRecovery()).isEqualTo("2:00");
        assertThat(fast.getSets().get(7).getRecovery()).as("dopo l'ultimo tratto, il defaticamento").isEmpty();
        assertThat(fast.getSets().get(0).getTarget()).as("4:30 secco, soglia a 4:55").isEqualTo("4:55/km");
    }

    @Test
    @DisplayName("ogni modello si salva com'e', in ogni sport che ne ha")
    void everyTemplateSaves() {
        TrainingPlanRepository repository = mock(TrainingPlanRepository.class);
        TrainingPlanService service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, CatalogLinks.NO_SWAPS,
                CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.hybrx.repository.MacroCycleDayRepository.class));
        ScheduleTemplates templates = templates(300);
        for (ScheduleTemplates.Template template : ScheduleTemplates.Template.values()) {
            PlanBlocksForm form = templates.fill(ATHLETE, template, Locale.ITALIAN);
            TrainingPlanService.BlocksCreated created = service.createBlocks(ATHLETE, form, null);
            assertThat(created.refusal()).as(template.name()).isNull();
            assertThat(form.getBlocks()).as(template.name()).isNotEmpty().hasSizeLessThanOrEqualTo(
                    app.hybrx.model.TrainingPlan.MOST_BLOCKS);
        }
        assertThat(ScheduleTemplates.find(SportType.RUNNING, "run_long")).isEqualTo(
                ScheduleTemplates.Template.RUN_LONG);
        assertThat(ScheduleTemplates.find(SportType.SWIMMING, "run_long")).as("un modello di un altro sport").isNull();
        assertThat(ScheduleTemplates.find(SportType.RUNNING, null)).isNull();
    }
}
