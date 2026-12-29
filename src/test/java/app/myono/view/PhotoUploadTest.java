package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.service.ScheduleVisionService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two things that make a photo upload look broken when it is not.
 *
 * <p>"The photo upload in the nutrition section does not work" was reported, and the upload worked
 * perfectly: the file travelled, the model read it, the meal was logged. What did not happen was
 * anything visible. The script that reports which files were chosen looked for
 * {@code .magic-fill-form}, which is the schedule scanner's class and not the meal form's, so
 * tapping the camera and picking a plate changed nothing on screen at all. A control that gives no
 * sign of having worked is indistinguishable from a dead one.
 *
 * <p>These are properties of a stylesheet-and-script arrangement rather than of any Java class,
 * which is why this test reads the files. What it pins is the contract between them: every form
 * that takes a file has somewhere to report it, and the script finds that place without being told
 * about each form by name.
 */
class PhotoUploadTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    /* L'importazione di una scheda da foto: stava in una piega della libreria (plan/list.html), e dal
       26/09 e' la terza strada della creazione guidata, con lo stesso modulo in un pannello suo. */
    private static final Path PLAN_NEW =
            Path.of("src/main/resources/templates/plan/new.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Block and line comments removed, so an assertion reads the script and not its commentary. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)^\\s*//.*$", " ");
    }

    /**
     * Both forms that accept a photograph carry somewhere to report the choice — and "somewhere" is
     * two shapes now, which is the point.
     *
     * <p>The schedule importer keeps a paragraph inside the form. The meal form has none: it marks
     * its own text field with {@code data-chosen-name} and the name is written into that field's
     * placeholder, because on that card a filename on a line of its own sat away from the box the
     * athlete types in — <i>"quando carico una foto questa deve apparire nel box di testo"</i>.
     *
     * <p>So the assertion is on the rule and not on one of its mechanisms: whichever it is, a form
     * that takes a photograph has a place to say which one was taken. Naming only the paragraph
     * would have gone red on a form that reports its choice better.
     */
    @Test
    @DisplayName("every form that takes a photo has somewhere to say which one was chosen")
    void everyUploadFormReportsItsChoice() throws IOException {
        for (Path fragment : new Path[] {NUTRITION, PLAN_NEW}) {
            String markup = read(fragment);
            assertThat(markup)
                    .as("%s has a file input", fragment.getFileName())
                    .contains("type=\"file\"");
            assertThat(markup.contains("magic-fill-chosen") || markup.contains("data-chosen-name"))
                    .as("%s has nowhere to report the chosen file: neither a magic-fill-chosen"
                            + " element nor a field marked data-chosen-name", fragment.getFileName())
                    .isTrue();
        }
    }

    /**
     * The meal box says it in the field itself, and says it without submitting it.
     *
     * <p>The field is {@code name="meal"} and it travels with the photograph — the endpoint takes
     * <i>"a line of text, a photograph of the plate, or both"</i> — so a filename written as the
     * field's <b>value</b> would reach the model as a meal the athlete claims to have eaten, called
     * "IMG_2623". A placeholder shows and is never sent, and typing replaces it.
     *
     * <p>Asserted on the script rather than read from the prose: the attribute it sets is the whole
     * difference between the two, and it is one word.
     */
    @Test
    @DisplayName("the chosen name goes into the field's placeholder, never into its value")
    void theNameIsShownAndNotSubmitted() throws IOException {
        String script = withoutComments(read(SCRIPT));

        assertThat(script)
                .as("the marked field is filled through its placeholder")
                .contains("into.setAttribute('placeholder'");
        assertThat(script)
                .as("writing it into the value would send the filename to the model as a meal")
                .doesNotContain("into.value =");

        // Commenti via prima di cercare: il marchio compare anche nel commento che spiega perche'
        // sta li', e un ritaglio che parte da quella riga prende il campo del file invece del
        // campo del pasto. E' l'inciampo che questo progetto ha gia' fatto sette volte.
        String markup = read(NUTRITION).replaceAll("(?s)<!--.*?-->", " ");
        java.util.regex.Matcher marked = java.util.regex.Pattern
                .compile("<textarea[^>]*data-chosen-name[^>]*>").matcher(markup);

        assertThat(marked.find()).as("no field on the card is marked data-chosen-name").isTrue();
        assertThat(marked.group())
                .as("the marker belongs to the meal field, which is the one that travels as text")
                .contains("name=\"meal\"");
        assertThat(marked.group())
                .as("the marker has to carry the translated wording for several files")
                .contains("data-many=#{photo.chosen.many}");
    }

    /**
     * La X che toglie la foto: c'è, non spedisce, e svuota l'input invece di ripulire a mano.
     *
     * <p><i>"Quando carico una foto deve apparire una piccola X grigia affianco per permettermi di
     * cancellarla nel caso cambiassi idea e volessi cambiare foto o scrivere anziché caricare foto.
     * Se carico più foto le elimina tutte."</i> Senza, una foto scelta per sbaglio non si toglie:
     * toccare il campo del file riapre la galleria, non lo svuota.
     *
     * <p>Tre assunti, e ognuno è un difetto diverso se cade. <b>{@code type="button"}</b>: dentro a
     * un modulo un bottone senza tipo spedisce, e questo registrerebbe il pasto invece di
     * cancellare la foto. <b>{@code value = ''} sull'input del file</b>: è ciò che le toglie tutte
     * in un colpo, che è quello che è stato chiesto. <b>L'evento rilanciato a mano</b>: svuotare un
     * input di tipo file non fa scattare {@code change}, e senza quello il segnaposto, il colore,
     * "Analizza foto" e la X stessa resterebbero come se la foto ci fosse ancora — cioè la via
     * d'uscita non uscirebbe da niente.
     */
    @Test
    @DisplayName("a chosen photo can be taken back off, and taking it off resets everything")
    void thePhotoCanBeTakenBackOff() throws IOException {
        String markup = read(NUTRITION).replaceAll("(?s)<!--.*?-->", " ");
        java.util.regex.Matcher clear = java.util.regex.Pattern
                .compile("<button[^>]*data-chosen-clear[^>]*>").matcher(markup);

        assertThat(clear.find()).as("no control on the card clears a chosen photo").isTrue();
        assertThat(clear.group())
                .as("a button with no type submits the form: this one would log the meal")
                .contains("type=\"button\"")
                .as("it is hidden until there is a photo to take off")
                .contains("hidden");

        String script = withoutComments(read(SCRIPT));
        assertThat(script)
                .as("clearing has to empty the file input, which is what removes all of them")
                .contains("file.value = ''");
        assertThat(script)
                .as("emptying a file input fires no change event, so the reset must be re-triggered")
                .contains("file.dispatchEvent(new Event('change'");
    }

    /**
     * Il campo dove si scrive prende la riga, meno la macchina fotografica.
     *
     * <p><i>"Il box di scrittura deve essere largo quanto il box totale, meno un bordo a dx uguale
     * al bordo che c'è a sx."</i> Con i quattro comandi su una riga sola il campo si stringeva a
     * una settantina di pixel — nel segnaposto ci stava "IMG_" e poi basta — e l'ultimo bottone
     * usciva dal bordo destro della carta.
     *
     * <p>Dal taglio 6 (26/09) il pasto si scrive in un foglio, e il salva e «Analizza foto» stanno nella
     * barra in fondo, come ogni salva: sulla riga restano la macchina fotografica e il campo. Il campo ha
     * base zero — con base automatica parte largo quanto il proprio segnaposto e spinge fuori la macchina
     * fotografica — e la macchina fotografica non cede.
     */
    @Test
    @DisplayName("the writing box gets the width of the sheet, less the camera, and the commands sit in the save row")
    void theWritingRowFitsTheCard() throws IOException {
        // Chiesto alla cascata, per gli elementi veri del foglio (verifica delle prove, V20): una regola
        // scritta dopo, più specifica, che facesse cedere la macchina fotografica lasciava verde la regex
        // sulla regola giusta.
        Cascade css = Cascade.app();
        java.util.List<Cascade.El> fields = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "dialog#pasto.checkin-dialog[id][open]", "form.checkin-form.meal-form", "div.record-sheet-body",
                "div.meal-row-fields");
        for (Cascade.Context where : java.util.List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(fields, "display", where).value()).isEqualTo("flex");
            java.util.List<Cascade.El> camera = new java.util.ArrayList<>(fields);
            camera.add(Cascade.El.of("label.meal-photo"));
            assertThat(css.winner(camera, "flex-shrink", where).value()).as("la macchina fotografica non cede")
                    .isEqualTo("0");
            assertThat(Cascade.px(css.winner(camera, "width", where))).isEqualTo(44);
            java.util.List<Cascade.El> field = new java.util.ArrayList<>(fields);
            field.add(Cascade.El.of("span.meal-field"));
            assertThat(css.winner(field, "flex-basis", where).value())
                    .as("il campo parte da zero, o e' lui a spingere fuori la macchina fotografica").isEqualTo("0");
            assertThat(Cascade.px(css.winner(field, "min-width", where))).isZero();
        }
        String sheet = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ");
        // Il campo di testo con la sua regola: la cascata non valuta [name="meal"], quindi qui la regola resta.
        assertThat(sheet).containsPattern("\\.meal-form textarea\\[name=\"meal\"\\]\\s*\\{[^}]*flex:\\s*1\\s+1\\s+0");
        String form = Files.readString(Path.of("src/main/resources/templates/fragments/nutrition-card.html"),
                StandardCharsets.UTF_8);
        String meal = form.substring(form.indexOf("th:fragment=\"mealSheet\""));
        String row = meal.substring(meal.indexOf("<div class=\"checkin-save-row"));
        assertThat(row.substring(0, row.indexOf("</div>")))
                .as("il salva e «Analizza foto» nella barra in fondo al foglio")
                .contains("meal-log-save").contains("meal-analyse");
    }

    /**
     * Only the code: {@code IMG_2623.jpeg} reads as {@code IMG_2623}, asked for in those words
     * (<i>"es solo codice IMG_2307"</i>). The extension is the half of the name that distinguishes
     * nothing — every photograph from a phone is a .jpeg — and the box is as wide as a thumb.
     */
    @Test
    @DisplayName("the extension is cut off the name that is shown")
    void theExtensionIsCutOff() throws IOException {
        assertThat(withoutComments(read(SCRIPT)))
                .as("the name is cut at its last dot before being shown")
                .contains("lastIndexOf('.')");
    }

    /**
     * The regression itself. Scoping the lookup to one form's class is what broke the other one, so
     * the script must find the form generically and then look both inside it and just after it.
     */
    @Test
    @DisplayName("the script finds that element for any form, not just the scanner's")
    void theScriptIsNotScopedToOneForm() throws IOException {
        // Comments stripped first: this file explains the bug it fixes, and the explanation quotes
        // the call that caused it. An assertion that cannot tell code from prose would fail on the
        // sentence describing why it exists.
        String script = withoutComments(read(SCRIPT));

        assertThat(script)
                .as("scoping the lookup to .magic-fill-form is the bug this test exists for")
                .doesNotContain("closest('.magic-fill-form')")
                .doesNotContain("closest(\".magic-fill-form\")");
        assertThat(script)
                .as("it has to reach a report element that sits after the form as well as inside it")
                .contains("nextElementSibling");
    }

    /**
     * A filename from a phone is IMG_20260801_094512.jpg. Ten of those is not a useful thing to
     * read, so several files are reported as a count — and the word in it comes from the bundles
     * rather than from the script, which cannot be translated.
     */
    @Test
    @DisplayName("several files are reported as a count, in the athlete's language")
    void manyFilesAreCounted() throws IOException {
        assertThat(read(SCRIPT)).contains("data-many");

        for (Path fragment : new Path[] {NUTRITION, PLAN_NEW}) {
            assertThat(read(fragment))
                    .as("%s does not pass the translated wording to the script", fragment.getFileName())
                    .contains("data-many=#{photo.chosen.many}");
        }

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(
                    Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            assertThat(messages.getProperty("photo.chosen.many"))
                    .as("photo.chosen.many missing from %s", bundle)
                    .isNotBlank()
                    .contains("{0}");
        }
    }

    /**
     * Ten images per scan, and the page has to say ten.
     *
     * <p>A limit the interface advertises wrongly is worse than a lower limit: the athlete selects
     * what they were told they could and is refused after the upload has finished.
     */
    @Test
    @DisplayName("the scan limit is ten, and both languages say so")
    void theScanLimitIsStatedCorrectly() throws IOException {
        assertThat(ScheduleVisionService.MAX_PHOTOS).isEqualTo(10);

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(
                    Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            for (String key : new String[] {"plan.scan.hint", "plan.scan.error.tooManyPhotos"}) {
                assertThat(messages.getProperty(key))
                        .as("%s in %s must name the real limit", key, bundle)
                        .contains(String.valueOf(ScheduleVisionService.MAX_PHOTOS));
            }
        }
    }

    /**
     * A file input inside an HTMX form needs hx-encoding, or HTMX url-encodes the form and sends
     * the filename instead of the image — an upload that appears to work and delivers nothing.
     */
    @Test
    @DisplayName("every upload form can actually carry a file, with and without HTMX")
    void everyUploadFormEncodesItsFile() throws IOException {
        Pattern formTag = Pattern.compile("<form[^>]*>", Pattern.DOTALL);

        for (Path fragment : new Path[] {NUTRITION, PLAN_NEW}) {
            Matcher form = formTag.matcher(read(fragment));
            boolean sawUploadForm = false;
            while (form.find()) {
                String tag = form.group();
                if (!tag.contains("multipart/form-data")) {
                    continue;
                }
                sawUploadForm = true;
                assertThat(tag)
                        .as("an upload form in %s posts without enctype", fragment.getFileName())
                        .contains("enctype=\"multipart/form-data\"");
                if (tag.contains("hx-post")) {
                    assertThat(tag)
                            .as("an HTMX upload form in %s lacks hx-encoding, so it would send the "
                                    + "filename instead of the image", fragment.getFileName())
                            .contains("hx-encoding=\"multipart/form-data\"");
                }
            }
            assertThat(sawUploadForm)
                    .as("no upload form found in %s at all", fragment.getFileName())
                    .isTrue();
        }
    }
}
