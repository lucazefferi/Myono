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
 * @param waiting   le righe in attesa di questa pagina
 * @param members   le righe degli iscritti di questa pagina
 * @param page      il numero di questa pagina, da zero
 * @param previous  il numero della pagina prima, o null
 * @param next      il numero della pagina dopo, o null
 */
public record AdminUsersPage(long pending, long enrolled, long matches, String query, List<Line> waiting,
        List<Line> members, int page, Integer previous, Integer next) {

    public AdminUsersPage {
        waiting = waiting == null ? null : Collections.unmodifiableList(new ArrayList<>(waiting));
        members = members == null ? null : Collections.unmodifiableList(new ArrayList<>(members));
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
     * @param todayTokens i token del modello di oggi, tutti (in entrata, dalla cache e in uscita), nel giorno di Roma: quelli che
     *                    il freno giornaliero conta (Luca, 27/11: «il numero di token che ha usato quell'utente in quel
     *                    giorno», per vedere se tre domande lunghissime l'hanno fermato)
     * @param monthDollars  la spesa nel mese del piano, dal suo rinnovo (per «Senza limiti» dal primo del mese)
     * @param capDollars    il tetto al mese del piano, o null per «Senza limiti»
     * @param weekPercent   quanto della settimana è speso, da 0 a 100 a passi di cinque, per la barra sotto la riga (28/11:
     *                      «visibile anche nel pannello admin in piccolo sotto ogni utente»); null senza un tetto in dollari
     * @param tokenCap      il tetto in token del giorno del piano, per «token spesi / massimi»; zero se spento
     * @param monthTokens   i token del mese del piano, tutti (28/11: «Pk non metti anche token mese?»); il mese non ha un
     *                      tetto in token
     * @param todayOpens  le aperture di oggi
     * @param monthOpens  le aperture nello stesso mese
     * @param daysSinceSeen da quanti giorni l'ultimo accesso (0 oggi), nel giorno di Roma, o null se non è mai stato
     *                    registrato ({@code users.last_seen_at}, V247)
     * @param seenTime    l'ora dell'ultimo accesso a Roma, «18:42», o null con {@code daysSinceSeen}
     * @param seenOn      da dove l'ultimo accesso, {@code IPHONE}, {@code ANDROID} o {@code WEB} (V255; Luca, 26/11: «da
     *                    dove è stato fatto l'ultimo accesso»), o null se quell'accesso non l'ha detto
     * @param daysSinceJoined da quanti giorni l'account c'è, per chi è in attesa
     * @param suspended   se l'account è sospeso
     * @param adminEmail  se l'account è in attesa con l'email di un admin: la riga non ha «Attiva» e dice che si attiva
     *                    solo a mano (Luca, 22/11; {@code AdminUsers#activate} lo rifiuta comunque)
     */
    public record Line(UUID id, String name, String email, Who who, PlanInForce plan, BigDecimal todayDollars,
            long todayTokens, BigDecimal monthDollars, BigDecimal capDollars, Integer weekPercent, long tokenCap,
            long monthTokens,
            long todayOpens, long monthOpens, Long daysSinceSeen,
            String seenTime, String seenOn, long daysSinceJoined, boolean suspended, boolean adminEmail) {

        /** Se la riga apre il foglio del piano: la propria e quella di un atleta, mai quella di un altro admin. */
        public boolean changeable() {
            return who != Who.OTHER_ADMIN && !suspended;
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

        /** In che misura si dicono i token di oggi: {@code few} sotto mille, {@code thousands}, {@code millions}. */
        public String tokensScale() {
            return scaleOf(todayTokens);
        }

        /** Il numero da scrivere nella sua misura: 640, 412 (mila), 1,2 (milioni, con un decimale). */
        public Number tokensFigure() {
            return figureOf(todayTokens);
        }

        /** La misura del tetto in token del giorno (28/11, «token spesi / massimi»), come quella dei token di oggi. */
        public String tokenCapScale() {
            return scaleOf(tokenCap);
        }

        /** Il tetto in token del giorno, nella sua misura. */
        public Number tokenCapFigure() {
            return figureOf(tokenCap);
        }

        /** La misura dei token del mese, come quella dei token di oggi. */
        public String monthTokensScale() {
            return scaleOf(monthTokens);
        }

        /** I token del mese, nella loro misura. */
        public Number monthTokensFigure() {
            return figureOf(monthTokens);
        }

        /** Il colore della barra sotto la riga, lo stesso della barra del menu ({@link UsageBar#levelFor}). */
        public String weekLevel() {
            return weekPercent == null ? "" : UsageBar.levelFor(weekPercent);
        }

        private static String scaleOf(long tokens) {
            return tokens < 1_000 ? "few" : tokens < 1_000_000 ? "thousands" : "millions";
        }

        private static Number figureOf(long tokens) {
            if (tokens < 1_000) {
                return tokens;
            }
            if (tokens < 1_000_000) {
                return Math.round(tokens / 1_000.0);
            }
            return BigDecimal.valueOf(tokens).divide(BigDecimal.valueOf(1_000_000), 1, java.math.RoundingMode.HALF_UP);
        }

        /** La parola del piano in vigore, la stessa di «I tuoi consensi». */
        public String planKey() {
            return "privacy.plan." + plan.id();
        }
    }
}
