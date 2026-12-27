package app.myono.dto;

import java.math.BigDecimal;

/**
 * A line of the records page whose best was set in the year told and beats an earlier one (27/12).
 *
 * @param was the best before the year, or of the first day ever when there was none: seconds for a run, kg for a lift
 * @param gain how much better it is than {@code was}, as a part of it: what orders the ones shown
 */
public record BeatenRecord(RecordRow row, BigDecimal was, double gain) {
}
