package app.myono.controller;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The sheets of the profile page that write the profile, each with the fields it sends and writes
 * (taglio 9, J2, 27/09; the mock's 27 and 27b).
 *
 * <p>The page was one long form writing every column, and two tabs undid each other (D4): whoever saved
 * second wrote back the values of their page, the old weight of the second tab included - and recorded
 * it as today's weigh-in. A sheet writes its own fields and no other ({@code UserService.updateProfile}
 * with the names below), so a sheet saved in one tab cannot touch what another saved.
 *
 * <p>{@link #validated} names the properties whose annotations a sheet answers to. The sixteen years of
 * «Età e sesso» are not among them since taglio 10 (D5, 27/09): they were an {@code @AssertTrue} on the form,
 * with the machine's clock, and are now the service's rule on the service's day
 * ({@code UserService.ageRefusal}), which every road that writes a birth date asks.
 *
 * <p>The id is the parameter that opens the sheet ({@code /profile?corpo=true#corpo}) and the last part
 * of the route that saves it ({@code POST /profile/corpo}): an Italian word, like the other sheets'
 * parameters ({@code ?pesa}, {@code ?modifica}).
 */
public enum ProfileSheet {

    NOME("nome", List.of("displayName"), List.of("displayName"), true),
    CORPO("corpo", List.of("weightKg", "heightCm"), List.of("weightKg", "heightCm"), true),
    ETA("eta", List.of("birthDate", "sex"), List.of("birthDate", "sex"), true),
    FC("fc", List.of("maxHr"), List.of("maxHr"), false),
    CIRCONFERENZE("circonferenze", List.of("waistCm", "neckCm", "hipCm"),
            List.of("waistCm", "neckCm", "hipCm"), false),
    TIPO("tipo", List.of("athleteType"), List.of(), false),
    LUOGO("luogo", List.of("trainingPlace"), List.of(), false),
    ATTIVITA("attivita", List.of("lifestyle"), List.of(), false),
    LINGUA("lingua", List.of("preferredLanguage"), List.of(), false);

    private final String id;
    private final List<String> fields;
    private final List<String> validated;
    private final boolean required;

    ProfileSheet(String id, List<String> fields, List<String> validated, boolean required) {
        this.id = id;
        // Copies that do not change (13/11, SpotBugs EI_EXPOSE_REP): the page and the form read them, nobody writes them.
        this.fields = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(fields));
        this.validated = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(validated));
        this.required = required;
    }

    /** The parameter that opens it and the last part of the route that saves it. */
    public String id() {
        return id;
    }

    /** The {@code ProfileForm} properties this sheet sends and writes. */
    public List<String> fields() {
        return fields;
    }

    /** The {@code ProfileForm} properties whose constraints this sheet answers to. */
    public List<String> validated() {
        return validated;
    }

    /** Whether it holds a field the guided setup requires (name, body, birth date and sex). */
    public boolean required() {
        return required;
    }

    /** The sheet with this id; empty for anything else, which is a 404. */
    public static Optional<ProfileSheet> of(String id) {
        return Arrays.stream(values()).filter(sheet -> sheet.id.equals(id)).findFirst();
    }
}
