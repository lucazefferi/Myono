package app.hybrx.model;

/**
 * Chi scrive le settimane di un piano (V150, DA-FARE §37 decisione 1: «i piani convivono»).
 *
 * <p>{@link #GENERATED}: Hybrx, dagli scopi e dai numeri del modulo «Nuovo piano» ({@code PlanWriter},
 * {@code ProgrammeWriter}). {@link #SCHEDULES}: la settimana tipo dell'atleta, ogni giorno zero, una o due schede, ripetuta
 * fino alla fine ({@code PlanCalendar.writeSchedules}). Stessa tabella, stessa lista: cambia solo chi scrive le righe.
 */
public enum PlanKind {
    GENERATED,
    SCHEDULES
}
