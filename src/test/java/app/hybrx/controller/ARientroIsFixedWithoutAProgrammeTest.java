package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.CycleView;
import app.hybrx.model.RaceGoal;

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
 *
 * <p>Dal 25/09 questa strada la prende solo chi non ha lo script: con lo script, rientro, intervento
 * e altro hanno il solo «Fissa la data», che manda il foglio a {@code POST /events}. Senza script i
 * comandi visibili sono due, «Fissa la data» e «Costruisci il programma», per ogni tipo: chi preme il
 * secondo su un rientro arriva qui, e il server deve fare la cosa giusta lo stesso.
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
        return send(new EventSheetPost(THE_DAY).kind(kind).title("Rientro dal menisco"));
    }

    private String send(EventSheetPost sheet) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));
        when(cycles.open(any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(Optional.of(new CycleView(RaceGoal.HYROX, "13 dicembre 2026")));
        return sheet.sendTo(new ProgrammeController(programme, cycles, athlete, currentUser, planned,
                events, mock(app.hybrx.service.AthleteResultService.class), words, new app.hybrx.util.RateLimiter(), 30), redirect);
    }

    @Test
    @DisplayName("un rientro si segna, e nessun blocco si apre")
    void aReturnIsMarkedAndNothingIsOpened() {
        String where = open("RETURN");

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.RETURN, "Rientro dal menisco", null,
                SportType.RUNNING, null, null);
        verify(cycles, never()).open(any(), any(), any(), any(), any(), any(), any(),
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
     * finirebbe disegnata nella striscia della settimana come se ci fosse da allenarsi. Anche quando
     * arriva: senza script la piega mostra la disciplina per ogni tipo.
     */
    @Test
    @DisplayName("un intervento si segna senza disciplina, anche se ne arriva una")
    void surgeryIsMarkedWithoutADiscipline() {
        send(new EventSheetPost(THE_DAY).kind("SURGERY").title("Rientro dal menisco")
                .sport("RUNNING"));

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.SURGERY, "Rientro dal menisco", null,
                null, null, null);
        verify(cycles, never()).open(any(), any(), any(), any(), any(), any(), any(),
                anyBoolean());
    }

    /** La nota e la disciplina scelte nella piega arrivano anche su una data senza programma. */
    @Test
    @DisplayName("un rientro tiene la sua nota e la sua disciplina")
    void aReturnKeepsItsDetails() {
        send(new EventSheetPost(THE_DAY).kind("RETURN").title("Rientro").sport("SWIMMING")
                .note("dopo il gesso"));

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.RETURN, "Rientro", "dopo il gesso",
                SportType.SWIMMING, null, null);
    }

    /**
     * <b>Un rientro che non si riesce a scrivere torna nel foglio</b>, con la frase del foglio di
     * {@code /events}: e' lo stesso passo 1, e lo stesso rifiuto. Prima finiva in
     * {@code programmeError}, un errore della pagina sopra a un foglio chiuso, e il foglio - dove si
     * corregge - non si riapriva.
     */
    @Test
    @DisplayName("un rientro che non si scrive riapre il foglio con l'errore dentro")
    void aReturnThatCannotBeWrittenReopensTheSheet() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());

        String where = new EventSheetPost(THE_DAY).kind("RETURN").title("Rientro").sendTo(
                new ProgrammeController(programme, cycles, athlete, currentUser, planned, events,
                        mock(app.hybrx.service.AthleteResultService.class), words,
                        new app.hybrx.util.RateLimiter(), 30), redirect);

        assertThat(where).isEqualTo("redirect:/programma");
        assertThat(redirect.getFlashAttributes().get("eventError"))
                .isEqualTo("event.error.incomplete");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("programmeError")
                .doesNotContainKey("successKey");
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

        verify(cycles).open(eq(ATHLETE), any(), eq(THE_DAY), any(), any(), any(), any(),
                anyBoolean());
        assertThat(where).isEqualTo("redirect:/programma");
    }

    /**
     * <b>Assente vuol dire gara</b>, e non «altro» come in {@link EventKind#from(String)}. Il foglio
     * il tipo lo manda sempre - cinque pastiglie, una gia' scelta - quindi una richiesta senza il
     * campo e' una richiesta scritta a mano: e mandata a questo indirizzo, chiede un programma.
     */
    @Test
    @DisplayName("una richiesta scritta a mano senza il tipo apre il programma")
    void aRequestWithoutTheFieldStillOpensTheProgramme() {
        open(null);

        verify(cycles).open(eq(ATHLETE), any(), eq(THE_DAY), any(), any(), any(), any(),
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
        when(words.getMessage(eq("event.kind.return"), any(), any(String.class), any(Locale.class)))
                .thenReturn("Rientro");

        send(new EventSheetPost(THE_DAY).kind("RETURN").title("  ").withoutTheProgramme());

        verify(events).markOnce(ATHLETE, THE_DAY, EventKind.RETURN, "Rientro", null,
                SportType.RUNNING, null, null);
    }

    /**
     * <b>La regola sta in un posto solo.</b> Lo script sceglie i passi leggendo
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
        int block = script.indexOf("function conProgramma(form)");
        assertThat(block).as("la funzione che dice se il tipo scelto ha un programma")
                .isGreaterThan(0);
        String body = script.substring(block, script.indexOf("\n  }", block));
        assertThat(body)
                .as("lo script legge l'elenco, non lo conosce")
                .contains("getAttribute('data-plan-kinds')")
                .doesNotContain("'RETURN'")
                .doesNotContain("'SURGERY'");

        String sheet = read(Path.of("src/main/resources/templates/fragments/athlete-events.html"))
                .replaceAll("(?s)<!--.*?-->", "");
        assertThat(sheet)
                .as("e il foglio glielo porta")
                .contains("data-plan-kinds=${planKinds}")
                .as("i passi del programma restano nel markup, e solo dove il server li ha chiesti")
                .contains("<th:block th:if=\"${planSteps}\">");
        int steps = sheet.indexOf("<th:block th:if=\"${planSteps}\">");
        assertThat(sheet.indexOf("data-event-step=\"2\""))
                .as("il passo 2 sta dentro quella condizione")
                .isGreaterThan(steps);
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
