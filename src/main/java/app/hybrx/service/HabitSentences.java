package app.hybrx.service;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.hybrx.model.SupportedLanguage;

/**
 * Scrive un'abitudine nella lingua dell'atleta, da Java e non dal modello.
 *
 * <p>Fino al 03/10 la notte dava i fatti contati al modello e gli chiedeva di metterne uno in una
 * frase: una chiamata per atleta per notte, una frase sola delle quattro o cinque che il registro
 * reggeva, e una frase che il modello poteva riscrivere ogni notte con una parola diversa. Quest'ultima
 * cosa è la ragione per cui la frase la scrive Java: i riquadri della home si riscrivono quando
 * l'impronta delle note cambia, e una frase che cambia una parola a notte avrebbe fatto riscrivere
 * cinque riquadri a tutti ogni mattina - una bolletta invisibile. Da {@code messages*.properties} lo
 * stesso fatto dà la stessa frase finché il fatto regge.
 *
 * <p>Niente numeri e niente date nelle frasi: letta fra un mese, una cifra è una fotografia che
 * mente. {@code HabitSentencesTest} lo controlla su tutte le chiavi e in tutte e due le lingue.
 */
@Component
public class HabitSentences {

    private final MessageSource messages;

    public HabitSentences(MessageSource messages) {
        this.messages = messages;
    }

    /** La frase di un fatto, con il suo soggetto scritto per esteso nella lingua chiesta. */
    public String of(HabitFact fact, SupportedLanguage language) {
        Locale locale = language.toLocale();
        Object[] args = fact.subjectKey() == null
                ? new Object[0]
                : new Object[] {messages.getMessage(fact.subjectKey(), null, locale).toLowerCase(locale)};
        return messages.getMessage(fact.sentenceKey(), args, locale);
    }

    /**
     * I numeri che reggono il fatto, nella lingua chiesta, o null per un fatto che non li porta. Il
     * soggetto del fatto (la disciplina, la zona) è l'ultimo argomento, dopo quelli del conto, così
     * «{0} sedute di {3} saltate su {1}» legge il nome della disciplina senza che chi conta lo sappia.
     */
    public String detailOf(HabitFact fact, SupportedLanguage language) {
        if (fact.detailKey() == null) {
            return null;
        }
        Locale locale = language.toLocale();
        java.util.List<Object> args = new java.util.ArrayList<>(fact.detailArgs());
        args.add(fact.subjectKey() == null ? ""
                : messages.getMessage(fact.subjectKey(), null, locale).toLowerCase(locale));
        return messages.getMessage(fact.detailKey(), args.toArray(), locale);
    }
}
