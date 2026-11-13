package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import jakarta.persistence.OneToMany;

/**
 * Le liste figlie di un'entità si leggono da fuori, ma non si cambiano (13/11, SpotBugs EI_EXPOSE_REP). Sono mappate
 * con {@code orphanRemoval}: una riga tolta dalla lista è una riga cancellata dal database al commit, e prima il getter
 * dava la lista vera a chiunque la chiedesse. Le cambiano solo i metodi dell'entità ({@code reorderExercises},
 * {@code shapeSetsLike} e gli altri), che usano il campo.
 *
 * <p>Le liste non sono scritte a mano: sono ogni campo {@code @OneToMany(orphanRemoval = true)} del pacchetto, così una
 * lista figlia nuova è coperta dal primo giorno.
 */
class AChildListIsReadOnlyOutsideItsEntityTest {

    /** Ogni campo con {@code orphanRemoval} delle entità di questo pacchetto, letto dalle classi compilate. */
    static List<Field> childLists() throws IOException, ClassNotFoundException {
        List<Field> found = new ArrayList<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/java/app/myono/model"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                for (Field field : Class.forName("app.myono.model." + name).getDeclaredFields()) {
                    OneToMany mapping = field.getAnnotation(OneToMany.class);
                    if (mapping != null && mapping.orphanRemoval()) {
                        found.add(field);
                    }
                }
            }
        }
        return found;
    }

    @Test
    @DisplayName("le liste trovate sono almeno le otto del 13/11")
    void theScanSeesThem() throws Exception {
        assertThat(childLists()).extracting(field -> field.getDeclaringClass().getSimpleName() + "." + field.getName())
                .contains("TrainingPlan.exercises", "TrainingPlan.blocks", "TrainingPlanBlock.sets",
                        "TrainingPlanExercise.sets", "WorkoutBlockLog.reps", "WorkoutExerciseLog.sets",
                        "WorkoutSession.blocks", "WorkoutSession.exercises");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("childLists")
    @DisplayName("una lista figlia non si cambia dal getter")
    void theGetterGivesAView(Field field) throws Exception {
        Class<?> type = field.getDeclaringClass();
        Constructor<?> empty = type.getDeclaredConstructor();
        empty.setAccessible(true);
        Object row = empty.newInstance();
        String getter = "get" + Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);

        List<?> children = (List<?>) type.getMethod(getter).invoke(row);

        assertThat(children).isEmpty();
        assertThatThrownBy(() -> children.add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(children::clear).isInstanceOf(UnsupportedOperationException.class);
    }
}
