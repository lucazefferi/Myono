package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * I record che escono dalla richiesta che li crea - in sessione o in una cache - tengono una copia delle collezioni
 * che ricevono (13/11, SpotBugs EI_EXPOSE_REP). Luca, alla domanda su quali dei 390 record copiare: <i>«fai solo quelli
 * condivisi»</i>; sono quelli raggiungibili dagli attributi di sessione e dai metodi {@code @Cacheable}, letti dai tipi
 * veri. Un record condiviso che teneva la lista di chi l'aveva creato poteva cambiare sotto a una richiesta dopo.
 *
 * <p>Per ogni record: il costruttore canonico riceve collezioni modificabili; chi le ha passate le cambia dopo; il
 * record non cambia, e le sue collezioni non si modificano. Un null passato resta null.
 */
class ASharedRecordKeepsItsOwnCollectionsTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "app.myono.controller.PlanBookController$PlanDraft",
        "app.myono.controller.SchedulePlanController$Draft",
        "app.myono.dto.DashboardSummary",
        "app.myono.dto.DashboardSummary$DayPoint",
        "app.myono.dto.DashboardSummary$PlannedWeek",
        "app.myono.dto.DashboardSummary$WeeklyVolumePoint",
        "app.myono.dto.ScannedSchedule$ScannedExercise",
        "app.myono.dto.TelemetrySeries",
        "app.myono.service.CheckUpTalk$Turn",
        "app.myono.service.GymPlanWriter$Day",
        "app.myono.service.GymWordsReader$Read",
        "app.myono.service.PlanBookService$Request"})
    @DisplayName("un record condiviso non cambia quando chi l'ha creato cambia le sue collezioni")
    void theRecordKeepsItsCopy(String name) throws Exception {
        Class<?> type = Class.forName(name);
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        List<Integer> collections = new ArrayList<>();
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = sample(types[i]);
            if (values[i] instanceof Collection<?> || values[i] instanceof Map<?, ?>) {
                collections.add(i);
            }
        }
        assertThat(collections).as("%s ha almeno una collezione", name).isNotEmpty();
        // Un elemento null prima di costruire: la copia lo deve tenere (PlanDraft.cards, i buchi di TelemetrySeries).
        // Non dove il record lo rifiuta per scelta: gli scopi in un EnumSet, e i costi già copiati con List.copyOf.
        for (int i : collections) {
            if (!REFUSES_NULL.contains(type.getSimpleName() + "." + components[i].getName())) {
                addNull(values[i]);
            }
        }
        Constructor<?> canonical = type.getDeclaredConstructor(types);
        canonical.setAccessible(true);
        Object record = canonical.newInstance(values);

        for (int i : collections) {
            components[i].getAccessor().setAccessible(true);
            Object held = components[i].getAccessor().invoke(record);
            if (!REFUSES_NULL.contains(type.getSimpleName() + "." + components[i].getName())) {
                assertThat(hasNull(held)).as("un elemento null resta: %s.%s", type.getSimpleName(),
                        components[i].getName()).isTrue();
            }
            int before = size(held);
            grow(values[i]);
            assertThat(size(held)).as("%s.%s non cambia quando chi l'ha passata la cambia", type.getSimpleName(),
                    components[i].getName()).isEqualTo(before);
            assertThatThrownBy(() -> grow(held)).as("%s.%s non si modifica da fuori", type.getSimpleName(),
                    components[i].getName()).isInstanceOf(UnsupportedOperationException.class);
        }

        Object[] nulls = values.clone();
        for (int i : collections) {
            nulls[i] = null;
        }
        Object withNulls = canonical.newInstance(nulls);
        for (int i : collections) {
            assertThat(components[i].getAccessor().invoke(withNulls)).as("un null resta null: %s.%s",
                    type.getSimpleName(), components[i].getName()).isNull();
        }
    }

    /** I campi che un null non lo accettano, per scelta: non c'entrano con la copia. */
    private static final Set<String> REFUSES_NULL = Set.of("Request.purposes", "DashboardSummary.costs");

    @SuppressWarnings("unchecked")
    private static void addNull(Object collection) {
        if (collection instanceof Map<?, ?> map) {
            ((Map<Object, Object>) map).put(null, null);
        } else {
            ((Collection<Object>) collection).add(null);
        }
    }

    private static boolean hasNull(Object collection) {
        return collection instanceof Map<?, ?> map ? map.containsKey(null) : ((Collection<?>) collection).contains(null);
    }

    /** Una collezione modificabile e vuota, o il valore più semplice del tipo. */
    private static Object sample(Class<?> type) {
        if (List.class.equals(type)) {
            return new ArrayList<>();
        }
        if (Set.class.equals(type)) {
            return new LinkedHashSet<>();
        }
        if (Map.class.equals(type)) {
            return new LinkedHashMap<>();
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void grow(Object collection) {
        if (collection instanceof Map<?, ?> map) {
            ((Map<Object, Object>) map).put(new Object(), new Object());
        } else {
            ((Collection<Object>) collection).add(null);
        }
    }

    private static int size(Object collection) {
        return collection instanceof Map<?, ?> map ? map.size() : ((Collection<?>) collection).size();
    }
}
