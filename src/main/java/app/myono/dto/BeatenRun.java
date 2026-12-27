package app.myono.dto;

/** A run record set in a year, with the best time there was before it, in seconds. */
public record BeatenRun(PersonalRecord record, int wasSeconds) {
}
