package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.DashboardSummary.DayEntry;
import app.koraei.model.SportType;

/**
 * A walk is not a run, and the chart may not say otherwise.
 *
 * <p>Reported from a phone screenshot of the seven-day chart: a 1,7 km walk on the Monday drawn in the
 * accent colour, which is the colour running has, under a legend naming only <i>Corsa</i> and
 * <i>Pesi</i>. Davide: <i>"la camminata non deve essere letta come corsa"</i>.
 *
 * <p>The defect was in the default, not in the palette. Colours are handed out by position over the
 * disciplines the athlete declared, so they run from one upwards, and anything undeclared fell through
 * to zero — which the class name reads as "this athlete has a single discipline, use their accent".
 *
 * <p>What is pinned here is the pair of statements that would be silently wrong rather than visibly
 * broken: an undeclared walk never borrows the accent, and a <em>declared</em> one is untouched, so an
 * athlete who actually trains walking keeps its place in the palette and its name in the legend. Plus
 * the two theme values, because a class the stylesheet does not define is a figure drawn in the default
 * ink and nothing in any log to say so.
 */
class WalkColourTest {

    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    /** The reported case: a walk nobody declared, which is colour index zero. */
    @Test
    @DisplayName("an undeclared walk gets its own yellow, not the colour running wears")
    void aWalkIsNeverDrawnInTheAccent() {
        assertThat(entry("walking", 0).colourClass()).isEqualTo("vol-walking");
        assertThat(entry("hiking", 0).colourClass()).isEqualTo("vol-hiking");
        assertThat(entry("walking", 0).colourClass())
                .as("the accent is running's colour on this card and must not be lent out")
                .isNotEqualTo("vol-accent");
    }

    /**
     * Declared beats incidental.
     *
     * <p>An athlete can train walking — a rehab block, a hiker. Then it is one of their disciplines,
     * the positional palette has already given it a colour, and the legend one card down names it in
     * that colour. Overriding it here would break the tie between the swatch and the name.
     */
    @Test
    @DisplayName("a discipline the athlete declared keeps its palette colour")
    void aDeclaredWalkKeepsItsPlaceInThePalette() {
        assertThat(entry("walking", 3).colourClass()).isEqualTo("vol-c3");
        assertThat(entry("hiking", 1).colourClass()).isEqualTo("vol-c1");
    }

    /** Everything else undeclared is left exactly as it was: this fix widened nothing. */
    @Test
    @DisplayName("sports with no colour of their own keep the old fallback")
    void otherSportsAreUnchanged() {
        assertThat(entry("running", 0).colourClass()).isEqualTo("vol-accent");
        assertThat(entry("cycling", 0).colourClass()).isEqualTo("vol-accent");
        assertThat(entry("running", 2).colourClass()).isEqualTo("vol-c2");
    }

    /**
     * The suffixes are the sport ids, so a rename of the enum cannot quietly unpaint the walk.
     *
     * <p>The entry's suffix is {@code SportType.name()} lower-cased, and the map is keyed by that
     * string. Nothing links the two but this test.
     */
    @Test
    @DisplayName("the colours are keyed by the sport ids the chart actually emits")
    void theKeysMatchTheEnum() {
        assertThat(SportColour.incidental(suffixOf(SportType.WALKING))).isEqualTo("vol-walking");
        assertThat(SportColour.incidental(suffixOf(SportType.HIKING))).isEqualTo("vol-hiking");
        assertThat(SportColour.incidental(suffixOf(SportType.RUNNING))).isNull();
        assertThat(SportColour.incidental(null)).isNull();
    }

    /**
     * Two values per colour, one per theme.
     *
     * <p>Asked for in those words: <i>"renderò il colore giallo nell'elenco delle attività svolte in
     * modalità scura e scuriscono in modalità chiara"</i>. The bright yellow that reads on a black card
     * is close to invisible on a white one, and in this chart the colour is text rather than only a
     * bar, so the light theme needs a darkened value of its own.
     */
    @Test
    @DisplayName("both classes are defined, and both are darkened for the light theme")
    void bothThemesAreDefined() throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);

        assertThat(css).contains(".vol-walking { --bar:").contains(".vol-hiking  { --bar:");
        assertThat(css)
                .as("the light theme is an override on data-theme, exactly like every other colour")
                .contains(":root[data-theme=\"light\"] .vol-walking { --bar:")
                .contains(":root[data-theme=\"light\"] .vol-hiking  { --bar:");
        assertThat(css)
                .as("and the day figures take their colour from --bar for these two as well: the "
                        + "existing rule matches vol-c* by substring, which vol-walking is not")
                .contains(".day-figure.vol-walking,")
                .contains(".day-figure.vol-hiking { color: var(--bar); }");
    }

    /**
     * The yellow is named under the chart, once.
     *
     * <p>The colour alone would only be half the fix. A walk in the accent read as a run because the
     * key listed <i>Corsa</i> and <i>Pesi</i> and nothing else; a walk in a yellow that appears in no
     * key is a colour the reader has to guess at. The figure's tooltip is not an answer on a phone.
     */
    @Test
    @DisplayName("the walk's colour gets a line of its own in the legend")
    void theLegendNamesTheWalk() {
        DashboardSummary summary = summaryOf(
                day(entry("running", 1), entry("walking", 0)),
                day(entry("walking", 0)));

        assertThat(summary.incidentalLegend())
                .as("once, however many walks there were")
                .containsExactly(new DashboardSummary.LegendEntry("walking", "vol-walking"));
        assertThat(summary.hasLegend()).isTrue();
    }

    /** And a chart with nothing incidental on it is left exactly as it was: no extra line. */
    @Test
    @DisplayName("no walk means no extra legend line, and no legend at all when there is nothing to key")
    void nothingIncidentalAddsNothing() {
        assertThat(summaryOf(day(entry("running", 1))).incidentalLegend()).isEmpty();
        assertThat(summaryOf(day(entry("running", 1))).hasLegend())
                .as("a single-discipline athlete has no split chart and so no key, as before")
                .isFalse();
        assertThat(summaryOf().incidentalLegend())
                .as("and a week with no training at all is not a crash")
                .isEmpty();
    }

    // ---------- fixtures ----------

    private static DayEntry entry(String sportSuffix, int colourIndex) {
        return new DayEntry(sportSuffix, "1,7 km", colourIndex);
    }

    private static DashboardSummary.DayPoint day(DayEntry... entries) {
        return new DashboardSummary.DayPoint(
                java.time.LocalDate.of(2026, 8, 17), 30, 100, java.util.List.of(entries));
    }

    /** Only the seven-day chart is populated: nothing else on the summary is under test here. */
    private static DashboardSummary summaryOf(DashboardSummary.DayPoint... days) {
        return new DashboardSummary(0, 0, null, java.util.List.of(), null, java.util.List.of(),
                java.util.List.of(days), null);
    }

    /** Exactly how the service builds the suffix, so the two cannot drift apart unnoticed. */
    private static String suffixOf(SportType sport) {
        return sport.name().toLowerCase(java.util.Locale.ROOT);
    }
}
