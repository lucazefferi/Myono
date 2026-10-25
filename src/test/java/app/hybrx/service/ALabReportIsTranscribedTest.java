package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.TestJson;
import app.hybrx.dto.LabDraft;
import app.hybrx.dto.LabLine;

/**
 * La risposta del modello a un referto diventa quello che il foglio mostra (25/10): solo le righe con un nome e un
 * numero, le chiavi decise dal server, e niente che sollevi su una risposta che non si legge.
 */
class ALabReportIsTranscribedTest {

    @Test
    @DisplayName("le righe con nome e numero, i numeri anche come testo con la virgola, la chiave di Java prima")
    void theRowsWithANameAndANumberArrive() {
        LabDraft draft = LabVisionService.parse(TestJson.mapper(), """
                ```json
                {"takenOn":"2026-10-21","lab":"Laboratorio Analisi Verona","values":[
                  {"name":"FERRITINA","key":"iron","value":28,"unit":"ng/mL","refLow":30,"refHigh":400},
                  {"name":"Emoglobina","key":"","value":"14,2","unit":"g/dL","refLow":"13,5","refHigh":"17,5"},
                  {"name":"Colesterolo totale","key":"cholesterol","value":212,"unit":"mg/dL","refLow":null,"refHigh":200},
                  {"name":"Omocisteina","key":"vitamin-z","value":11,"unit":"µmol/L"},
                  {"name":"Glucosio urine","value":"assente"},
                  {"name":"","value":5},
                  {"name":"Sodio","value":-140}
                ]}
                ```""");

        assertThat(draft.takenOn()).hasToString("2026-10-21");
        assertThat(draft.lab()).isEqualTo("Laboratorio Analisi Verona");
        assertThat(draft.lines()).extracting(LabLine::key)
                .as("la ferritina è ferritina anche se il modello dice ferro; una chiave inventata non vale")
                .containsExactly("ferritin", "hemoglobin", "cholesterol", "x-omocisteina");
        assertThat(draft.lines().get(1).value()).isEqualByComparingTo("14.2");
        assertThat(draft.lines().get(2).refLow()).isNull();
        assertThat(draft.lines().get(2).flag()).isEqualTo(LabLine.Flag.HIGH);
    }

    @Test
    @DisplayName("un foglio che non è un referto, una risposta rotta, una data nel futuro: niente, senza sollevare")
    void whatCannotBeReadIsNothing() {
        assertThat(LabVisionService.parse(TestJson.mapper(), "{\"values\":[]}").isEmpty()).isTrue();
        assertThat(LabVisionService.parse(TestJson.mapper(), "non è JSON").isEmpty()).isTrue();
        assertThat(LabVisionService.parse(TestJson.mapper(), null).isEmpty()).isTrue();
        assertThat(LabVisionService.parse(TestJson.mapper(), "[1,2]").isEmpty()).isTrue();
        LabDraft future = LabVisionService.parse(TestJson.mapper(),
                "{\"takenOn\":\"2999-01-01\",\"values\":[{\"name\":\"Ferritina\",\"value\":28}]}");
        assertThat(future.takenOn()).as("la data del foglio la sceglie l'atleta").isNull();
        assertThat(future.lines()).hasSize(1);
    }

    @Test
    @DisplayName("al più ottanta righe, ognuna tagliata alla sua colonna")
    void theRowsAreBounded() {
        StringBuilder many = new StringBuilder("{\"values\":[");
        for (int i = 0; i < LabService.MAX_VALUES + 20; i++) {
            many.append(i == 0 ? "" : ",").append("{\"name\":\"Esame ").append(i).append("\",\"value\":1}");
        }
        many.append("]}");
        assertThat(LabVisionService.parse(TestJson.mapper(), many.toString()).lines()).hasSize(LabService.MAX_VALUES);
        LabDraft longOne = LabVisionService.parse(TestJson.mapper(),
                "{\"values\":[{\"name\":\"" + "n".repeat(300) + "\",\"value\":1,\"unit\":\"" + "u".repeat(90) + "\"}]}");
        assertThat(longOne.lines().get(0).name()).hasSize(app.hybrx.dto.TextLimits.LAB_NAME);
        assertThat(longOne.lines().get(0).unit()).hasSize(app.hybrx.dto.TextLimits.LAB_UNIT);
    }
}
