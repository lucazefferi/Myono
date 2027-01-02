package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Le schede proposte dal coach, o perché non ci sono. Niente è scritto finché l'atleta non conferma.
 *
 * @param cards    le schede, nell'ordine in cui si fanno nella settimana; vuote con un errore
 * @param errorKey la chiave della frase da mostrare, o null quando è andata
 * @param needed   the exercises that are there for something the athlete said (01/01): who corrects the cards later leaves them
 */
public record GymDraft(List<GymCard> cards, String errorKey, app.myono.service.GymMethod method, Set<String> needed)
        implements java.io.Serializable {

    private static final long serialVersionUID = 2L;

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate. */
    public GymDraft {
        cards = cards == null ? null : Collections.unmodifiableList(new ArrayList<>(cards));
        needed = needed == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(needed));
    }

    /** Without the method they were designed by. */
    public GymDraft(List<GymCard> cards, String errorKey) {
        this(cards, errorKey, null, Set.of());
    }

    public static GymDraft of(List<GymCard> cards) {
        return new GymDraft(cards, null);
    }

    public static GymDraft problem(String errorKey) {
        return new GymDraft(List.of(), errorKey);
    }

    /** The same cards, with the method Myono chose for them (21/12): «Cosa ho capito» says it. */
    public GymDraft withMethod(app.myono.service.GymMethod chosen) {
        return new GymDraft(cards, errorKey, chosen, needed);
    }

    public GymDraft withNeeded(Set<String> ids) {
        return new GymDraft(cards, errorKey, method, ids);
    }

    public boolean failed() {
        return errorKey != null;
    }
}
