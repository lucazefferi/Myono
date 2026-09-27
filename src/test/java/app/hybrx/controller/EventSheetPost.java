package app.hybrx.controller;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Quello che il foglio «Fissa una gara o un evento» manda a {@code POST /programma/apri}, campo per
 * campo, con i valori di un invio qualunque gia' scritti.
 *
 * <p>Un aiutante e non sedici argomenti in fila in ogni prova: da quando il foglio e' uno solo il
 * metodo legge i campi di {@code /events} piu' quelli del programma, e una chiamata posizionale con
 * sedici valori e' una chiamata in cui un {@code null} al posto sbagliato non si vede. Qui ogni prova
 * cambia solo il campo di cui parla.
 */
final class EventSheetPost {

    LocalDate eventOn;
    String kind = "RACE";
    String title;
    String sport;
    LocalTime startsAt;
    String expectedHours;
    String expectedMinutes;
    String note;
    String goal = "hyrox";
    Short daysPerWeek = 5;
    String baselineKm = "30";
    Integer paceMin = 4;
    Integer paceSec = 45;
    String start;
    UUID eventId;
    List<String> off;

    EventSheetPost(LocalDate eventOn) {
        this.eventOn = eventOn;
    }

    EventSheetPost kind(String value) {
        kind = value;
        return this;
    }

    EventSheetPost title(String value) {
        title = value;
        return this;
    }

    EventSheetPost sport(String value) {
        sport = value;
        return this;
    }

    EventSheetPost startsAt(LocalTime value) {
        startsAt = value;
        return this;
    }

    EventSheetPost lasting(String hours, String minutes) {
        expectedHours = hours;
        expectedMinutes = minutes;
        return this;
    }

    EventSheetPost note(String value) {
        note = value;
        return this;
    }

    EventSheetPost goal(String value) {
        goal = value;
        return this;
    }

    EventSheetPost eventId(UUID value) {
        eventId = value;
        return this;
    }

    /** Solo il passo 1, come lo manda «Fissa la data» senza script: niente del programma. */
    EventSheetPost withoutTheProgramme() {
        goal = null;
        daysPerWeek = null;
        baselineKm = null;
        paceMin = null;
        paceSec = null;
        return this;
    }

    String sendTo(ProgrammeController controller, RedirectAttributes redirect) {
        return controller.open(eventOn, kind, title, sport, startsAt, expectedHours,
                expectedMinutes, note, goal, daysPerWeek, baselineKm, paceMin, paceSec, start,
                eventId, off, redirect);
    }
}
