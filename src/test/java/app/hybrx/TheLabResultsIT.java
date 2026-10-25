package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.hybrx.dto.LabLine;
import app.hybrx.dto.LabReading;
import app.hybrx.model.Role;
import app.hybrx.repository.AccountResetRepository;
import app.hybrx.repository.LabRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;

/**
 * Le analisi su PostgreSQL (V174, 25/10): i valori si scrivono in due istruzioni, le voci contano i loro valori e quelli
 * fuori dal riferimento, l'ultimo di ogni esame esce con {@code DISTINCT ON}, lo storico dal più recente, il coach li
 * vede solo con l'interruttore acceso, una voce di un altro atleta non si apre, non si rinomina e non si toglie, e
 * ritirare il consenso porta via tutto.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class TheLabResultsIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.parse("2026-10-25T08:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LabRepository labs;
    @Autowired private AccountResetRepository reset;

    private UUID athlete;
    private UUID stranger;
    private CurrentUserPrincipal who;

    @BeforeEach
    void twoAthletes() {
        athlete = ItUsers.insert(jdbc, "analisi");
        stranger = ItUsers.insert(jdbc, "analisi-altro");
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome', onboarding_done_at = now() WHERE id IN (?, ?)",
                athlete, stranger);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x",
                app.hybrx.model.AccountStatus.ACTIVE);
    }

    private static LabLine line(String key, String name, String value, String low, String high) {
        return new LabLine(key, name, new BigDecimal(value), "ng/mL", low == null ? null : new BigDecimal(low),
                high == null ? null : new BigDecimal(high));
    }

    private UUID report(UUID who, LocalDate on, LabLine... lines) {
        UUID id = UUID.randomUUID();
        labs.insert(id, who, "Analisi del " + on, on, "Analisi Verona",
                java.util.Arrays.stream(lines).map(l -> UUID.randomUUID()).toList(), List.of(lines));
        return id;
    }

    @Test
    @DisplayName("le voci con i loro conti, l'ultimo valore di ogni esame, lo storico dal più recente, i NUMERIC decimali")
    void theLatestAndTheHistory() {
        report(athlete, LocalDate.of(2026, 3, 15), line("ferritin", "Ferritina", "62", "30", "400"));
        UUID october = report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"),
                line("hemoglobin", "Emoglobina", "14.2", "13.5", "17.5"), line("x-omocisteina", "Omocisteina", "11", null, null));
        report(stranger, LocalDate.of(2026, 10, 24), line("ferritin", "Ferritina", "300", "30", "400"));
        labs.grant(athlete, NOW);

        List<LabReading> latest = labs.latestForTheCoach(athlete);
        assertThat(latest).extracting(r -> r.line().key())
                .containsExactlyInAnyOrder("ferritin", "hemoglobin", "x-omocisteina");
        LabReading ferritin = latest.stream().filter(r -> r.line().key().equals("ferritin")).findFirst().orElseThrow();
        assertThat(ferritin.takenOn()).isEqualTo(LocalDate.of(2026, 10, 21));
        assertThat(ferritin.line().value()).isEqualByComparingTo("28");
        assertThat(ferritin.line().flag()).isEqualTo(LabLine.Flag.LOW);
        assertThat(latest.stream().filter(r -> r.line().key().equals("x-omocisteina")).findFirst().orElseThrow()
                .line().refLow()).isNull();

        assertThat(labs.history(athlete, "ferritin")).extracting(r -> r.line().value().stripTrailingZeros().toPlainString())
                .as("dal più recente, e solo i suoi").containsExactly("28", "62");
        assertThat(labs.reports(athlete)).extracting(r -> r.values()).containsExactly(3, 1);
        assertThat(labs.reports(athlete)).extracting(r -> r.outside()).as("la ferritina a 28 è sotto 30")
                .containsExactly(1, 0);
        assertThat(labs.report(athlete, october)).get().extracting(r -> r.name()).isEqualTo("Analisi del 2026-10-21");
        assertThat(labs.rename(athlete, october, "Check-up autunno")).isTrue();
        assertThat(labs.reports(athlete).get(0).name()).isEqualTo("Check-up autunno");
        assertThat(labs.ofReport(athlete, october)).hasSize(3);
    }

    @Test
    @DisplayName("il coach li vede solo con il consenso e l'interruttore acceso")
    void theCoachSeesThemOnlyWhenAllowed() {
        report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"));
        assertThat(labs.latestForTheCoach(athlete)).as("senza consenso, niente").isEmpty();
        labs.grant(athlete, NOW);
        assertThat(labs.latestForTheCoach(athlete)).hasSize(1);
        labs.coach(athlete, false, NOW);
        assertThat(labs.latestForTheCoach(athlete)).as("spento, niente").isEmpty();
        assertThat(labs.consent(athlete)).get().extracting(LabRepository.Consent::toTheCoach).isEqualTo(false);
        labs.coach(athlete, true, NOW);
        assertThat(labs.latestForTheCoach(athlete)).hasSize(1);
        labs.grant(athlete, NOW.plusSeconds(3600));
        assertThat(labs.consent(athlete)).get().extracting(LabRepository.Consent::grantedAt)
                .as("il secondo sì tiene il primo").isEqualTo(NOW);
    }

    @Test
    @DisplayName("il cancello: senza consenso non passa, dopo il ritiro non passa, e il ritiro porta via tutto")
    void theGateAndTheWithdrawal() {
        assertThat(labs.saveUnderConsent(athlete, NOW)).isFalse();
        labs.grant(athlete, NOW);
        assertThat(labs.saveUnderConsent(athlete, NOW)).isTrue();
        report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"));
        report(stranger, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"));

        assertThat(labs.withdraw(athlete)).isEqualTo(3);
        assertThat(labs.saveUnderConsent(athlete, NOW)).isFalse();
        assertThat(labs.reports(athlete)).isEmpty();
        assertThat(labs.reports(stranger)).as("l'altro atleta non si tocca").hasSize(1);
    }

    @Test
    @DisplayName("«Ricomincia da zero» porta via le analisi e il loro consenso")
    void theResetTakesThem() {
        labs.grant(athlete, NOW);
        report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"));
        reset.deleteRecordedDataOf(athlete);
        assertThat(labs.consent(athlete)).isEmpty();
        assertThat(labs.reports(athlete)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lab_values WHERE user_id = ?", Integer.class, athlete))
                .isZero();
    }

    @Test
    @DisplayName("una voce di un altro atleta: non si apre, non si rinomina, non si toglie; le pagine si rendono")
    void anotherAthletesReportStaysTheirs() throws Exception {
        UUID theirs = report(stranger, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "300", "30", "400"));
        UUID mine = report(athlete, LocalDate.of(2026, 10, 20), line("ferritin", "Ferritina", "28", "30", "400"));

        mvc.perform(get("/analisi").with(user(who))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Analisi del 2026-10-20")));
        mvc.perform(get("/analisi/referto/" + mine).with(user(who))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Min 30 · Max 400 · basso")));
        mvc.perform(get("/analisi/referto/" + theirs).with(user(who))).andExpect(status().isNotFound());
        mvc.perform(get("/analisi/referto/non-un-id").with(user(who))).andExpect(status().isNotFound());

        mvc.perform(post("/analisi/referto/" + theirs + "/nome").param("name", "Mio").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/analisi/referto/" + theirs + "/elimina").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.reports(stranger)).singleElement().extracting(r -> r.name()).isEqualTo("Analisi del 2026-10-21");

        mvc.perform(get("/analisi/ferritin").with(user(who))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Riferimento del laboratorio")));
        mvc.perform(get("/analisi/x-niente").with(user(who))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("il foglio salva sul database vero, con la virgola, sotto il consenso")
    void theSheetSaves() throws Exception {
        labs.grant(athlete, NOW);
        mvc.perform(post("/analisi").with(user(who)).with(csrf())
                        .param("reportName", "Check-up autunno").param("takenOn", "2026-10-21").param("lab", "Analisi Verona")
                        .param("key", "").param("read", "Emoglobina").param("name", "Emoglobina")
                        .param("value", "14,2").param("unit", "g/dL").param("low", "13,5").param("high", "17,5"))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.reports(athlete)).singleElement().extracting(r -> r.name()).isEqualTo("Check-up autunno");
        assertThat(labs.latestForTheCoach(athlete)).singleElement()
                .satisfies(r -> assertThat(r.line().value()).isEqualByComparingTo("14.2"))
                .satisfies(r -> assertThat(r.line().key()).isEqualTo("hemoglobin"));
    }

    /**
     * «+ Integra referto» (25/10): i valori nuovi si aggiungono alla voce, un esame che c'era è sostituito, e una voce di
     * un altro atleta non si integra - né dal repository né dalla pagina.
     */
    @Test
    @DisplayName("integrare una voce: si aggiunge, lo stesso esame si sostituisce, quella di un altro atleta no")
    void anEntryIsAddedTo() throws Exception {
        labs.grant(athlete, NOW);
        UUID mine = report(athlete, LocalDate.of(2026, 9, 29), line("ferritin", "Ferritina", "28", "30", "400"),
                line("hemoglobin", "Emoglobina", "17", "14", "18"));
        UUID theirs = report(stranger, LocalDate.of(2026, 9, 29), line("ferritin", "Ferritina", "300", "30", "400"));

        mvc.perform(post("/analisi/referto/" + mine + "/integra").with(user(who)).with(csrf())
                        .param("key", "").param("read", "").param("name", "Ferritina sierica")
                        .param("value", "31").param("unit", "ng/mL").param("low", "30").param("high", "400")
                        .param("key", "").param("read", "").param("name", "Testosterone")
                        .param("value", "14,11").param("unit", "nmol/L").param("low", "8,64").param("high", "29")
                        .param("key", "").param("read", "").param("name", "")
                        .param("value", "").param("unit", "").param("low", "").param("high", ""))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.ofReport(athlete, mine)).extracting(r -> r.line().key() + "=" + r.line().value().stripTrailingZeros()
                        .toPlainString())
                .as("la ferritina sostituita, il testosterone aggiunto, l'emoglobina com'era, la riga vuota no")
                .containsExactlyInAnyOrder("hemoglobin=17", "ferritin=31", "testosterone=14.11");
        assertThat(labs.reports(athlete).get(0).values()).isEqualTo(3);

        assertThat(labs.append(theirs, athlete, List.of(UUID.randomUUID()),
                List.of(line("ferritin", "Ferritina", "1", null, null)))).isFalse();
        mvc.perform(post("/analisi/referto/" + theirs + "/integra").with(user(who)).with(csrf())
                        .param("key", "").param("read", "").param("name", "Ferritina").param("value", "1")
                        .param("unit", "").param("low", "").param("high", ""))
                .andExpect(status().isNotFound());
        mvc.perform(post("/analisi/referto/" + theirs + "/riga").with(user(who)).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(labs.ofReport(stranger, theirs)).singleElement()
                .satisfies(r -> assertThat(r.line().value()).isEqualByComparingTo("300"));

        mvc.perform(get("/analisi/referto/" + mine).param("amano", "true").with(user(who)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("+ Un altro esame")));
    }
}
