package app.hybrx.controller;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.TesterAgreements;
import app.hybrx.service.TesterAgreements.Card;
import app.hybrx.service.TesterAgreements.Seen;

/**
 * Il percorso del test, una card alla volta (07/11, DA-FARE §67b; prima versione del 04/11 con una spunta sola).
 *
 * <p>Ci porta {@link OnboardingGate} finché manca una card, prima dell'onboarding. Si vede la prima card che manca, con «1 di
 * 4» e le frecce per tornare a rileggere quelle già accettate (Luca, 04/11: «metti le frecce per tornare indietro e
 * rileggere»), che si rileggono con la loro data e non si disaccettano. «Accetta e continua» è un modulo per card, e il
 * server accetta solo la card che manca ({@link TesterAgreements#accept}): senza script funziona uguale. Finito il percorso,
 * dal menu («Account» → «Il test») si rileggono tutte, una sotto l'altra, con la data e l'ora di ognuna.
 *
 * <p>Le parti che cambiano con il test vengono dall'ambiente, e una riga senza il suo valore non si scrive: l'account
 * Instagram ({@code TESTER_INSTAGRAM}), l'hashtag ({@code TESTER_HASHTAG}, «#betatester» se vuoto), dove scrivere
 * ({@code TESTER_CONTACT}, «sul gruppo WhatsApp» se vuoto) e la firma ({@code TESTER_SIGNED}, «Il team di Myono» se vuoto).
 */
@Controller
public class TesterWelcomeController {

    private final TesterAgreements agreements;
    private final CurrentUserProvider currentUser;
    /** Il giorno dell'atleta, per l'età di chi accetta l'NDA. */
    private final app.hybrx.service.AthleteClock clock;
    /** La data di nascita del profilo, per riempire la casella dell'NDA. */
    private final app.hybrx.service.UserService users;
    private final String contact;
    private final String instagram;
    private final String hashtag;
    private final String signed;

    public TesterWelcomeController(TesterAgreements agreements, CurrentUserProvider currentUser,
            app.hybrx.service.AthleteClock clock, app.hybrx.service.UserService users,
            @Value("${app.tester.contact:}") String contact, @Value("${app.tester.instagram:}") String instagram,
            @Value("${app.tester.hashtag:}") String hashtag, @Value("${app.tester.signed:}") String signed) {
        this.agreements = agreements;
        this.currentUser = currentUser;
        this.clock = clock;
        this.users = users;
        this.contact = contact;
        this.instagram = instagram;
        this.hashtag = hashtag;
        this.signed = signed;
    }

    /**
     * La card che manca, o una già accettata da rileggere ({@code ?card=}). Finito il percorso si rilegge allo stesso modo, una
     * card per volta dall'NDA, e l'ultima dice il giorno e la versione e riporta all'app (Luca, 07/11: «Non deve essere una
     * scheda unica lunghissima [...] In totale devono essere 4 e devono scorrere tutte da destra verso sinistra»).
     */
    @GetMapping("/il-test")
    public String page(@RequestParam(required = false) String card, Model model) {
        UUID userId = currentUser.get().id();
        List<Seen> seen = agreements.seen(userId);
        Optional<Card> missing = seen.stream().filter(one -> !one.isAccepted()).map(Seen::card).findFirst();
        model.addAttribute("fullScreen", missing.isPresent());
        model.addAttribute("cards", seen);
        model.addAttribute("cardCount", Card.values().length);
        model.addAttribute("testerContact", contact);
        model.addAttribute("testerInstagram", instagram);
        model.addAttribute("testerHashtag", hashtag);
        model.addAttribute("testerSigned", signed);
        model.addAttribute("termsVersion", TesterAgreements.VERSION);
        // Una card già accettata si rilegge; un'altra, o niente, è la card che manca, o finito il percorso l'NDA.
        Seen shown = Card.of(card).flatMap(asked -> seen.stream()
                        .filter(one -> one.card() == asked && one.isAccepted()).findFirst())
                .orElse(seen.get(missing.map(Card::ordinal).orElse(0)));
        model.addAttribute("shown", shown);
        model.addAttribute("finished", missing.isEmpty());
        if (missing.isEmpty()) {
            // Il percorso intero, con la versione accanto alla data (Luca, 07/11), e chi ha accettato l'NDA.
            model.addAttribute("finishedAt", agreements.finishedAt(userId).orElse(null));
        }
        if (shown.card() == Card.NDA && shown.isAccepted()) {
            agreements.identity(userId).ifPresent(who -> {
                model.addAttribute("ndaIdentity", who);
                // Una data senza ora né zona: la scrive Java, perché #temporals nei template è vietato (TemplateTimeZoneTest).
                model.addAttribute("ndaBorn", who.birthDate() == null ? ""
                        : who.birthDate().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            });
        }
        // I dati dell'NDA: quelli scritti, se l'invio è tornato indietro (dal flash); per chi rifirma una versione nuova
        // (la 2 del 09/11) quelli della firma di prima, da rileggere e confermare; o la data di nascita del profilo.
        if (shown.card() == Card.NDA && !shown.isAccepted() && !model.containsAttribute("ndaBirth")) {
            Optional<TesterAgreements.Identity> before = agreements.identity(userId);
            if (before.isPresent()) {
                model.addAttribute("ndaFirst", before.get().firstName());
                model.addAttribute("ndaLast", before.get().lastName());
                model.addAttribute("ndaBirth", before.get().birthDate() == null ? "" : before.get().birthDate().toString());
            } else {
                java.time.LocalDate born = profileBirthDate(userId);
                model.addAttribute("ndaBirth", born == null ? "" : born.toString());
            }
        }
        model.addAttribute("previous", shown.card().ordinal() == 0 ? null : Card.values()[shown.card().ordinal() - 1]);
        model.addAttribute("next", shown.isAccepted() && !shown.card().isLast()
                ? Card.values()[shown.card().ordinal() + 1] : null);
        return "user/tester-welcome";
    }

    /**
     * «Accetta e continua». Fuori ordine non scrive niente e torna alla card giusta; senza la spunta che la card chiede torna
     * sulla card con la frase; l'ultima apre l'app, che passa dall'onboarding se non è finito.
     */
    @PostMapping("/il-test/{card}")
    public String accept(@PathVariable String card, @RequestParam(required = false) String accetto,
            @RequestParam(required = false) String approvo, @RequestParam(required = false) String nome,
            @RequestParam(required = false) String cognome, @RequestParam(required = false) String nascita,
            RedirectAttributes redirect) {
        Optional<Card> which = Card.of(card);
        if (which.isEmpty()) {
            return "redirect:" + OnboardingGate.TESTER_PAGE;
        }
        UUID userId = currentUser.get().id();
        TesterAgreements.Identity identity = new TesterAgreements.Identity(nome, cognome, dateOf(nascita));
        TesterAgreements.Outcome outcome = agreements.accept(userId, which.get(), "si".equals(accetto),
                "si".equals(approvo), identity, clock.today(userId), Instant.now());
        if (outcome == TesterAgreements.Outcome.NEEDS_IDENTITY || outcome == TesterAgreements.Outcome.NEEDS_ADULT
                || outcome == TesterAgreements.Outcome.NEEDS_TICK) {
            // Torna com'era scritto (la regola dei moduli respinti), con la frase.
            redirect.addFlashAttribute("ndaFirst", nome == null ? "" : nome);
            redirect.addFlashAttribute("ndaLast", cognome == null ? "" : cognome);
            redirect.addFlashAttribute("ndaBirth", nascita == null ? "" : nascita);
        }
        return switch (outcome) {
            case DONE -> "redirect:/dashboard";
            case NEEDS_IDENTITY -> {
                redirect.addFlashAttribute("testerError", "tester.nda.identity");
                yield "redirect:" + OnboardingGate.TESTER_PAGE + "#accetto";
            }
            case NEEDS_ADULT -> {
                redirect.addFlashAttribute("testerError", "tester.nda.minor");
                yield "redirect:" + OnboardingGate.TESTER_PAGE + "#accetto";
            }
            case NEEDS_TICK -> {
                redirect.addFlashAttribute("testerError",
                        which.get() == Card.NDA ? "tester.nda.missing" : "tester.accept.missing");
                yield "redirect:" + OnboardingGate.TESTER_PAGE + "#accetto";
            }
            default -> "redirect:" + OnboardingGate.TESTER_PAGE;
        };
    }

    /** La data della casella, come la manda il calendario del telefono (aaaa-mm-gg); null se non si legge. */
    private static java.time.LocalDate dateOf(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(text.strip());
        } catch (java.time.format.DateTimeParseException unreadable) {
            return null;
        }
    }

    private java.time.LocalDate profileBirthDate(UUID userId) {
        try {
            return users == null ? null : users.getProfile(userId).birthDate();
        } catch (RuntimeException noProfile) {
            return null;
        }
    }

    /** La nota in Home su un testo cambiato, letta: la versione nuova è segnata, e la nota non c'è più. */
    @PostMapping("/il-test/{card}/letto")
    public String readTheChange(@PathVariable String card) {
        Card.of(card).ifPresent(which -> agreements.readTheChange(currentUser.get().id(), which, Instant.now()));
        return "redirect:/dashboard";
    }
}
