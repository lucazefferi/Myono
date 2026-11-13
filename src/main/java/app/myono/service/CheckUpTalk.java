package app.myono.service;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.model.BodyArea;

/**
 * «Come stai oggi?», la piccola chat in cima al check-up (03/11). Luca: <i>«Checkup giornaliero deve aprirsi con una
 * pillola o box per inserimento testo come prima cosa assoluta, per segnalare dolori fastidi o altri dati rilevanti, con
 * tasto di invio immediatamente lì che non chiude checkup ma invia solo il testo»</i>, e poi <i>«Risposte del coach in
 * check-up dentro una chat che si allunga»</i>.
 *
 * <p>Una frase diventa un giro: le parole dell'atleta e la risposta del server, scritta da Java con le frasi del
 * pacchetto ({@link CheckUpWords} dice cosa c'è). Un dolore con la zona mostra la scala dei dolori di sempre per ogni zona,
 * e il numero toccato passa dalla strada di «Aggiungi un dolore» ({@link ChatService#newPainFromCheckUp}): le stesse
 * regole, la stessa proposta per le sedute, che si conferma in chat: qui ne resta una riga, «Ho una proposta per 2 sedute: la
 * trovi in chat» (Luca, 03/11), perché il riepilogo intero copriva la carta senza i bottoni per rispondere. Un
 * cambio di programma porta a «Riorganizza la settimana», sul giorno detto quando è di questa settimana o della prossima. Tutto il resto si tiene con il check-up di
 * oggi, dove prima stavano «Tue considerazioni» ({@link DailyCheckInService#addWords}). Nessuna chiamata al modello qui: la
 * sola lettura pagata è quella delle note, nella sua corsia, come prima.
 */
@Service
public class CheckUpTalk {

    /** Al più tanti giri al giorno nel foglio: il resto lo tiene la cronologia della chat, non il check-up. */
    public static final int MOST_TURNS = 12;

    private final MessageSource messages;
    private final DailyCheckInService checkIns;
    private final ChatService chat;

    public CheckUpTalk(MessageSource messages, DailyCheckInService checkIns, ChatService chat) {
        this.messages = messages;
        this.checkIns = checkIns;
        this.chat = chat;
    }

    /**
     * Un giro di «Come stai oggi?».
     *
     * @param id       il suo nome nella pagina e nella sessione, scritto dal server
     * @param said     le parole dell'atleta
     * @param pains    una scala per zona, o la risposta dopo il numero
     * @param askWhere un dolore senza una zona che l'elenco conosca: si chiede dove
     * @param plans    un cambio di programma, o null
     * @param noted    la chiave della frase che dice dove sono finite le parole, quando non c'è altro da dire, o null
     */
    public record Turn(String id, String said, List<Pain> pains, boolean askWhere, Plans plans, String noted)
            implements Serializable {

        /** Le collezioni copiate: vedi il commento dentro. */
        public Turn {
            // Copiate (13/11, SpotBugs EI_EXPOSE_REP): questo record esce dalla richiesta che lo crea - in sessione o in
            // una cache - e chi gli ha passato una collezione non deve poterla cambiare sotto a chi la legge dopo. Un
            // null resta null e un elemento null resta, come prima: c'è chi li usa (PlanDraft.cards nullo è «non
            // risposto», i null di TelemetrySeries sono i buchi del grafico).
            pains = pains == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(pains));
        }

        /** Lo stesso giro, con la risposta a un dolore al posto della sua scala. */
        public Turn answered(Pain answer) {
            List<Pain> now = new ArrayList<>();
            for (Pain pain : pains) {
                now.add(pain.sameZone(answer) ? answer : pain);
            }
            return new Turn(id, said, List.copyOf(now), askWhere, plans, noted);
        }

        /** Una scala aspetta ancora un numero: la bolla è larga quanto la carta. */
        public boolean asks() {
            return pains.stream().anyMatch(pain -> pain.answer() == null);
        }

        /** Il dolore di quella zona e lato ancora da misurare, o vuoto. */
        public Optional<Pain> waiting(BodyArea area, BodyArea.Side side) {
            return pains.stream().filter(pain -> pain.answer() == null && pain.area().equals(area.name())
                    && pain.side().equals(side.name())).findFirst();
        }
    }

    /**
     * Un dolore del giro.
     *
     * @param label  «Ginocchio, lato destro», nella lingua dell'atleta
     * @param answer la risposta del server dopo il numero - con una proposta per le sedute, la riga che la manda in chat -
     *               o null finché la scala aspetta
     * @param inChat una proposta per le sedute aspetta un sì in chat
     */
    public record Pain(String area, String side, String label, String answer, boolean inChat) implements Serializable {

        boolean sameZone(Pain other) {
            return area.equals(other.area()) && side.equals(other.side());
        }
    }

    /**
     * Un cambio di programma: il giorno come si legge («domani», «giovedì 6»), e quello che apre «Riorganizza la settimana».
     *
     * @param day      il nome del giorno per {@code /planned?giorno=}, o null quando il giorno non c'è o è più in là
     * @param nextWeek il giorno è della settimana prossima
     */
    public record Plans(String dayLabel, String day, boolean nextWeek) implements Serializable {
    }

    /**
     * Legge una frase e scrive il giro, senza toccare niente: le parole si tengono con {@link #keep}, i dolori si segnano
     * solo con il numero.
     *
     * @param today il giorno dell'atleta, per «domani»
     */
    public Turn turnFor(String words, LocalDate today, Locale locale) {
        CheckUpWords.Read read = CheckUpWords.read(words, today);
        List<Pain> pains = new ArrayList<>();
        for (BodyArea area : read.zones()) {
            String label = PainAdaptation.label(messages, area, read.side(), locale);
            pains.add(new Pain(area.name(), read.side().name(), CoachOperations.capitalized(label, locale), null,
                    false));
        }
        Plans plans = read.plans() ? plansOf(read.day(), today, locale) : null;
        return new Turn(UUID.randomUUID().toString(), words, List.copyOf(pains), read.painWithoutZone(), plans, null);
    }

    /**
     * Le parole tenute con il check-up di oggi, e il giro con la frase che lo dice quando non ha altro da dire.
     *
     * @return il giro, e se le parole sono già scritte; se no le tiene chi chiama fino al salvataggio
     */
    public Kept keep(UUID userId, Turn turn) {
        boolean written = checkIns.addWords(userId, turn.said());
        boolean nothingElse = turn.pains().isEmpty() && !turn.askWhere() && turn.plans() == null;
        String noted = !nothingElse ? null : written ? "checkin.say.noted.saved" : "checkin.say.noted.held";
        return new Kept(new Turn(turn.id(), turn.said(), turn.pains(), turn.askWhere(), turn.plans(), noted), written);
    }

    /** Un giro dopo le parole tenute, e se sono già nel check-up di oggi. */
    public record Kept(Turn turn, boolean written) {
    }

    /**
     * Il numero di un dolore del giro: segnato come «Aggiungi un dolore», e la risposta del server al posto della scala.
     * Quando il numero ha scritto una proposta per le sedute, la bolla dice solo quante e dove trovarla
     * ({@code checkin.say.proposal}): il riepilogo, con le sedute e la domanda, sta in chat sopra ai suoi bottoni.
     *
     * @param rating da 1 a 10
     * @param locale la lingua della pagina, per la riga della proposta
     * @return la risposta, o vuoto quando la domanda non c'è più
     */
    public Optional<Pain> rate(UUID userId, Pain pain, int rating, Locale locale) {
        Optional<BodyArea> area = BodyArea.from(pain.area());
        Optional<BodyArea.Side> side = BodyArea.Side.from(pain.side());
        if (rating < 1 || rating > 10 || area.isEmpty() || side.isEmpty()) {
            return Optional.empty();
        }
        return chat.newPainFromCheckUp(userId, area.get(), side.get(), rating)
                .map(answer -> new Pain(pain.area(), pain.side(), pain.label(), answer.sessions() > 0
                        ? messages.getMessage("checkin.say.proposal", new Object[] {answer.sessions()}, locale)
                        : answer.text(), answer.waitsInChat()));
    }

    /** Il giorno detto, se è di questa settimana o della prossima; il nome come si legge sempre. */
    private Plans plansOf(LocalDate day, LocalDate today, Locale locale) {
        if (day == null) {
            return new Plans(null, null, false);
        }
        String label = day.equals(today) ? messages.getMessage("checkin.say.day.today", null, locale)
                : day.equals(today.plusDays(1)) ? messages.getMessage("checkin.say.day.tomorrow", null, locale)
                : DateTimeFormatter.ofPattern("EEEE d", locale).format(day);
        long weeks = ChronoUnit.WEEKS.between(monday(today), monday(day));
        return weeks > 1 ? new Plans(label, null, false) : new Plans(label, day.getDayOfWeek().name(), weeks == 1);
    }

    private static LocalDate monday(LocalDate day) {
        return day.with(java.time.DayOfWeek.MONDAY);
    }
}
