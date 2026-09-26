package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un foglio che il server manda aperto arriva con la testa sotto la barra in alto, non dietro.</b>
 *
 * <p>Senza script un foglio aperto da un parametro ({@code ?pasto}, {@code ?pesa}, {@code ?correggi=id}…) è un
 * pannello nel flusso, e l'indirizzo porta alla sua ancora: il browser mette il bordo del foglio a y=0, e la
 * barra in alto, appiccicata e alta 69 punti, copriva l'occhiello, il titolo e la X - l'unico modo di
 * chiuderlo. Misurato col dito a 360 e 390 (verifica del browser del taglio 6, D1, 26/09): 16 casi su 16,
 * {@code elementFromPoint} al centro della X non restituiva la X. Le sezioni con un id ne erano già fuori
 * ({@code section[id]}, 90 punti); i fogli no.
 *
 * <p>Chiesto alla cascata, per ogni foglio con un id, senza script (dove l'ancora conta) e con.
 */
class ASheetOpenedByTheServerStartsBelowTheBarTest {

    @Test
    @DisplayName("ogni foglio con un id si ferma sotto la barra in alto quando l'indirizzo lo nomina")
    void theHeadIsNotUnderTheBar() throws IOException {
        Cascade css = Cascade.app();
        for (String sheet : List.of("dialog#pasto.checkin-dialog[id][open]", "dialog#pesa.checkin-dialog[id][open]",
                "dialog#obiettivi.checkin-dialog[id][open]", "dialog#scheda.checkin-dialog[id][open]",
                "dialog#fix-1.checkin-dialog[id][open]", "dialog#promemoria.checkin-dialog[id][open]")) {
            for (Cascade.Context where : List.of(Cascade.Context.PHONE_WITHOUT_SCRIPT, Cascade.Context.PHONE)) {
                Cascade.Winner margin = css.winner(Cascade.chain("html", "body", "main.app-shell", sheet),
                        "scroll-margin-top", where);
                assertThat(margin).as(sheet + ": nessuno scarto, la testa finisce sotto la barra").isNotNull();
                assertThat(Cascade.px(margin)).as(sheet).isGreaterThanOrEqualTo(80);
            }
        }
    }
}
