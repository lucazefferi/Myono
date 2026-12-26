package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La generazione del consiglio è il prompt stesso, e non un numero che qualcuno deve ricordarsi.
 *
 * <p><b>Come si arriva qui.</b> Il consiglio è in cache sotto un'impronta dei fatti dell'atleta, e
 * il prompt non è un fatto dell'atleta: cambiarne il testo non muove niente, quindi chi non si
 * allena continua a leggere la frase scritta contro il prompt vecchio. Per quattordici generazioni
 * la soluzione è stata una costante alzata a mano, {@code ADVICE_GENERATION = "g14"}, difesa da un
 * test che ricordava di alzarla — e dimenticata lo stesso, l'ultima volta riferita dall'atleta:
 * <i>«lo vedo sempre uguale»</i>, su una correzione live da ore.
 *
 * <p><b>Un passo umano difeso da un promemoria è un passo umano.</b> Adesso la generazione si
 * calcola dal testo delle istruzioni, e questo test ha smesso di essere un promemoria: verifica che
 * il calcolo sia davvero derivato dal prompt, che cambi quando il prompt cambia, e soprattutto che
 * <b>non</b> cambi per nient'altro — perché un'impronta che si muove da sola farebbe riscrivere ogni
 * casella a ogni visita, e ogni riscrittura è una chiamata pagata.
 */
class ThePromptDecidesItsOwnGenerationTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

    private static Object read(String name) throws Exception {
        Field field = DashboardCommentService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static String digest(String text) throws Exception {
        Method method = DashboardCommentService.class
                .getDeclaredMethod("shortDigest", String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, text);
    }

    /**
     * L'impronta è quella delle istruzioni, e di nient'altro.
     *
     * <p>Ricalcolata qui dagli stessi testi: se qualcuno scrivesse un valore a mano — tornando di
     * fatto alla costante di prima — questo confronto non tornerebbe.
     *
     * <p>I testi sono quattro e non più due, e i due in più sono le istruzioni dei blocchi
     * condivisi. Non è un dettaglio di contabilità: la correzione che ha fatto contare al coach le
     * calorie bruciate <b>è</b> una di quelle frasi, e lasciandola fuori sarebbe arrivata solo a
     * chi si fosse allenato o avesse mangiato dopo il rilascio.
     */
    @Test
    @DisplayName("la generazione è calcolata dal testo del prompt, non scritta")
    void theGenerationIsDerivedFromThePrompt() throws Exception {
        String atteso = "p" + digest((String) read("COMMENT_RULES")
                + (String) read("JUDGE_BY_EXERCISES")
                // Come si legge una seduta secondo quanti dati ha (22/11): in DashboardCommentService.
                + (String) read("READ_THE_DETAIL") + (String) read("ONLY_THE_BASICS")
                // La lettura di ogni superficie, la chat vista dalla home, il mangiare nel consiglio in testa (22/11).
                + TheReading.INSTRUCTIONS + HomeAndChat.CHAT_FOR_THE_HOME + (String) read("EATING_ON_THE_HEADLINE")
                + EnergyBalanceFacts.INSTRUCTIONS
                + RecoveryFacts.INSTRUCTIONS + RecoveryFacts.HEART_INSTRUCTIONS
                // Le regole che restano dentro (02/11): un riquadro scritto prima poteva ancora citarne una.
                // Gli obblighi sul dolore (15/11): un riquadro scritto prima non chiudeva con «non sono un dispositivo medico».
                + SecureCoachPrompt.WHEN_IT_HURTS
                // Le cautele una volta per tutte le superfici (30/11): nel blocco dei dolori.
                + OpenInjuries.ALREADY_EXPLAINED
                + SecureCoachPrompt.HOW_MYONO_DECIDES
                + SecureCoachPrompt.HEALTH_BOUNDARY
                + DashboardCommentService.SPLIT_IS_THE_PLAN + DashboardCommentService.NO_HEADING
                + DashboardCommentService.TALK_ABOUT_WHAT_WAS_RUN
                // Il trail accanto alle corse (16/10): un'istruzione condivisa, in un altro file.
                + TrailReading.INSTRUCTIONS
                // I giorni a parole (28/10): la regola delle risposte, in AthleteLanguage.
                + AthleteLanguage.SPOKEN_DAYS
                // Una gara corsa chiude il suo obiettivo (02/11): le date segnate e gli obiettivi, in due classi loro.
                + MarkedDates.HEADER + MarkedDates.RULES + MarkedDates.SETTLED + MarkedDates.NO_RACE_AHEAD
                + GoalsAndRaces.HEADER + GoalsAndRaces.INSTRUCTIONS + GoalsAndRaces.SETTLED
                // Senza un piano aperto (18/12): in OpenPlans.
                + OpenPlans.NONE_OPEN
                // Chi è l'atleta, e di farlo sentire (07/11): in AthleteBasics.
                + AthleteBasics.INSTRUCTIONS
                // Le sedute di oggi e di domani lette per intero (13/11, DA-FARE §58): in ScheduledSessions.
                + ScheduledSessions.HEADER + ScheduledSessions.CLASH
                // Una seduta che carica un posto che fa male oggi, e cosa farne (01/12): in ScheduledSessions.
                + ScheduledSessions.HURTS + ScheduledSessions.HURTS_TODAY
                // Lo sport «Altro» col suo nome, letto o da giudicare (14/11): in ScheduledSessions.
                + ScheduledSessions.OWN_SPORT + ScheduledSessions.OWN_SPORT_READ
                // La seduta che è il test del suo giorno (13/11): in MarkedDates.
                + MarkedDates.THE_TEST
                // La seduta chiusa da un'altra scheda, e il test non fatto (12/12): in ScheduledSessions.
                + ScheduledSessions.DONE_WITH_ANOTHER + ScheduledSessions.TEST_NOT_DONE
                + DashboardCommentService.FRESH_INJURY_NO_ASK
                // I giorni di riposo senza le ore (13/11): in DaysOff.
                + DaysOff.HEADER
                // La forma del consiglio in testa, l'argomento di ogni riquadro e la seduta rimasta aperta (revisione
                // del 22/11): scritti nel codice che costruisce il prompt, ne erano fuori.
                + DashboardCommentService.HEADLINE_SECTION + DashboardCommentService.everySubjectRule()
                + DashboardCommentService.AN_OPEN_SESSION_TODAY + DashboardCommentService.AN_OPEN_SESSION_BEFORE
                // Il testo che resta tutto il giorno (27/11): l'impronta dei riquadri non porta più la fascia.
                + AthleteMoment.HOLDS_FOR_THE_DAY
                // Una corsa contro il suo record (26/12): una valutazione scritta prima non diceva il test più lento.
                + DashboardCommentService.AGAINST_THE_RECORD);

        assertThat(read("PROMPT_FINGERPRINT"))
                .as("l'impronta deve venire dalle istruzioni, altrimenti è di nuovo un numero"
                        + " che qualcuno deve ricordarsi di alzare")
                .isEqualTo(atteso);
    }

    /**
     * Un'istruzione di un blocco condiviso muove l'impronta come una del prompt principale.
     *
     * <p>Il controllo che conta davvero: la frase può stare in un altro file, ma se dice al modello
     * come rispondere allora riscriverla deve ritirare le frasi scritte contro la versione
     * precedente. Senza, la correzione resta invisibile finché non si muove un fatto — che è il
     * difetto per cui questa impronta esiste.
     */
    @Test
    @DisplayName("riscrivere un blocco condiviso ritira i consigli vecchi")
    void aSharedBlockCountsAsAnInstruction() throws Exception {
        String base = (String) read("COMMENT_RULES") + (String) read("JUDGE_BY_EXERCISES");

        assertThat(digest(base + EnergyBalanceFacts.INSTRUCTIONS + RecoveryFacts.INSTRUCTIONS))
                .as("le istruzioni dei blocchi condivisi devono pesare sull'impronta")
                .isNotEqualTo(digest(base))
                .isNotEqualTo(digest(base + RecoveryFacts.INSTRUCTIONS))
                .isNotEqualTo(digest(base + EnergyBalanceFacts.INSTRUCTIONS));
    }

    /** Due testi diversi, due impronte diverse: è tutto quello che serve perché funzioni. */
    @Test
    @DisplayName("cambiare una parola cambia la generazione")
    void oneChangedWordMovesIt() throws Exception {
        assertThat(digest("Dai un consiglio, non un riassunto."))
                .isNotEqualTo(digest("Dai un consiglio, non un riassunto!"));
    }

    /**
     * E non cambia per nient'altro: questa è la garanzia sul costo.
     *
     * <p>Otto cifre esadecimali e una {@code p} davanti. Se ci finisse dentro una data, un id
     * dell'atleta o un numero casuale, ogni visita alla dashboard troverebbe un'impronta diversa da
     * quella salvata e riscriverebbe tutte e cinque le caselle — cinque chiamate al modello per
     * apertura, contro un tetto di venticinque interazioni al giorno. Il difetto sarebbe una
     * bolletta, non una frase sbagliata, e nessuno lo vedrebbe guardando lo schermo.
     */
    @Test
    @DisplayName("la generazione non dipende dall'atleta né dall'orologio")
    void itDependsOnNothingThatMoves() throws Exception {
        assertThat((String) read("PROMPT_FINGERPRINT"))
                .as("un'impronta che si muove da sola riscrive cinque caselle a ogni visita")
                .matches("^p[0-9a-f]{8}$");
    }

    /**
     * E il passo a mano non c'è più.
     *
     * <p>Controllo su un'assenza, quindi ristretto alla forma della dichiarazione e non alla parola:
     * il nome vecchio compare ancora nei commenti che raccontano com'era, ed è giusto che ci resti.
     */
    @Test
    @DisplayName("non c'è più una generazione da alzare a mano")
    void nobodyHasToRememberAnything() throws IOException {
        String source = Files.readString(SERVICE, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//[^\n]*", "");

        assertThat(source)
                .as("una costante dichiarata a mano è il passo che questo cambiamento ha tolto")
                .doesNotContain("ADVICE_GENERATION =");
    }
}
