package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.dto.TextLimits;
import app.myono.model.GymPlace;

/**
 * «Vuoi aggiungere o modificare qualcosa? Scrivilo qua» (04/12): il coach riceve le schede di prima - gli id, le serie, le
 * ripetizioni, il recupero - e la richiesta, che vince; e le parole si aggiungono a quelle del modulo, così valgono come
 * loro (gli esercizi, le parti del corpo, i numeri chiesti).
 */
class TheCoachRewritesTheProposalTest {

    @Test
    @DisplayName("il coach riceve le schede di prima con i loro numeri, e la richiesta come vincolo")
    void theCoachReadsWhatItProposed() {
        GymCard push = new GymCard("Spinta", DayOfWeek.MONDAY, "Perché.", List.of(new ScannedExercise("Panca piana",
                List.of(new ScannedSet("8", null, (short) 150), new ScannedSet("8", null, (short) 150)), null,
                "Barbell_Bench_Press_-_Medium_Grip")));

        String block = GymDesigner.revisionBlock(List.of(push), "togli la \"panca\"");

        assertThat(block).contains("Card 1 (Spinta), Monday: Barbell_Bench_Press_-_Medium_Grip 2x8 rest 150s")
                .contains("ASKS FOR THESE CHANGES - BINDING").contains("togli la 'panca'")
                .contains("Answer with the WHOLE cards again");
    }

    @Test
    @DisplayName("le parole della revisione si aggiungono a quelle del modulo, e le più vecchie cadono oltre il doppio della casella")
    void theWordsAddUp() {
        GymBrief brief = GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, "panca e rematore");

        assertThat(brief.withMoreWords("4 serie di panca").words()).isEqualTo("panca e rematore\n4 serie di panca");
        assertThat(brief.withMoreWords("  ")).isSameAs(brief);
        String long_ = "x".repeat(2 * TextLimits.GYM_PREFERENCES);
        String all = brief.withMoreWords(long_).withMoreWords("ultima").words();
        assertThat(all).hasSize(2 * TextLimits.GYM_PREFERENCES).endsWith("ultima");
    }
}
