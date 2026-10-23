package app.hybrx.repository;

/**
 * What one athlete has spent in their window, read in one query for the bar «Uso di oggi»: the questions (rows without
 * a lane), the comments of the home, and the tokens of every row.
 *
 * <p>Three counts that the bar asked for one at a time, three statements on every page: the home went to 57 over its
 * ceiling of 56 the day the tokens joined them (23/10, {@code TheHomeCountsItsQueriesIT}).
 */
public record AthleteAiSpend(Long questions, Long advice, Long tokens) {
}
