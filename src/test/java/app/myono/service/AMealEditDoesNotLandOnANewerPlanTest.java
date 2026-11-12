package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.WrittenDiet;
import app.myono.model.DietPlan;
import app.myono.model.DietPlanSource;
import app.myono.repository.DietPlanRepository;
import app.myono.util.IdGenerator;

/**
 * Una modifica a un pasto della scheda alimentare non finisce su una scheda più nuova (taglio 6, D7c,
 * 26/09).
 *
 * <p><b>Prima.</b> Il modulo manda il giorno e la posizione del pasto, e il servizio li cercava nella
 * scheda più recente: se nel frattempo la scheda era stata sostituita - una nuova scansione in un'altra
 * scheda del browser - la modifica finiva sul pasto N <b>della scheda nuova</b>, scrivendo sopra il
 * lavoro di un nutrizionista cose scritte guardandone un altro. Ora il modulo porta quando è stata
 * scritta la scheda che mostrava ({@code writtenAt}: una versione, non un'identità - la decisione del
 * 28/08 vuole dal browser solo il giorno e la posizione), e il servizio rifiuta se la scheda corrente è
 * un'altra, con {@code diet.edit.stale}.
 *
 * <p>Sequenziale, quindi una prova del servizio e non una IT (critica del server, E6). E il confronto è
 * dell'istante intero ({@code Instant.parse} e {@code equals}): scritto al secondo o confrontato come
 * testo, ogni modifica normale diventerebbe «la scheda è cambiata» (E7).
 */
class AMealEditDoesNotLandOnANewerPlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant SHOWN = Instant.parse("2026-09-20T08:15:30.123456Z");
    private static final ObjectMapper JSON = tools.jackson.databind.json.JsonMapper.builder()
            .configureForJackson2()
            .configure(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false).build();

    @Test
    @DisplayName("la scheda è stata sostituita dopo che la pagina l'ha mostrata: rifiutato, niente scritto")
    void aNewerPlanIsNotEdited() throws Exception {
        DietPlanRepository plans = mock(DietPlanRepository.class);
        DietPlan newer = plan(SHOWN.plusSeconds(3600));
        String before = newer.getPlanJson();
        when(plans.lockCurrent(ATHLETE)).thenReturn(Optional.of(newer));
        when(plans.findFirstByUserIdOrderByCreatedAtDesc(ATHLETE)).thenReturn(Optional.of(newer));

        String errorKey = store(plans).updateMeal(ATHLETE, SHOWN.toString(), "MONDAY", 0, "Colazione",
                "", List.of("Pane"), List.of("50 g"));

        assertThat(errorKey).isEqualTo("diet.edit.stale");
        assertThat(newer.getPlanJson()).isEqualTo(before);
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("la stessa scheda, all'istante intero: la modifica passa")
    void theSamePlanIsEdited() throws Exception {
        DietPlanRepository plans = mock(DietPlanRepository.class);
        DietPlan shown = plan(SHOWN);
        when(plans.lockCurrent(ATHLETE)).thenReturn(Optional.of(shown));
        when(plans.findFirstByUserIdOrderByCreatedAtDesc(ATHLETE)).thenReturn(Optional.of(shown));

        String errorKey = store(plans).updateMeal(ATHLETE, SHOWN.toString(), "MONDAY", 0, "Colazione",
                "", List.of("Pane"), List.of("50 g"));

        assertThat(errorKey).isNull();
        assertThat(shown.getPlanJson()).contains("Pane");
    }

    @Test
    @DisplayName("la scheda sparita mentre si aspettava il lucchetto (una sostituzione in corso) è «cambiata», non un errore dei campi")
    void aPlanReplacedWhileWaitingIsStale() {
        DietPlanRepository plans = mock(DietPlanRepository.class);
        when(plans.lockCurrent(ATHLETE)).thenReturn(Optional.empty());

        String errorKey = store(plans).updateMeal(ATHLETE, SHOWN.toString(), "MONDAY", 0, "Colazione",
                "", List.of("Pane"), List.of("50 g"));

        assertThat(errorKey).isEqualTo("diet.edit.stale");
    }

    @Test
    @DisplayName("un istante illeggibile o mancante non è la scheda mostrata: rifiutato")
    void noVersionIsNoEdit() throws Exception {
        for (String version : new String[] {null, "", "ieri", SHOWN.toString().substring(0, 19) + "Z"}) {
            DietPlanRepository plans = mock(DietPlanRepository.class);
            DietPlan shown = plan(SHOWN);
            when(plans.lockCurrent(ATHLETE)).thenReturn(Optional.of(shown));
            when(plans.findFirstByUserIdOrderByCreatedAtDesc(ATHLETE)).thenReturn(Optional.of(shown));

            String errorKey = store(plans).updateMeal(ATHLETE, version, "MONDAY", 0, "Colazione",
                    "", List.of("Pane"), List.of("50 g"));

            assertThat(errorKey).as("«%s»", version).isEqualTo("diet.edit.stale");
        }
    }

    private static DietPlanStore store(DietPlanRepository plans) {
        return new DietPlanStore(plans, mock(IdGenerator.class), JSON);
    }

    private static DietPlan plan(Instant createdAt) throws Exception {
        WrittenDiet written = new WrittenDiet(null, 2000, null, null, null, List.of(
                new WrittenDiet.Meal(DayOfWeek.MONDAY, "Colazione", "07:30",
                        List.of(new WrittenDiet.Dish("Avena", "80 g")), 420, null)),
                null, DietPlanSource.SCANNED);
        DietPlan plan = new DietPlan(UUID.randomUUID(), ATHLETE, JSON.writeValueAsString(written), 2000,
                null, null, null, DietPlanSource.SCANNED);
        var field = DietPlan.class.getDeclaredField("createdAt");
        field.setAccessible(true);
        field.set(plan, createdAt);
        return plan;
    }
}
