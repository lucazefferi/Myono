package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.EventKind;
import app.hybrx.model.Role;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Un rientro, un intervento o «altro» si fissano e basta: nessun programma.
 *
 * <p><b>Chiesto così:</b> <i>"l'utente deve anche potersi preparare per un rientro nella corsa, un
 * intervento o qualsiasi altra cosa, quindi aggiungi queste opzioni anche lì"</i> — cioè i cinque
 * valori di {@link EventKind}, nel modulo che adesso si chiama <i>«Fissa una gara o un evento»</i>.
 *
 * <p><b>E non tutte aprono dodici settimane.</b> {@link EventKind#deservesAPlan()} lo dice da prima
 * di questo modulo, con la sua ragione accanto: un intervento è una data <em>da cui</em> ci si
 * allontana e un rientro un punto da cui si riparte piano, e <i>«offrire dodici settimane di
 * preparazione a chi ha appena segnato un'operazione è il tipo di domanda che fa chiudere
 * l'applicazione»</i>. Quindi su quei tre il modulo fa una cosa sola: segna la data.
 *
 * <p>Le due cose che si possono perdere in silenzio, e che questa classe tiene ferme: che a
 * decidere sia il <b>server</b> e non cosa era visibile sullo schermo — i campi del programma
 * restano nel markup e li nasconde lo script, quindi arrivano comunque in una richiesta senza
 * JavaScript — e che la regola sia scritta <b>una volta sola</b>, in {@code deservesAPlan()}, da
 * dove esce anche l'elenco che lo script legge.
 */
class ARientroIsFixedWithoutAProgrammeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 19);
    private static final LocalDate THE_DAY = LocalDate.of(2026, 12, 13);

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final MacroCycleService cycles = mock(MacroCycleService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final MessageSource words = mock(MessageSource.class);

    private final RedirectAttributes redirect = new RedirectAttributesModelMap();

    /**
     * Il modulo completo, com'è senza script: il tipo scelto, e <b>tutti</b> i campi del programma
     * compilati. È il caso che conta — se a decidere fosse cosa era acceso sullo schermo, una
     * richiesta così aprirebbe dodici settimane verso un'operazione.
     */
    private String open(String kind) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(events.markOnce(any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));
        return new ProgrammeController(programme, cycles, athlete, currentUser, planned, events,
                mock(app.hybrx.service.AthleteResultService.class), words)
                .open("hyrox", kind, THE_DAY, (short) 5, "30", 4, 45, null, "Rientro dal menisco",
                        null, null, redirect);
    }

    @Test
    @DisplayName("un rientro si segna, e nessun blocco si apre")
    void aReturnIsMarkedAndNothingIsOpened() {
        String where = open("RETURN");

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.RETURN, "Rientro dal menisco",
                SportType.RUNNING);
        verify(cycles, never()).open(any(), any(), any(), any(), any(), any(), any(), any(),
                anyBoolean());
        assertThat(where)
                .as("si torna al recap, dove la data appena fissata e' una delle righe")
                .isEqualTo("redirect:/programma#gare");
        assertThat(redirect.getFlashAttributes().get("successKey"))
                .as("e lo dice: la conferma e' la riga che compare, piu' una frase")
                .isEqualTo("programme.marked");
    }

    /**
     * Un intervento non è <em>di</em> una disciplina: {@link EventKind#hasDiscipline()} dice tre su
     * cinque, e obbligarne una su un'operazione al menisco vorrebbe dire inventarla — e quella
     * finirebbe disegnata nella striscia della settimana come se ci fosse da allenarsi.
     */
    @Test
    @DisplayName("un intervento si segna senza disciplina")
    void surgeryIsMarkedWithoutADiscipline() {
        open("SURGERY");

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.SURGERY, "Rientro dal menisco", null);
        verify(cycles, never()).open(any(), any(), any(), any(), any(), any(), any(), any(),
                anyBoolean());
    }

    /**
     * <b>Una gara apre ancora il programma</b>, ed è metà del valore di questa classe: una regola che
     * blocca è facile da scrivere troppo larga, e il modo in cui ci si accorge è che smette di
     * funzionare anche quello che funzionava.
     */
    @Test
    @DisplayName("una gara apre il programma come prima")
    void aRaceStillOpensTheProgramme() {
        String where = open("RACE");

        verify(cycles).open(eq(ATHLETE), any(), eq(THE_DAY), any(), any(), any(), any(), any(),
                anyBoolean());
        assertThat(where).isEqualTo("redirect:/programma");
    }

    /**
     * <b>Assente vuol dire gara</b>, e non «altro» come in {@link EventKind#from(String)}: questo è
     * il modulo delle preparazioni, e una richiesta senza il campo è una richiesta scritta prima che
     * il campo esistesse. Il ripiego giusto è quello che faceva allora — senza, un segnalibro vecchio
     * smetterebbe di aprire il programma e nessuno saprebbe perché.
     */
    @Test
    @DisplayName("una richiesta senza il campo apre il programma, come faceva prima")
    void aRequestWithoutTheFieldStillOpensTheProgramme() {
        open(null);

        verify(cycles).open(eq(ATHLETE), any(), eq(THE_DAY), any(), any(), any(), any(), any(),
                anyBoolean());
    }

    /**
     * Senza un nome la data non si scrive affatto — {@code markOnce} la rifiuta — quindi il ripiego
     * è il tipo stesso. «Rientro» non è un bel nome e non deve esserlo: è un nome che si corregge in
     * un tocco dalla riga stessa, e vale infinitamente più di una data non segnata.
     */
    @Test
    @DisplayName("senza nome, la data prende il nome del suo tipo")
    void withoutANameTheKindNamesIt() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(events.markOnce(any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));
        when(words.getMessage(eq("event.kind.return"), any(), any(String.class), any(Locale.class)))
                .thenReturn("Rientro");

        new ProgrammeController(programme, cycles, athlete, currentUser, planned, events, mock(app.hybrx.service.AthleteResultService.class), words)
                .open(null, "RETURN", THE_DAY, null, null, null, null, null, "  ", null, null,
                        redirect);

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.RETURN, "Rientro", SportType.RUNNING);
    }

    /**
     * <b>La regola sta in un posto solo.</b> Lo script nasconde i campi del programma leggendo
     * {@code data-plan-kinds}, e quell'elenco lo scrive il controller filtrando
     * {@code deservesAPlan()}: un elenco battuto a mano dentro {@code app.js} sarebbe la metà che il
     * giorno in cui la regola cambia resta indietro — ed è già successo in questo file, dove il
     * blocco della disciplina porta ancora la sua copia di {@code hasDiscipline()}.
     */
    @Test
    @DisplayName("quali tipi aprono un programma lo dice Java, non lo script")
    void theRuleIsWrittenOnceInJava() throws IOException {
        String controller = read(
                Path.of("src/main/java/app/hybrx/controller/ProgrammeController.java"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(controller)
                .as("l'elenco esce da deservesAPlan(), non da una lista scritta a mano")
                .contains("EventKind::deservesAPlan")
                .contains("model.addAttribute(\"planKinds\"");

        // Senza commenti, e ristretto alla funzione che decide: il blocco qui accanto spiega per
        // iscritto che l'elenco NON si scrive a mano, e una grep sul testo intero troverebbe la
        // spiegazione al posto del codice. E' la trappola che questo repository ha gia' pagato dieci
        // volte, e morde piu' forte proprio sulle verifiche di assenza come le due qui sotto.
        String script = read(Path.of("src/main/resources/static/js/app.js"))
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//[^\n]*", "");
        int block = script.indexOf("function aggiorna(tipo)");
        assertThat(block).as("il blocco che nasconde i campi del programma").isGreaterThan(0);
        String body = script.substring(block, script.indexOf("})();", block));
        assertThat(body)
                .as("lo script legge l'elenco, non lo conosce")
                .contains("getAttribute('data-plan-kinds')")
                .doesNotContain("'RETURN'")
                .doesNotContain("'SURGERY'");

        String page = read(Path.of("src/main/resources/templates/training/programme.html"))
                .replaceAll("(?s)<!--.*?-->", "");
        assertThat(page)
                .as("e il modulo glielo porta")
                .contains("th:attr=\"data-plan-kinds=${planKinds}\"")
                .as("i campi del programma restano nel markup: senza script si vedono e funzionano")
                .contains("<div data-programme-plan-fields>");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
