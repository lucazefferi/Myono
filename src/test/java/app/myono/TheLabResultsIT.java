package app.myono;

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

import app.myono.dto.LabLine;
import app.myono.dto.LabReading;
import app.myono.model.Role;
import app.myono.repository.AccountResetRepository;
import app.myono.repository.LabRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;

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
                app.myono.model.AccountStatus.ACTIVE);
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
        assertThat(labs.edit(athlete, october, "Check-up autunno", null, false, null, false, null)).isTrue();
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
        assertThat(labs.consent(athlete)).get().extracting(LabRepository.Consent::on).isEqualTo(false);
        labs.coach(athlete, true, NOW);
        assertThat(labs.latestForTheCoach(athlete)).hasSize(1);
        labs.grant(athlete, NOW.plusSeconds(3600));
        assertThat(labs.consent(athlete)).get().extracting(LabRepository.Consent::grantedAt)
                .as("il secondo sì tiene il primo").isEqualTo(NOW);
    }

    @Test
    @DisplayName("il cancello: senza consenso non passa, spento non passa e quello che c'è resta, riacceso passa")
    void theGateFollowsTheSwitch() {
        assertThat(labs.saveUnderConsent(athlete, NOW)).isFalse();
        labs.grant(athlete, NOW);
        assertThat(labs.saveUnderConsent(athlete, NOW)).isTrue();
        report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina", "28", "30", "400"));

        // 29/11, Luca: «Se tolgo il consenso non devo più poter importare quei dati, ma non li sto cancellando».
        labs.coach(athlete, false, NOW);
        assertThat(labs.saveUnderConsent(athlete, NOW)).as("spento non si salva niente di nuovo").isFalse();
        assertThat(labs.reports(athlete)).as("quello che c'era resta").hasSize(1);
        labs.coach(athlete, true, NOW);
        assertThat(labs.saveUnderConsent(athlete, NOW)).isTrue();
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

    @Test
    @DisplayName("un «< 1,0» si salva con il suo segno e torna com'era")
    void aSignIsKept() throws Exception {
        labs.grant(athlete, NOW);
        UUID mine = report(athlete, LocalDate.of(2026, 9, 29), line("ferritin", "Ferritina", "28", "30", "400"));
        mvc.perform(post("/analisi/referto/" + mine + "/integra").with(user(who)).with(csrf())
                        .param("key", "cortisol").param("read", "CORTISOLO").param("name", "CORTISOLO")
                        .param("value", "< 1,0").param("unit", "ug/dl").param("low", "3,7").param("high", "19,4"))
                .andExpect(status().is3xxRedirection());
        LabLine cortisol = labs.ofReport(athlete, mine).stream().map(LabReading::line)
                .filter(l -> l.key().equals("cortisol")).findFirst().orElseThrow();
        assertThat(cortisol.qualifier()).isEqualTo("<");
        assertThat(cortisol.value()).isEqualByComparingTo("1");
        assertThat(cortisol.valueLabel(java.util.Locale.ITALIAN)).isEqualTo("< 1");
    }

    /**
     * Le chiavi salvate con le regole di prima (25/10): la V176 le rimette con quelle di oggi. Le stesse istruzioni del
     * file, eseguite di nuovo su righe scritte come le aveva scritte il codice di prima.
     */
    @Test
    @DisplayName("la V176 rimette a posto le chiavi salvate prima: glicata, urine, percentuali, piastrine, ormoni")
    void theOldKeysAreMended() throws Exception {
        UUID old = report(athlete, LocalDate.of(2025, 5, 26),
                keyed("hemoglobin", "HGB-Emoglobina", "15.7", "g/dl"),
                keyed("hemoglobin", "Emoglobina glicosilata", "4.8", "%"),
                keyed("hemoglobin", "Emoglobina glicosilata", "29", "mmol/mol"),
                keyed("hemoglobin", "Emoglobina", "0.06", "mg/dl"),
                keyed("neutrophils", "Neutrofili %", "56.4", "%"),
                keyed("neutrophils", "Neutrofili #", "3.35", "x10^3/ul"),
                keyed("x-monociti", "Monociti %", "13.9", "%"),
                keyed("x-monociti", "Monociti #", "0.83", "x10^3/ul"),
                keyed("platelets", "PIASTRINE", "230", "X10^3/ul"),
                keyed("platelets", "PDW-Distribuzione Piastrine", "13.4", "fl"),
                keyed("platelets", "MPV-Volume medio Piastrine", "10.8", "fl"),
                keyed("platelets", "P-LCR Distribuzione delle piastrine", "31.7", "%"),
                keyed("rdw", "RDW-SD Distribuzione Volume Eritrocitario", "41.4", "fl"),
                keyed("rdw", "RDW-CV Distribuzione Volume Eritrocitario(%)", "12", "%"),
                keyed("x-luteotropina-lh", "LUTEOTROPINA (LH)", "1.57", "mUI/ml"),
                keyed("x-granulociti-immaturi", "Granulociti immaturi %", "0.2", "%"));
        String migration = new String(getClass().getResourceAsStream(
                "/db/migration/V176__lab_values_keep_their_sign_and_key.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        for (String statement : migration.replaceAll("(?m)^\\s*--.*$", "").split(";")) {
            if (statement.strip().startsWith("UPDATE")) {
                jdbc.update(statement);
            }
        }
        assertThat(labs.ofReport(athlete, old)).extracting(r -> r.line().name() + "=" + r.line().key())
                .containsExactlyInAnyOrder("HGB-Emoglobina=hemoglobin", "Emoglobina glicosilata=hba1c",
                        "Emoglobina glicosilata=hba1c", "Emoglobina=urine-hemoglobin", "Neutrofili %=neutrophils-pct",
                        "Neutrofili #=neutrophils", "Monociti %=monocytes-pct", "Monociti #=monocytes",
                        "PIASTRINE=platelets", "PDW-Distribuzione Piastrine=pdw", "MPV-Volume medio Piastrine=mpv",
                        "P-LCR Distribuzione delle piastrine=p-lcr",
                        "RDW-SD Distribuzione Volume Eritrocitario=rdw-sd",
                        "RDW-CV Distribuzione Volume Eritrocitario(%)=rdw", "LUTEOTROPINA (LH)=lh",
                        "Granulociti immaturi %=x-granulociti-immaturi-pct");
        // E ogni chiave rimessa è quella che il codice di oggi darebbe allo stesso nome.
        for (LabReading reading : labs.ofReport(athlete, old)) {
            LabLine l = reading.line();
            assertThat(app.myono.model.LabAnalyte.keyOf(l.name(), l.unit(), l.key().startsWith("urine-"), ""))
                    .as(l.name()).isEqualTo(l.key());
        }
    }

    /**
     * Le tre bilirubine (30/10): la V186 rimette sulla diretta e sull'indiretta le righe che il modello aveva messo sulla
     * totale, e quelle con la chiave del nome. Luca: «Le mette tutte e tre in bilirubina indiretta e crea grafici sbagliati».
     */
    @Test
    @DisplayName("la V186 separa le tre bilirubine salvate sulla totale, e lascia la totale e le urine")
    void theThreeBilirubinsAreSeparated() throws Exception {
        UUID old = report(athlete, LocalDate.of(2025, 7, 25),
                keyed("bilirubin", "BILIRUBINEMIA DIRETTA", "0.21", "mg/dl"),
                keyed("bilirubin", "BILIRUBINEMIA INDIRETTA", "0.47", "mg/dl"),
                keyed("bilirubin", "BILIRUBINEMIA TOTALE", "0.68", "mg/dl"),
                keyed("x-bilirubina-diretta", "Bilirubina Diretta", "0.32", "mg/dL"),
                keyed("x-bilirubina-non-coniugata", "Bilirubina non coniugata", "0.42", "mg/dL"),
                keyed("x-bilirubinemia", "Bilirubinemia", "0.74", "mg/dL"),
                keyed("urine-bilirubin", "Bilirubina", "0.2", "mg/dl"));
        String migration = new String(getClass().getResourceAsStream(
                "/db/migration/V186__the_three_bilirubins.sql").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        for (String statement : migration.replaceAll("(?m)^\\s*--.*$", "").split(";")) {
            if (statement.strip().startsWith("UPDATE")) {
                jdbc.update(statement);
            }
        }
        assertThat(labs.ofReport(athlete, old)).extracting(r -> r.line().name() + "=" + r.line().key())
                .containsExactlyInAnyOrder("BILIRUBINEMIA DIRETTA=bilirubin-direct",
                        "BILIRUBINEMIA INDIRETTA=bilirubin-indirect", "BILIRUBINEMIA TOTALE=bilirubin",
                        "Bilirubina Diretta=bilirubin-direct", "Bilirubina non coniugata=bilirubin-indirect",
                        "Bilirubinemia=bilirubin", "Bilirubina=urine-bilirubin");
        for (LabReading reading : labs.ofReport(athlete, old)) {
            LabLine l = reading.line();
            assertThat(app.myono.model.LabAnalyte.keyOf(l.name(), l.unit(), l.key().startsWith("urine-"), ""))
                    .as(l.name()).isEqualTo(l.key());
        }
    }

    @Test
    @DisplayName("«Modifica» e la penna di un valore: la data dal calendario, un valore corretto ed eliminato; di un altro atleta no")
    void anEntryAndAValueAreEdited() throws Exception {
        labs.grant(athlete, NOW);
        UUID mine = report(athlete, LocalDate.of(2026, 10, 25), line("vitamin-d", "Vitamina D3 (25 OH)", "14.4", null, "20"),
                line("ferritin", "Ferritina", "28", "30", "400"));
        UUID theirs = report(stranger, LocalDate.of(2026, 10, 1), line("ferritin", "Ferritina", "300", "30", "400"));
        UUID vitamin = labs.ofReport(athlete, mine).stream().filter(r -> r.line().key().equals("vitamin-d")).findFirst()
                .orElseThrow().id();
        UUID ferritin = labs.ofReport(athlete, mine).stream().filter(r -> r.line().key().equals("ferritin")).findFirst()
                .orElseThrow().id();
        UUID strangers = labs.ofReport(stranger, theirs).get(0).id();

        mvc.perform(post("/analisi/referto/" + mine + "/modifica").with(user(who)).with(csrf())
                        .param("name", "Check-up").param("takenOn", "2025-05-26").param("lab", ""))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.report(athlete, mine)).get().satisfies(r -> {
            assertThat(r.takenOn()).isEqualTo(LocalDate.of(2025, 5, 26));
            assertThat(r.lab()).as("vuoto si toglie").isNull();
        });
        mvc.perform(post("/analisi/referto/" + mine + "/modifica").with(user(who)).with(csrf())
                        .param("name", "Check-up").param("takenOn", "2025-05-26").param("lab", "")
                        .param("notes", "Dopo la maratona.\nStanco."))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.report(athlete, mine)).get().extracting(r -> r.notes()).isEqualTo("Dopo la maratona.\nStanco.");
        mvc.perform(post("/analisi/referto/" + mine + "/nome").with(user(who)).with(csrf()).param("name", "Solo il nome"))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.report(athlete, mine)).get().satisfies(r -> {
            assertThat(r.name()).isEqualTo("Solo il nome");
            assertThat(r.takenOn()).as("il modulo di prima non la manda: resta").isEqualTo(LocalDate.of(2025, 5, 26));
            assertThat(r.notes()).as("e nemmeno gli appunti: restano").isEqualTo("Dopo la maratona.\nStanco.");
        });

        mvc.perform(post("/analisi/referto/" + mine + "/valore/" + vitamin).with(user(who)).with(csrf())
                        .param("name", "Vitamina D3 (25 OH)").param("value", "14,4").param("unit", "ng/mL")
                        .param("low", "30").param("high", "100"))
                .andExpect(status().is3xxRedirection());
        LabLine fixed = labs.ofReport(athlete, mine).stream().map(LabReading::line)
                .filter(l -> l.key().equals("vitamin-d")).findFirst().orElseThrow();
        assertThat(fixed.refLow()).isEqualByComparingTo("30");
        assertThat(fixed.flag()).isEqualTo(LabLine.Flag.LOW);

        mvc.perform(post("/analisi/referto/" + mine + "/valore/" + ferritin + "/elimina").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(labs.ofReport(athlete, mine)).extracting(r -> r.line().key()).containsExactly("vitamin-d");

        mvc.perform(post("/analisi/referto/" + mine + "/valore/" + strangers).with(user(who)).with(csrf())
                        .param("name", "Ferritina").param("value", "1"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/analisi/referto/" + theirs + "/valore/" + strangers + "/elimina").with(user(who)).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(labs.updateValue(athlete, theirs, strangers, line("ferritin", "Ferritina", "1", null, null))).isFalse();
        assertThat(labs.deleteValue(athlete, theirs, strangers)).isFalse();
        assertThat(labs.ofReport(stranger, theirs)).singleElement()
                .satisfies(r -> assertThat(r.line().value()).isEqualByComparingTo("300"));
        mvc.perform(get("/analisi/referto/" + mine).param("valore", vitamin.toString()).with(user(who)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Elimina questo valore")));
    }

    @Test
    @DisplayName("ogni esame dell'atleta con il nome del prelievo più recente, e niente di un altro")
    void everyAnalyteWithItsLatestName() {
        report(athlete, LocalDate.of(2026, 3, 15), line("ferritin", "FERRITINA", "62", "30", "400"));
        report(athlete, LocalDate.of(2026, 10, 21), line("ferritin", "Ferritina sierica", "28", "30", "400"),
                line("hemoglobin", "Emoglobina (Hb)", "14.2", "13", "17"));
        report(stranger, LocalDate.of(2026, 10, 24), line("cortisol", "Cortisolo", "10", null, null));
        assertThat(labs.latestNames(athlete)).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                "ferritin", "Ferritina sierica", "hemoglobin", "Emoglobina (Hb)"));
    }

    private static LabLine keyed(String key, String name, String value, String unit) {
        return new LabLine(key, name, new BigDecimal(value), unit, null, null);
    }
}
