package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Le schede proposte dal coach, o perché non ci sono. Niente è scritto finché l'atleta non conferma.
 *
 * @param cards    le schede, nell'ordine in cui si fanno nella settimana; vuote con un errore
 * @param errorKey la chiave della frase da mostrare, o null quando è andata
 */
public record GymDraft(List<GymCard> cards, String errorKey, app.myono.service.GymMethod method)
        implements java.io.Serializable {

    private static final long serialVersionUID = 2L;

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate. */
    public GymDraft {
        cards = cards == null ? null : Collections.unmodifiableList(new ArrayList<>(cards));
    }

    /** Without the method they were designed by. */
    public GymDraft(List<GymCard> cards, String errorKey) {
        this(cards, errorKey, null);
    }

    public static GymDraft of(List<GymCard> cards) {
        return new GymDraft(cards, null);
    }

    public static GymDraft problem(String errorKey) {
        return new GymDraft(List.of(), errorKey);
    }

    /** The same cards, with the method Myono chose for them (21/12): «Cosa ho capito» says it. */
    public GymDraft withMethod(app.myono.service.GymMethod chosen) {
        return new GymDraft(cards, errorKey, chosen);
    }

    public boolean failed() {
        return errorKey != null;
    }
}
