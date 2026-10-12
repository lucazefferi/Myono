package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * <b>Un allenamento si chiama come il suo sport</b> (Luca, 12/10: <i>«rinominare in attività non scheda, scheda solo per
 * palestra, wod per CrossFit e circuito per Hyrox e ocr»</i>). Prima ogni allenamento era una «scheda»: le ripetute
 * dicevano «Esegui scheda» e «Scheda salvata» come un foglio di palestra. La libreria che li tiene tutti e' «I tuoi
 * allenamenti». Le pagine si rendono davvero, con il controller vero ({@link GymPages.Server}).
 */
class APlanIsCalledByItsSportTest {

    /** Una parola «scheda» in un testo che si legge, fuori dai tag: quello che non deve restare su una pagina non palestra. */
    private static final Pattern SCHEDA = Pattern.compile(">[^<]*\\b[Ss]ched[ae]\\b[^<]*<|=\"[^\"]*\\b[Ss]ched[ae]\\b[^\"]*\"");

    private static TrainingPlanView of(SportType sport) {
        return new TrainingPlanView(UUID.randomUUID(), "Prova", null, List.of(), 0, sport, List.of(
                app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 4, 400, null, null, 60, null)));
    }

    private static List<String> schedaIn(String page) {
        List<String> found = new java.util.ArrayList<>();
        Matcher matcher = SCHEDA.matcher(page);
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    @Test
    @DisplayName("la palestra e' una scheda, il CrossFit un WOD, Hyrox e OCR un circuito, il resto un'attivita'")
    void eachSportHasItsNoun() {
        assertThat(SportType.STRENGTH.planNoun()).isEqualTo("scheda");
        assertThat(SportType.CROSSFIT.planNoun()).isEqualTo("wod");
        assertThat(SportType.HYROX.planNoun()).isEqualTo("circuito");
        assertThat(SportType.OCR.planNoun()).isEqualTo("circuito");
        for (SportType sport : List.of(SportType.RUNNING, SportType.TRAIL, SportType.SWIMMING, SportType.WALKING,
                SportType.HIKING, SportType.CYCLING)) {
            assertThat(sport.planNoun()).as(sport.name()).isEqualTo("attivita");
        }
    }

    /** Ogni frase di {@code plan.noun.*} ha i quattro nomi, nelle due lingue: un nome senza la sua frase stampa la chiave. */
    @Test
    @DisplayName("ogni frase per nome c'e' per i quattro nomi, in italiano e in inglese")
    void everyPhraseHasEveryNoun() throws IOException {
        Set<String> nouns = new TreeSet<>();
        for (SportType sport : SportType.values()) {
            nouns.add(sport.planNoun());
        }
        assertThat(nouns).containsExactlyInAnyOrder("scheda", "wod", "circuito", "attivita");
        for (String bundle : List.of("messages.properties", "messages_it.properties")) {
            Properties words = new Properties();
            try (var in = new InputStreamReader(getClass().getResourceAsStream("/" + bundle), StandardCharsets.UTF_8)) {
                words.load(in);
            }
            Set<String> phrases = new TreeSet<>();
            words.stringPropertyNames().stream().filter(key -> key.startsWith("plan.noun."))
                    .forEach(key -> phrases.add(key.substring(0, key.lastIndexOf('.'))));
            assertThat(phrases).as(bundle).hasSizeGreaterThanOrEqualTo(10);
            for (String phrase : phrases) {
                for (String noun : nouns) {
                    assertThat(words.getProperty(phrase + "." + noun)).as(bundle + ": " + phrase + "." + noun).isNotBlank();
                }
            }
        }
    }

    @Test
    @DisplayName("la pagina delle ripetute dice attivita', del CrossFit WOD, di Hyrox e OCR circuito: mai scheda")
    void theSavedPageSaysItsNoun() {
        record Expected(SportType sport, String eyebrow, String run, String saved, String delete) { }
        for (Expected expected : List.of(
                new Expected(SportType.RUNNING, ">Attività di corsa<", ">Esegui l&#39;attività<", ">Attività salvata<",
                        "aria-label=\"Elimina l&#39;attività\""),
                new Expected(SportType.CROSSFIT, ">WOD<", ">Esegui il WOD<", ">WOD salvato<", "aria-label=\"Elimina il WOD\""),
                new Expected(SportType.HYROX, ">Circuito Hyrox<", ">Esegui il circuito<", ">Circuito salvato<",
                        "aria-label=\"Elimina il circuito\""),
                new Expected(SportType.OCR, ">Circuito Gare a ostacoli (OCR)<", ">Esegui il circuito<", ">Circuito salvato<",
                        "aria-label=\"Elimina il circuito\""))) {
            String page = TemplatePages.main("plan/blocks", new GymPages.Server().openBlocks(of(expected.sport()), Map.of()));
            assertThat(page).as(expected.sport().name()).contains(expected.eyebrow()).contains(expected.run())
                    .contains(expected.saved()).contains(expected.delete());
            assertThat(schedaIn(page)).as(expected.sport() + ": «scheda» e' della palestra").isEmpty();
        }
    }

    @Test
    @DisplayName("la libreria e' «I tuoi allenamenti»; con uno sport acceso, il nome dei suoi e il bottone che lo crea")
    void theLibraryIsYourWorkouts() {
        GymPages.Server server = new GymPages.Server();
        List<TrainingPlanView> library = List.of(GymPages.forzaA(), of(SportType.RUNNING), of(SportType.CROSSFIT));

        String all = TemplatePages.main("plan/list", server.list(library));
        assertThat(all).contains(">I tuoi allenamenti<").contains(">+ Nuovo allenamento<")
                .contains("href=\"/plans/new\"");
        assertThat(TemplatePages.main("plan/list", server.list(library, "RUNNING")))
                .contains(">Le tue attività<").contains(">+ Nuova attività<").contains("href=\"/plans/new?scelto=RUNNING\"");
        assertThat(TemplatePages.main("plan/list", server.list(library, "CROSSFIT")))
                .contains(">I tuoi WOD<").contains(">+ Nuovo WOD<");
        assertThat(TemplatePages.main("plan/list", server.list(library, "STRENGTH")))
                .contains(">Le tue schede<").contains(">+ Nuova scheda<");
    }

    @Test
    @DisplayName("il modulo nuovo di uno sport a blocchi dice il suo nome; la palestra resta scheda")
    void theNewFormSaysItsNoun() {
        Map<String, Object> hyrox = new HashMap<>();
        new GymPages.Server().newPlan("HYROX", hyrox);
        String page = TemplatePages.main("plan/new", hyrox);
        assertThat(page).contains(">Nuovo circuito<").contains(">Crea il circuito<").contains(">Nome del circuito<")
                .contains(">Fotografa un circuito<")
                .as("il circuito e' maschile: l'articolo e i pronomi lo seguono")
                .contains(">Come vuoi farlo?<").contains(">Lo scrivo io<").contains(">Me lo scrive Hybrx<");
        assertThat(schedaIn(page)).as("«scheda» e' della palestra").isEmpty();

        Map<String, Object> gym = new HashMap<>();
        new GymPages.Server().newPlan("STRENGTH", gym);
        assertThat(TemplatePages.main("plan/new", gym)).contains(">Nuova scheda<");

        Map<String, Object> first = new HashMap<>();
        new GymPages.Server().sportStep(null, first);
        assertThat(TemplatePages.main("plan/new", first)).as("il primo passo non sa ancora lo sport")
                .contains(">Nuovo allenamento<");
    }
}
