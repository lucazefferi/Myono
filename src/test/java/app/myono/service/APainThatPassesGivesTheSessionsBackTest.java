package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Un dolore che passa, o scende a 1 o 2, rimette com'erano le sedute alleggerite per lui (03/11). Luca: <i>«nel momento
 * in cui nel check dei dolori io metto è passato o metto un dolore 1 o 2, lui deve riportare quelle sedute al valore
 * originale, cioè togliere l'abbassamento dei chilometri»</i>. La regola è pura ({@link PainAdaptation#back}); che una
 * seduta fatta o di un altro atleta non si legga nemmeno lo prova {@code AnEaseRemembersItsPainIT}.
 */
class APainThatPassesGivesTheSessionsBackTest {

    /** Martedì 03/11/2026. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    /** Le ripetute di un giorno, alleggerite da 9 a 7 km e ancora così. */
    private static PainAdaptation.Planned eased(LocalDate day) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, SessionKind.QUALITY, day,
                new BigDecimal("7"), null, null, new BigDecimal("9"), null);
    }

    private static PainReport pain(BodyArea area, int intensity) {
        return new PainReport(area, BodyArea.Side.RIGHT, intensity, TODAY.minusDays(2), Instant.now());
    }

    @Test
    @DisplayName("«è passato»: le sedute tornano")
    void goneGivesThemBack() {
        PainAdaptation.Planned friday = eased(TODAY.plusDays(3));
        PainAdaptation.Planned sunday = eased(TODAY.plusDays(5));

        assertThat(PainAdaptation.back(0, TODAY, List.of(friday, sunday), List.of())).containsExactly(friday, sunday);
    }

    @Test
    @DisplayName("1 o 2: le sedute tornano; da 3 in su restano alleggerite")
    void mildGivesThemBackAndModerateKeepsThem() {
        PainAdaptation.Planned friday = eased(TODAY.plusDays(3));

        assertThat(PainAdaptation.back(1, TODAY, List.of(friday), List.of(pain(BodyArea.KNEE, 1))))
                .containsExactly(friday);
        assertThat(PainAdaptation.back(2, TODAY, List.of(friday), List.of(pain(BodyArea.KNEE, 2))))
                .containsExactly(friday);
        assertThat(PainAdaptation.back(3, TODAY, List.of(friday), List.of(pain(BodyArea.KNEE, 3)))).isEmpty();
        assertThat(PainAdaptation.back(7, TODAY, List.of(friday), List.of(pain(BodyArea.KNEE, 7)))).isEmpty();
    }

    @Test
    @DisplayName("una seduta cambiata a mano dopo l'alleggerimento resta come l'ha lasciata l'atleta")
    void aSessionEditedByHandStays() {
        // Il «prima» c'è solo finché la seduta è com'era dopo: cambiata a mano, plannedFrom non lo passa più.
        PainAdaptation.Planned byHand = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.QUALITY, TODAY.plusDays(3), new BigDecimal("8"), null, null);

        assertThat(PainAdaptation.back(0, TODAY, List.of(byHand), List.of())).isEmpty();
    }

    @Test
    @DisplayName("un giorno passato non si tocca: è storia")
    void aPastDayIsLeftAlone() {
        PainAdaptation.Planned yesterday = eased(TODAY.minusDays(1));
        PainAdaptation.Planned today = eased(TODAY);

        assertThat(PainAdaptation.back(0, TODAY, List.of(yesterday, today), List.of())).containsExactly(today);
    }

    @Test
    @DisplayName("un altro dolore aperto da 3 in su che carica la seduta la tiene alleggerita, e la prende per sé")
    void anotherPainThatStillLoadsItKeepsIt() {
        PainAdaptation.Planned friday = eased(TODAY.plusDays(3));
        PainReport calf = pain(BodyArea.CALF, 4);
        PainReport wrist = pain(BodyArea.WRIST, 6);

        assertThat(PainAdaptation.back(0, TODAY, List.of(friday), List.of(calf))).isEmpty();
        assertThat(PainAdaptation.stillLoadedBy(friday, List.of(wrist, calf))).contains(calf);
        assertThat(PainAdaptation.back(0, TODAY, List.of(friday), List.of(wrist)))
                .as("il polso non carica una corsa").containsExactly(friday);
        assertThat(PainAdaptation.back(0, TODAY, List.of(friday), List.of(pain(BodyArea.CALF, 2))))
                .as("un polpaccio a 2 non tiene niente").containsExactly(friday);
    }

    /**
     * Una seduta tolta per il dolore («Toglile») torna in programma quando passa (03/11, V196; Luca: «Seduta tolta
     * riappare se dolore passa»): con 0, 1 o 2, da oggi in avanti, e se nessun altro dolore da 3 in su la carica. Non ha
     * km da confrontare: il «come l'aveva lasciata» è la lettura, che dà solo le sedute ancora tolte.
     */
    @Test
    @DisplayName("una seduta tolta torna con 0, 1 o 2, da oggi in avanti, se un altro dolore non la carica")
    void aDroppedSessionComesBack() {
        PainAdaptation.Planned friday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.EASY_RUN, TODAY.plusDays(3), new BigDecimal("6"), null, null);
        PainAdaptation.Planned yesterday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.EASY_RUN, TODAY.minusDays(1), new BigDecimal("6"), null, null);

        assertThat(PainAdaptation.backFromDropped(0, TODAY, List.of(yesterday, friday), List.of()))
                .containsExactly(friday);
        assertThat(PainAdaptation.backFromDropped(2, TODAY, List.of(friday), List.of())).containsExactly(friday);
        assertThat(PainAdaptation.backFromDropped(3, TODAY, List.of(friday), List.of())).isEmpty();
        assertThat(PainAdaptation.backFromDropped(0, TODAY, List.of(friday), List.of(pain(BodyArea.CALF, 4))))
                .as("il polpaccio la carica ancora").isEmpty();
        assertThat(PainAdaptation.backFromDropped(0, TODAY, List.of(friday), List.of(pain(BodyArea.WRIST, 6))))
                .containsExactly(friday);
    }
}
