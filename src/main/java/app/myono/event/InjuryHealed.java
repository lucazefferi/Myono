package app.myono.event;

import java.util.UUID;

import app.myono.model.BodyArea;

/**
 * Un infortunio nato da un dolore (V145: con la sua zona e il suo lato) non c'è più: segnato guarito, o tolto mentre era
 * aperto (04/11, DA-FARE §54 difetto b).
 *
 * <p>Quando un dolore di sette giorni diventa un infortunio la riga del dolore se ne va, e l'infortunio governa da lì; le
 * sedute alleggerite o tolte per quel dolore restano com'erano, con il nome del dolore - zona e lato, gli stessi
 * dell'infortunio. Fino al 04/11 nessuno le rimetteva più: il dolore non poteva passare, perché non c'era. Lo pubblica
 * {@code HistoryAndRecordsService}, la strada di ogni guarigione (la pagina, il coach, il decimo infortunio), e lo
 * ascolta {@code CoachOperations}, che rimette le sedute con le regole di un dolore passato
 * ({@code WeekRearrangementService.restoreAfterPain}).
 */
public record InjuryHealed(UUID userId, BodyArea area, BodyArea.Side side) {
}
