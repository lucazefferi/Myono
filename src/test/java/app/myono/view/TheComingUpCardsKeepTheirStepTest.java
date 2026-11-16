package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Fra le carte di «In programma» lo stesso spazio, anche fra la seduta in cima e quella del giorno dopo</b> (Luca, 16/11,
 * con la cattura della Home su iPhone, in Galassia): «Domani · Corsa · Ripetute» e «Mercoledì · Palestra» si toccavano, mentre
 * fra «Check-up giornaliero» e «Domani» lo spazio c'era. I due giorni sono due {@code .week-plan-day} dentro a
 * {@code .week-today} ({@code DayPlan.after}, la carta del giorno dopo sotto quella in cima): ognuno è una colonna con il suo
 * passo fra le carte, e la carta perde il suo margine ({@code .week-plan-day > .card}), ma il contenitore dei due giorni era
 * un blocco senza passo, e fra un giorno e l'altro non restava niente.
 *
 * <p>Chiesto alla cascata, sulle catene vere della Home, perché una regola scritta dopo con un altro selettore può battere
 * quella giusta. Il passo dentro a un giorno solo ({@code .week-plan-day}, con il radio della settimana come fratello) la
 * cascata non lo sa valutare, e nemmeno il margine di una carta (le regole {@code :where(.card h3 + ul, ...)} sul suo
 * contenuto): qui si chiedono il passo dal check-up al primo giorno e quello da un giorno all'altro, che è il pezzo mancato.
 */
class TheComingUpCardsKeepTheirStepTest {

    private static final String BOX = "section#in-programma.card.coming-up-box";

    private static final Pattern VAR = Pattern.compile("^var\\((--[\\w-]+)(?:,\\s*([^)]+))?\\)$");

    /** Il valore in punti, con le proprietà personalizzate sciolte dalla catena (come fa il browser). */
    private static Integer points(Cascade css, List<Cascade.El> chain, Cascade.Winner winner) {
        if (winner == null) {
            return null;
        }
        Matcher var = VAR.matcher(winner.value());
        if (!var.matches()) {
            return Cascade.px(winner);
        }
        Cascade.Winner custom = css.inherited(chain, var.group(1), Cascade.Context.PHONE);
        if (custom == null) {
            return var.group(2) == null ? null : Cascade.px(new Cascade.Winner(var.group(2).trim(), winner.selector(), ""));
        }
        return points(css, chain, custom);
    }

    private static List<Cascade.El> inTheBox(String... below) {
        List<String> specs = new ArrayList<>(List.of("html", "body", "main.app-shell", BOX));
        specs.addAll(List.of(below));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    @Test
    @DisplayName("il giorno dopo sta a 16 punti dalla seduta in cima, come le altre carte della scheda")
    void theNextDayKeepsTheStep() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> days = inTheBox("div.week-today");

        assertThat(points(css, days, css.winner(days, "margin-top", Cascade.Context.PHONE)))
                .as("dal check-up al primo giorno, lo spazio che c'era già").isEqualTo(16);

        Cascade.Winner display = css.winner(days, "display", Cascade.Context.PHONE);
        assertThat(display).as("i due giorni, quello in cima e quello dopo, stanno in una colonna con un passo").isNotNull();
        assertThat(display.value()).as("vince «%s»", display.selector()).isEqualTo("flex");
        assertThat(css.winner(days, "flex-direction", Cascade.Context.PHONE).value()).isEqualTo("column");
        Cascade.Winner gap = css.winner(days, "gap", Cascade.Context.PHONE);
        assertThat(points(css, days, gap)).as("il passo fra un giorno e l'altro (vince «%s»)", gap == null ? null : gap.selector())
                .isEqualTo(16);

        List<Cascade.El> day = inTheBox("div.week-today", "div.week-plan-day");
        Integer dayMargin = points(css, day, css.winner(day, "margin-top", Cascade.Context.PHONE));
        assertThat(dayMargin == null ? 0 : dayMargin).as("un giorno non aggiunge un margine suo al passo").isZero();
    }
}
