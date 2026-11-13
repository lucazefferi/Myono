package app.myono.service;

import java.util.Locale;
import java.util.UUID;

import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.CoachRegister;
import app.myono.model.SupportedLanguage;
import app.myono.repository.UserAccountRepository;

/**
 * Which language to write to this athlete in, and the line that tells the model so.
 *
 * <p>It exists because the coach was answering in English to somebody using the application in
 * Italian. The chat had always got away with it — its prompt said "reply in the language the
 * athlete writes in", and an Italian question is an unmistakable hint — but everything the coach
 * writes unprompted has no athlete sentence to take the hint from. The advice under the dashboard
 * boxes, the nightly observation, the reading of a finished session: all of them are generated from
 * a list of numbers and a prompt written in English, and English is what came back.
 *
 * <p>"Reply in the language they write in" is the wrong rule anyway. The athlete has chosen a
 * language for the interface; that choice is the answer, and it does not stop being the answer
 * because they typed one word of English into the box. So the instruction is explicit and comes
 * from the stored preference.
 *
 * <p><b>The request comes first, the stored column second.</b> They can disagree, and when they do
 * the request is right. The interface language lives in a cookie — set from the stored preference
 * at login, and changed by {@code ?lang=} without writing anything back — so an athlete reading
 * Italian pages can perfectly well have {@code preferred_language = 'en'}, which is the column's
 * default and what every account starts with. Reading the column alone is what produced the
 * complaint: the whole application in Italian and the coach answering in English, correctly,
 * according to a value nobody had ever set.
 *
 * <p>The locale of the request being served is by definition the language the athlete is looking
 * at. It equals the stored preference whenever one was actually chosen, and it is better than the
 * column whenever one was not. The column remains the answer for work with no request behind it —
 * the nightly observation, the nightly compaction — which is the only case it is consulted in.
 *
 * <p>At most one primary-key read per model call, and none at all during a request. Next to a
 * completion that is nothing, and paying it here means no caller can forget: {@link OneShotCoach}
 * applies this to every prompt it sends, which is every feature that writes prose without a
 * conversation behind it.
 */
@Service
public class AthleteLanguage {

    private final UserAccountRepository users;

    public AthleteLanguage(UserAccountRepository users) {
        this.users = users;
    }

    /** The language to write to this athlete in: the one they are reading, or their stored one. */
    @Transactional(readOnly = true)
    public SupportedLanguage of(UUID userId) {
        SupportedLanguage reading = languageOfThisRequest();
        return reading != null ? reading : stored(userId);
    }

    /**
     * The language the page being served is rendered in, or null when nothing is being served.
     *
     * <p>Null is the interesting answer: it means a scheduled job, and a scheduled job has no
     * screen to agree with.
     *
     * <p>{@code getLocaleContext()} rather than {@code getLocale()}, because only the first can
     * say "nothing is bound" — the second answers with the JVM's default locale, which is the
     * server's and nobody's. And a locale context rather than the request itself: a service
     * reaching for the servlet thread-local is banned here (see LayeredArchitectureTest, which
     * caught exactly this), and rightly, because it makes the class unusable from the nightly jobs
     * that also call it. A locale is a value; a request is a place.
     */
    private SupportedLanguage languageOfThisRequest() {
        LocaleContext context = LocaleContextHolder.getLocaleContext();
        Locale locale = context == null ? null : context.getLocale();
        return locale == null ? null
                : SupportedLanguage.fromTag(locale.toLanguageTag()).orElse(null);
    }

    /** The preference on the account, for work nobody is watching happen. */
    private SupportedLanguage stored(UUID userId) {
        return users.findById(userId)
                .map(account -> account.getPreferredLanguage())
                .orElse(SupportedLanguage.DEFAULT);
    }

    /**
     * The instruction to append to a system prompt.
     *
     * <p>First and last, deliberately: it is prepended by the callers here <em>and</em> the rules
     * they carry end with it, because a single line buried in the middle of a long prompt is the
     * one a model drops. Naming the language in English keeps the instruction itself unambiguous
     * to the model regardless of what it is being asked to produce.
     */
    public String instructionFor(UUID userId) {
        return instructionFor(of(userId));
    }

    /**
     * The same instruction for a language already resolved, so a caller reads the row once.
     *
     * <p>Con la regola delle date dei testi che si salvano - le note, i riassunti, le letture - che si rileggono altri
     * giorni: «ieri» o «giovedì prossimo» in una nota sono veri il giorno in cui e' scritta e falsi dopo, quindi una data
     * li' e' il giorno e il mese in lettere («12 ottobre»), mai in numeri (28/10, Luca: <i>«Basta menzionare le date
     * numeriche»</i>). Le risposte all'atleta hanno la loro, che dice i giorni rispetto a oggi
     * ({@link #answerInstructionFor}).
     */
    public String instructionFor(SupportedLanguage language) {
        return languageLine(language)
                + "DATES: what you write is read again on later days. Write a date as the day and the month in"
                + " words, like " + exampleDate(language) + ", never in numbers (not 26/10, not 2026-10-26), and"
                + " never as \"yesterday\" or \"next Thursday\".\n";
    }

    /**
     * La regola dei giorni delle risposte all'atleta - le carte della home, il riepilogo di una seduta, i commenti, la
     * chat - in inglese, senza gli esempi della lingua: entra nell'impronta dei commenti della home, cosi' i commenti
     * scritti con la regola di prima si riscrivono.
     */
    static final String SPOKEN_DAYS = "DAYS: when you mention a day, write its date copied from this prompt, as it is"
            + " written there (2026-10-29, or 29/10 in a dated line), with %s in front as usual. Never the weekday,"
            + " never %s: the app turns every date into the words the athlete says, like %s. Today, yesterday and"
            + " tomorrow you may write in words.\n";

    /**
     * L'istruzione della lingua per una risposta che l'atleta legge oggi, con la regola dei giorni (28/10, Luca: <i>«Basta
     * menzionare le date numeriche, deve dire martedì mercoledì giovedì ecc e se si riferisce a giorni della sett prima o
     * dopo deve dire esempio martedì scorso, giovedì prossimo, per le date più lontane esempio mercoledì 12 dicembre
     * ecc»</i>). Il modello copia la data, e le parole le scrive il server ({@link DaysInWords#inWords}): il giorno della
     * settimana di una data e «scorso» o «prossimo» sono un conto, e un conto del modello e' un giorno sbagliato una volta
     * su tante. Sostituisce la regola del 05/10, che voleva la data accanto al giorno («lunedì 12/10»).
     */
    public String answerInstructionFor(SupportedLanguage language) {
        return languageLine(language) + app.myono.util.TextTemplate.fill(SPOKEN_DAYS, prepositions(language), relativeWords(language),
                spokenExamples(language));
    }

    private static String languageLine(SupportedLanguage language) {
        return "\nLANGUAGE: write your entire answer in " + nameOf(language)
                + ". This is the language the athlete chose for the application. Use it even when"
                + " the figures, the labels or the athlete's own words are in another language.\n";
    }

    /** Una data di un testo che si salva, nella lingua dell'atleta. */
    private static String exampleDate(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "\"12 ottobre\"";
            case ENGLISH -> "\"12 October\"";
        };
    }

    /** Le preposizioni con cui la data si legge nella frase, e che il server riscrive con lei. */
    private static String prepositions(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "\"del\", \"dal\", \"al\" or \"il\"";
            case ENGLISH -> "\"on\", \"from\" or \"until\"";
        };
    }

    /** Le parole che il modello non scrive da se': le calcola il server. */
    private static String relativeWords(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "\"scorso\" or \"prossimo\"";
            case ENGLISH -> "\"last\" or \"next\"";
        };
    }

    /** Come il server dice i giorni, nella lingua dell'atleta. */
    private static String spokenExamples(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "\"martedì scorso\", \"giovedì prossimo\", \"mercoledì 12 dicembre\"";
            case ENGLISH -> "\"last Tuesday\", \"next Thursday\", \"Wednesday 12 December\"";
        };
    }

    /**
     * The register that goes with this athlete's language, ready to append to a system prompt.
     *
     * <p>Here because this is the class every prose feature already asks "which language?", and the
     * register is a consequence of that answer. A second lookup somewhere else is how the chat and
     * the dashboard end up speaking differently to the same person on the same screen.
     *
     * @see CoachRegister for why the register follows the language rather than a setting
     */
    public String registerFor(SupportedLanguage language) {
        return CoachRegister.forLanguage(language).instruction();
    }

    /** The language's English name, which is how a model is reliably told which one to use. */
    private static String nameOf(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "Italian";
            case ENGLISH -> "English";
        };
    }
}
