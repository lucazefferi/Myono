package app.myono.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import app.myono.model.PlanInForce;

/**
 * Una pagina di «Utenti», com'è disegnata nella cattura approvata (lotto 2 di DA-FARE §97): i due totali, le righe in
 * attesa e quelle degli iscritti, e i due passi del pager.
 *
 * @param pending   quanti account sono in attesa, in tutto
 * @param enrolled  quanti sono iscritti, in tutto
 * @param matches   quante righe trova la ricerca in tutte le pagine (senza ricerca, tutto l'elenco)
 * @param query     la ricerca scritta in cima, ripulita ({@code AdminUsers#searched}), o null
 * @param arrivals  i nuovi utenti di questa pagina, attivi o in attesa: chi si è iscritto dopo l'«OK» di chi guarda (31/12)
 * @param seenUntil quello che il bottone «OK, li ho visti» segna, l'iscrizione più recente fra i nuovi; null senza il
 *                  bottone: nessun nuovo, una ricerca, o altri nuovi nella pagina dopo
 * @param today     i posti di oggi: quanti account si sono attivati da soli, e il massimo
 * @param waiting   le righe in attesa di questa pagina, già viste
 * @param members   le righe degli iscritti di questa pagina
 * @param page      il numero di questa pagina, da zero
 * @param previous  il numero della pagina prima, o null
 * @param next      il numero della pagina dopo, o null
 */
public record AdminUsersPage(long pending, long enrolled, long matches, String query, List<Line> arrivals,
        java.time.Instant seenUntil, app.myono.service.SelfActivation.Today today, List<Line> waiting,
        List<Line> members, int page, Integer previous, Integer next) {

    public AdminUsersPage {
        arrivals = arrivals == null ? null : Collections.unmodifiableList(new ArrayList<>(arrivals));
        waiting = waiting == null ? null : Collections.unmodifiableList(new ArrayList<>(waiting));
        members = members == null ? null : Collections.unmodifiableList(new ArrayList<>(members));
    }

    /** Tutte le righe di questa pagina, in ordine. */
    public List<Line> lines() {
        return java.util.stream.Stream.of(arrivals, waiting, members).flatMap(List::stream).toList();
    }

    /**
     * La ricerca in coda a un indirizzo della pagina, {@code &q=…} codificata, o niente: ogni collegamento (i fogli, il
     * pager, la X) la porta con sé, o aprire una riga trovata riportava all'elenco intero. Qui e non nel template perché
     * un {@code @{…(q=${null})}} di Thymeleaf scrive {@code ?q} senza valore, invece di toglierlo. Il {@code +} si
     * codifica a mano: {@code UriUtils} lo lascia, e il server lo legge come uno spazio («luca+prova@…» non si trovava).
     */
    public String queryTail() {
        return query == null ? "" : "&q=" + encoded(query);
    }

    /** Un valore per la query di un indirizzo, con il {@code +} codificato (vedi {@link #queryTail}). */
    public static String encoded(String value) {
        return org.springframework.web.util.UriUtils.encodeQueryParam(value, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%2B");
    }

    /** Chi guarda la riga, e quindi cosa ci può fare. */
    public enum Who {
        /** L'admin che guarda: il suo piano, con «Senza limiti». */
        ME,
        /** Un altro admin: in sola lettura (DECISIONI 2026-11-22 (10), punto 7). */
        OTHER_ADMIN,
        /** Un atleta: il piano si cambia. */
        ATHLETE
    }

    /**
     * Una riga.
     *
     * @param email       l'email dell'account, che la pagina scrive solo agli admin (Luca, 22/11: «nel pannello admin devi
     *                    mettere anche l'email»), con {@code th:text}, e mai nel registro
     * @param plan        il piano in vigore
     * @param todayDollars  la spesa dell'AI di oggi
     * @param monthDollars  la spesa nel mese del piano, dal suo rinnovo (per «Senza limiti» dal primo del mese)
     * @param capDollars    il tetto al mese del piano, o null per «Senza limiti»
     * @param figures       oggi, la settimana e il mese: spesa, token e aperture, ognuno sul suo massimo (28/11)
     * @param todayOpens  le aperture di oggi
     * @param monthOpens  le aperture nello stesso mese
     * @param daysSinceSeen da quanti giorni l'ultimo accesso (0 oggi), nel giorno di Roma, o null se non è mai stato
     *                    registrato ({@code users.last_seen_at}, V247)
     * @param seenTime    l'ora dell'ultimo accesso a Roma, «18:42», o null con {@code daysSinceSeen}
     * @param seenOn      da dove l'ultimo accesso, {@code IPHONE}, {@code ANDROID} o {@code WEB} (V255; Luca, 26/11: «da
     *                    dove è stato fatto l'ultimo accesso»), o null se quell'accesso non l'ha detto
     * @param daysSinceJoined da quanti giorni l'account c'è, per chi è nuovo o in attesa
     * @param joinedTime  l'ora dell'iscrizione a Roma, «11:42»
     * @param phone       il telefono detto all'iscrizione, {@code IPHONE} o {@code ANDROID}, o null (31/12)
     * @param pending     se l'account è in attesa: la riga ha «Attiva» e non il foglio del piano
     * @param suspended   se l'account è sospeso
     * @param adminEmail  se l'account è in attesa con l'email di un admin: la riga non ha «Attiva» e dice che si attiva
     *                    solo a mano (Luca, 22/11; {@code AdminUsers#activate} lo rifiuta comunque)
     */
    public record Line(UUID id, String name, String email, Who who, PlanInForce plan, BigDecimal todayDollars,
            BigDecimal monthDollars, BigDecimal capDollars, AdminFigures figures,
            long todayOpens, long monthOpens, Long daysSinceSeen,
            String seenTime, String seenOn, long daysSinceJoined, String joinedTime, String phone,
            boolean pending, boolean suspended, boolean adminEmail) {

        /** Se la riga apre il foglio del piano: la propria e quella di un atleta, mai quella di un altro admin. */
        public boolean changeable() {
            return who != Who.OTHER_ADMIN && !suspended && !pending;
        }

        /**
         * Se la riga si può eliminare dalla pagina: un atleta, in attesa, iscritto o sospeso. Mai la propria (si elimina da
         * «I tuoi dati», con la password) né quella di un altro admin; {@code AdminUsers#deleteAccount} lo rifiuta comunque.
         */
        public boolean deletable() {
            return who == Who.ATHLETE;
        }

        /** Se il tetto è un numero intero di dollari, che si scrive senza decimali («su 3 $», ma «su 2,81 $»). */
        public boolean capWhole() {
            return capDollars != null && capDollars.stripTrailingZeros().scale() <= 0;
        }

        /**
         * The phone a new user's row shows: the one said at sign-up, else the one of the last access, or null. Davide, 01/01:
         * «Android» read as the Android app for someone who signed up from the site on an Android phone.
         */
        public String deviceKey() {
            String device = phone != null ? phone : seenOn;
            return device == null ? null : "admin.users.seenOn." + device;
        }

        /** Whether that phone uses the site or the app, from the last access; null when the row says it already («Web app»). */
        public String viaKey() {
            if (seenOn == null || phone == null && "WEB".equals(seenOn)) {
                return null;
            }
            return "WEB".equals(seenOn) ? "admin.users.via.web" : "admin.users.via.app";
        }

        /** La parola del piano in vigore, la stessa di «I tuoi consensi». */
        public String planKey() {
            return "privacy.plan." + plan.id();
        }
    }
}
