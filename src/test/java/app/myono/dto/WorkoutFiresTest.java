package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The sentence under a flame (14/12, Luca: «Tu e altri 11»): which words, with which names and numbers. */
class WorkoutFiresTest {

    @Test
    @DisplayName("con la tua: «Tu», «Tu e Anna», «Tu e altri 11»")
    void withMine() {
        assertThat(new WorkoutFires(1, true, List.of()).key()).isEqualTo("fire.you");
        WorkoutFires two = new WorkoutFires(2, true, List.of("Anna"));
        assertThat(two.key()).isEqualTo("fire.youAndOne");
        assertThat(two.args()).containsExactly("Anna");
        WorkoutFires twelve = new WorkoutFires(12, true, List.of("Anna", "Marco"));
        assertThat(twelve.key()).isEqualTo("fire.youAndMore");
        assertThat(twelve.args()).containsExactly(11);
    }

    @Test
    @DisplayName("senza la tua: «Anna», «Anna e Marco», «Anna e altri 3», e niente frase senza un nome")
    void withoutMine() {
        assertThat(new WorkoutFires(1, false, List.of("Anna")).args()).containsExactly("Anna");
        WorkoutFires two = new WorkoutFires(2, false, List.of("Anna", "Marco"));
        assertThat(two.key()).isEqualTo("fire.two");
        assertThat(two.args()).containsExactly("Anna", "Marco");
        WorkoutFires four = new WorkoutFires(4, false, List.of("Anna", "Marco"));
        assertThat(four.key()).isEqualTo("fire.more");
        assertThat(four.args()).containsExactly("Anna", 3);
        assertThat(new WorkoutFires(2, false, List.of("Anna")).key()).as("il secondo non si può nominare")
                .isEqualTo("fire.more");
        assertThat(new WorkoutFires(1, false, List.of()).key()).isNull();
        assertThat(WorkoutFires.NONE.key()).isNull();
    }
}
