package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The text form of the heart rate's two-hour slots and of a night's stages, as V292 stores them (15/12): one place writes
 * them and one reads them, so the shape the database checks and the shape the home draws cannot drift apart.
 */
public final class PhoneShapesText {

    private static final Pattern STAGE = Pattern.compile("([ARCD])(\\d{1,4})-(\\d{1,4})");
    private static final Pattern BAND = Pattern.compile("(\\d{2,3})-(\\d{2,3})");

    private PhoneShapesText() {}

    /** A slot read back: the lowest and the highest heart rate, or null for a slot with nothing read. */
    public record Band(int min, int max) {}

    /** A stretch read back: the stage and the minutes from the window's start. */
    public record Stage(String stage, int from, int to) {}

    /** «47-62,,55-108,...», or null when no slot has a reading. */
    public static String bands(List<HealthHeartUpload.Band> slots) {
        if (slots == null || slots.stream().allMatch(java.util.Objects::isNull)) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (HealthHeartUpload.Band slot : slots) {
            parts.add(slot == null ? "" : slot.min() + "-" + slot.max());
        }
        return String.join(",", parts);
    }

    /** The twelve slots of a stored text, nulls where nothing was read; empty for null or a text of another shape. */
    public static List<Band> bands(String text) {
        if (text == null) {
            return List.of();
        }
        String[] parts = text.split(",", -1);
        if (parts.length != HealthHeartUpload.SLOTS) {
            return List.of();
        }
        List<Band> slots = new ArrayList<>();
        for (String part : parts) {
            var match = BAND.matcher(part);
            slots.add(match.matches() ? new Band(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2))) : null);
        }
        return Collections.unmodifiableList(slots);
    }

    /** «C35-60,D60-95», or null without stretches. */
    public static String stages(List<HealthSleepUpload.Stage> stretches) {
        if (stretches == null || stretches.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (HealthSleepUpload.Stage stretch : stretches) {
            parts.add(stretch.stage().charAt(0) + "" + stretch.from() + "-" + stretch.to());
        }
        return String.join(",", parts);
    }

    /** The stretches of a stored text, in order; empty for null. */
    public static List<Stage> stages(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        List<Stage> stretches = new ArrayList<>();
        for (String part : text.split(",")) {
            var match = STAGE.matcher(part);
            if (match.matches()) {
                stretches.add(new Stage(name(match.group(1)), Integer.parseInt(match.group(2)),
                        Integer.parseInt(match.group(3))));
            }
        }
        return List.copyOf(stretches);
    }

    /** True when the stretches are in order and none overlaps the one before. */
    public static boolean inOrder(List<HealthSleepUpload.Stage> stretches) {
        int end = -1;
        for (HealthSleepUpload.Stage stretch : stretches) {
            if (stretch.from() < end) {
                return false;
            }
            end = stretch.to();
        }
        return true;
    }

    private static String name(String letter) {
        return switch (letter) {
            case "A" -> "AWAKE";
            case "R" -> "REM";
            case "D" -> "DEEP";
            default -> "CORE";
        };
    }
}
