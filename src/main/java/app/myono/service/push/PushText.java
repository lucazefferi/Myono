package app.myono.service.push;

import app.myono.service.CoachReplyRenderer;

/**
 * Il testo di una notifica dal messaggio del coach (27/11): le prime righe, come testo, che stanno nelle tre righe della
 * schermata di blocco. Il titolo è sempre «Myono» (Davide, 27/11: «Notifica deve mostrare Myono non coach»).
 */
public final class PushText {

    /** Il titolo, nelle due lingue: il nome dell'app. */
    public static final String TITLE = "Myono";

    /**
     * Quanti caratteri al più: tre righe della schermata di blocco di un iPhone, dove Apple taglia comunque. Su Android la
     * notifica aperta li mostra tutti, chiusa tre righe ({@code BigTextStyle}).
     */
    public static final int MOST = 180;

    private PushText() {
    }

    /**
     * Le prime righe del messaggio, dal suo HTML già reso ({@link CoachReplyRenderer#toSafeHtml}): le tabelle e il codice
     * fuori, le fini di titolo e di paragrafo come pause, mai una parola tagliata a metà. Vuoto per un messaggio senza testo,
     * che non manda niente.
     */
    public static String of(String html) {
        String heard = CoachReplyRenderer.toSpokenText(html, Integer.MAX_VALUE, null);
        if (heard.length() <= MOST) {
            return heard;
        }
        String kept = heard.substring(0, MOST - 1);
        int space = kept.lastIndexOf(' ');
        return (space > MOST / 2 ? kept.substring(0, space) : kept).strip() + "…";
    }
}
