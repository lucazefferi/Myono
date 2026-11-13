package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;

/**
 * I setter dei moduli copiano la lista che ricevono, e la copia resta una lista che cresce (13/11, SpotBugs
 * EI_EXPOSE_REP2): Spring e la pagina aggiungono righe dal getter, quindi il getter dà ancora la lista del modulo.
 */
class AFormKeepsItsOwnRowsTest {

    @ParameterizedTest(name = "{0}.{1}")
    @CsvSource({
        "app.myono.dto.GoalsForm, Disciplines",
        "app.myono.dto.GoalsForm, Goals",
        "app.myono.dto.PlanBlocksForm, Blocks",
        "app.myono.dto.PlanBlocksForm, Picked",
        "app.myono.dto.PlanBlocksForm$BlockRow, Sets",
        "app.myono.dto.PlanSaveForm, Exercises",
        "app.myono.dto.PlanSaveForm$ExerciseRow, Sets"})
    @DisplayName("il setter copia, e il getter dà una lista che si allunga")
    @SuppressWarnings("unchecked")
    void theSetterCopies(String name, String property) throws Exception {
        Class<?> type = Class.forName(name);
        Constructor<?> empty = type.getDeclaredConstructor();
        empty.setAccessible(true);
        Object form = empty.newInstance();
        Method setter = type.getMethod("set" + property, List.class);
        Method getter = type.getMethod("get" + property);

        List<Object> given = new ArrayList<>();
        given.add(null);
        setter.invoke(form, given);
        given.add(null);

        List<Object> held = (List<Object>) getter.invoke(form);
        assertThat(held).as("la lista passata e cambiata dopo non cambia il modulo").hasSize(1);
        held.add(null);
        assertThat((List<Object>) getter.invoke(form)).as("il getter dà la lista del modulo, che cresce").hasSize(2);

        setter.invoke(form, (Object) null);
        assertThat(getter.invoke(form)).as("un null resta null").isNull();
    }

    @Test
    @DisplayName("il vettore di una nota si copia all'entrata e all'uscita")
    void theEmbeddingIsCopied() {
        float[] given = {1f, 2f};
        AiMemoryRepository.DatedNote note = new AiMemoryRepository.DatedNote(UUID.randomUUID(), "nota", given,
                MemorySource.values()[0], null);
        given[0] = 9f;
        assertThat(note.embedding()[0]).isEqualTo(1f);
        note.embedding()[1] = 9f;
        assertThat(note.embedding()[1]).isEqualTo(2f);
        assertThat(new AiMemoryRepository.DatedNote(null, null, null, null, null).embedding()).isNull();
    }
}
