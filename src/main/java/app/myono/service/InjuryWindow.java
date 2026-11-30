package app.myono.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import app.myono.model.AthleteInjury;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Se un infortunio aperto limita ancora (30/11, DA-FARE §115 C): i giorni della sua natura ({@link AthleteInjury#limitsOn}),
 * contati dal suo inizio o dal giorno di un dolore aperto nella sua zona, che fa ripartire il conto. Una classe perché la
 * guardano in tre (il catalogo della palestra, gli alleggerimenti della seduta, il prompt del coach), e una regola scritta tre
 * volte diventa tre regole. Pura: niente database.
 */
final class InjuryWindow {

    /**
     * Il fuso con cui una superficie senza l'atleta in mano conta i giorni: quello di Roma, come i mesi dei piani. Un giorno
     * di differenza, su finestre da 7 a 90, non cambia la regola.
     */
    static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private InjuryWindow() {
    }

    /**
     * Se oggi l'infortunio limita ancora la scheda e le sedute. Uno con cui l'atleta convive (§115 F) solo con un dolore aperto
     * nella sua zona, che riapre la regola di sempre.
     */
    static boolean stillLimits(AthleteInjury injury, List<PainReport> openPains, LocalDate today) {
        LocalDate painSince = openPains == null ? null : openPains.stream()
                .filter(pain -> injury.zones().contains(pain.area()) && pain.startedOn() != null && sameSide(injury, pain))
                .map(PainReport::startedOn).max(LocalDate::compareTo).orElse(null);
        if (injury.livesWith()) {
            return painSince != null && injury.limitsOn(today, painSince);
        }
        return injury.limitsOn(today, painSince);
    }

    /** Lo stesso lato, o uno dei due che non lo dice: il ginocchio destro non fa ripartire il conto del sinistro. */
    private static boolean sameSide(AthleteInjury injury, PainReport pain) {
        app.myono.model.BodyArea.Side side = injury.side();
        return side == null || side == app.myono.model.BodyArea.Side.NONE || pain.side() == app.myono.model.BodyArea.Side.NONE
                || side == app.myono.model.BodyArea.Side.BOTH || pain.side() == app.myono.model.BodyArea.Side.BOTH
                || side == pain.side();
    }
}
