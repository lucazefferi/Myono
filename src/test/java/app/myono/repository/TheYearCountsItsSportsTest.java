package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * The longest outing is asked to the database by a list of names, the kilometres are added up in Java by
 * {@link SportType#isDistanceBased}: with two different lists the longest outing could be of a sport which is not in the
 * total, or a new discipline could have its kilometres and never be the longest.
 */
class TheYearCountsItsSportsTest {

    @Test
    @DisplayName("l'uscita più lunga si cerca fra le discipline che hanno i chilometri, tutte e solo quelle")
    void theQueryNamesTheDistanceSports() {
        List<String> named = Arrays.stream(YearRecapRepository.DISTANCE_SPORTS.split(","))
                .map(name -> name.strip().replace("'", "")).toList();

        assertThat(named).containsExactlyInAnyOrderElementsOf(Arrays.stream(SportType.values())
                .filter(SportType::isDistanceBased).map(SportType::id).toList());
    }
}
