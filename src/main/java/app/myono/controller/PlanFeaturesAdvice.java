package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.security.CurrentUserProvider;
import app.myono.service.PlanFeatures;

/**
 * Le funzioni del piano dell'atleta, per i template che mettono una frase al posto di un comando chiuso (22/11, lotto 6):
 * {@code ${planFeatures.allows('DIET_PLAN')}}. Un advice perché la carta «Oggi», il monitor del cibo e il modulo di un piano
 * stanno su pagine e frammenti diversi, e ognuno lo chiedeva da sé.
 *
 * <p>Costa la lettura del piano in vigore, che {@code AthletePlans} tiene in memoria dieci minuti per atleta. Ed è la
 * lettura che fa partire la prova al primo accesso dopo l'attivazione: dal lotto 5 il cassetto ({@link AiAllowanceAdvice})
 * la fa solo per gli admin, questa su ogni pagina per tutti. Null per chi non è entrato e sulle pagine d'errore, che
 * non hanno gli advice: un template lo legge come aperto ({@code planFeatures == null or ...}), perché la pagina è una
 * comodità e il confine è il server, che rifiuta comunque.
 */
@ControllerAdvice(annotations = Controller.class)
public class PlanFeaturesAdvice {

    private final CurrentUserProvider currentUser;
    private final PlanFeatures features;

    public PlanFeaturesAdvice(CurrentUserProvider currentUser, PlanFeatures features) {
        this.currentUser = currentUser;
        this.features = features;
    }

    @ModelAttribute("planFeatures")
    public PlanFeatures.ForAthlete planFeatures() {
        return currentUser.find().map(user -> features.of(user.id())).orElse(null);
    }
}
