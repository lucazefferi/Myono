package app.myono.dto;

import java.math.BigDecimal;

/** A gym record set in a year, with the heaviest load there was before it. */
public record BeatenLift(GymRecord record, BigDecimal wasKg) {
}
