package app.myono.dto;

/**
 * Quanto puo' essere lungo ogni campo di testo, scritto una volta per il server e per la pagina.
 *
 * <p>Chiesto cosi': <i>«metti dei limiti a tutte le input di testo»</i>, e <i>«tutti i controlli devono
 * essere speculari sia be che fe»</i>. Prima i limiti c'erano quasi dappertutto, ma due volte: un
 * numero scritto a mano nel template ({@code maxlength="120"}) e un altro, scritto altrove, nel
 * servizio che salva. Coincidevano per diligenza, non per costruzione - e dove il servizio non aveva
 * niente (il nome di un infortunio, il nome di un record, la nota del feedback sul programma) una
 * richiesta scritta a mano arrivava a una colonna {@code VARCHAR} troppo corta e diventava un 500.
 *
 * <p>Adesso il template legge da qui ({@code th:maxlength="${T(app.myono.dto.TextLimits).X}"}) e il
 * server applica la stessa costante. {@code EveryTextFieldIsBoundOnBothSidesTest} rifiuta un campo di
 * testo senza limite o con un numero scritto a mano, e una costante che nessun codice del server usa.
 *
 * <p>Il browser si ferma mentre si scrive; il server, per chi manda la richiesta a mano, taglia i testi
 * liberi e rifiuta i numeri scritti come testo, come faceva gia' dove il controllo c'era. Un numero
 * non si accorcia: «12,55» tagliato a «12,5» e' un altro numero, detto senza avvisare.
 *
 * <p>Dove una colonna ha una lunghezza, il limite e' quella lunghezza o meno, mai di piu'.
 */
public final class TextLimits {

    // ---------- account ----------

    /** RFC 5321; {@code users.email VARCHAR(320)}. */
    public static final int EMAIL = 320;
    /** {@code users.display_name VARCHAR(80)}. */
    public static final int DISPLAY_NAME = 80;
    /**
     * La ricerca di «Utenti», degli admin (22/11): un nome e un cognome, o un'email, con spazio d'avanzo. Non va in una
     * colonna: il server taglia il resto ({@code AdminUsers#searched}), così un indirizzo lungo non fa una query lunga.
     */
    public static final int ADMIN_SEARCH = 100;
    /** Nome e cognome di chi accetta l'NDA (V214): {@code agreements.first_name} e {@code last_name VARCHAR(60)}. */
    public static final int PERSON_NAME = 60;
    /**
     * Il massimo di BCrypt, che legge i primi 72 <b>byte</b> e ignora il resto. La pagina conta
     * caratteri e il server byte: una password con lettere accentate puo' passare la pagina ed essere
     * rifiutata dal server, con il suo messaggio. Il contrario non succede mai.
     */
    public static final int PASSWORD = 72;
    /** La lunghezza minima di una password nuova. */
    public static final int PASSWORD_MIN = 10;

    // ---------- coach ----------

    /**
     * Una domanda scritta in chat. Raddoppiata il 23/10 (era 2.000): dettata al microfono, una domanda con i dolori, la
     * seduta e il contesto passava i 2.000 caratteri, e il server la rifiutava come troppo lunga - <i>«il messaggio che
     * io posso inviare in chat al coach ha un limite massimo [...] allungarlo, raddoppiarlo»</i>. Quattromila caratteri
     * sono circa mille token in piu' in una domanda: il prezzo di una risposta, non di un abuso.
     */
    public static final int CHAT_QUESTION = 4_000;
    /** La domanda veloce sotto a un riquadro o dentro alla seduta, che apre la chat. */
    public static final int QUICK_QUESTION = 500;
    /** Una nota del coach, scritta dall'atleta o corretta da lui. */
    public static final int MEMORY_NOTE = 500;
    /** L'obiettivo raccontato a parole nell'iscrizione: diventa una nota, quindi quanto una nota. */
    public static final int GOAL_TEXT = MEMORY_NOTE;
    /** Le note dell'iscrizione, una per riga: fino a dieci note intere, con i loro a capo. */
    public static final int ONBOARDING_NOTES = 10 * (MEMORY_NOTE + 1);
    /** Il dettaglio di un obiettivo («maratona sotto le 3:30»). */
    public static final int GOAL_DETAIL = 300;
    /** Ciascuna delle tre risposte libere del profilo: intenzione, limiti, condizioni alimentari. */
    public static final int INTAKE_TEXT = 600;
    /**
     * What the athlete wants from their gym cards, in their words (04/10). A thousand since 23/12: it was 300, and a request
     * dictated for three cards was cut in half on its way to the coach, who never read «at the start of every card an
     * exercise for the abs». About 300 tokens in a call of 12,000. Not a column: it lives in the request and the session.
     */
    public static final int GYM_PREFERENCES = 1_000;
    /** What the athlete adds for a run or trail card written by Myono (12/12): a few lines, like the gym's wishes. */
    public static final int RUN_WISHES = 300;
    /** «Ripianifica la settimana»: perché e come, a parole (30/10). Poche righe: è una domanda, non un diario. */
    public static final int WEEK_REQUEST = 400;
    /**
     * Il riquadro di «Nuovo piano» (05/11): quello che l'atleta vuole che il piano tenga in conto. Dettato come le schede di
     * palestra, due passi prima, e lungo uguale (23/12: erano 400).
     */
    public static final int PLAN_NOTE = GYM_PREFERENCES;

    // ---------- la cartolina da condividere ----------

    /**
     * Il nome dell'allenamento scritto sulla cartolina («Ripetute», «Easy Run», «Corsa compromessa»): una riga sola sotto alle
     * cifre (Luca, 01/10). Ventidue caratteri stanno in una riga anche tutti maiuscoli e larghi, nel carattere piu' largo dei
     * due; oltre, la tela restringe la riga invece di andare a capo. Non arriva al server: si scrive e si disegna nel telefono.
     */
    public static final int STORY_NAME = 22;

    /**
     * I km del tapis roulant scritti nel riepilogo della corsa dal vivo (lotto 1b, 10/10): «300,00» al piu'. Il testo resta
     * sul telefono - run.js ne fa i metri, e al server parte un numero, che controlla da se' (1-300 km, la velocita' per
     * sport) -, quindi non c'e' un lato server che legga questo limite.
     */
    public static final int TYPED_KM = 6;

    // ---------- alimentazione ----------

    /** Un pasto scritto a parole, e la sua correzione. */
    public static final int MEAL_TEXT = 300;
    /** Il nome di un pasto nella dieta scritta. */
    public static final int DIET_MEAL_NAME = 60;
    /**
     * Un alimento nella dieta scritta; e dal 03/11 il nome di un alimento stimato in un pasto, che il server taglia qui
     * ({@code nutrition_entry_items.name VARCHAR(120)}).
     */
    public static final int DIET_FOOD = 120;
    /**
     * La quantita' di un alimento («80 g», «un cucchiaio»), nella dieta scritta e in un pasto stimato
     * ({@code nutrition_entry_items.quantity VARCHAR(40)}).
     */
    public static final int DIET_AMOUNT = 40;
    /** L'alternativa a un pasto. */
    public static final int DIET_ALTERNATIVE = 200;

    // ---------- analisi ----------

    /** Il nome di un esame; {@code lab_values.name VARCHAR(80)}. */
    public static final int LAB_NAME = 80;
    /** Il nome che l'atleta dà a una voce delle analisi; {@code lab_reports.name VARCHAR(80)}. */
    public static final int LAB_REPORT_NAME = 80;
    /** Il laboratorio di un referto; {@code lab_reports.lab VARCHAR(80)}. */
    public static final int LAB_PLACE = 80;
    /** Gli appunti dell'atleta su una voce delle analisi; {@code lab_reports.notes VARCHAR(2000)}. */
    public static final int LAB_NOTES = 2_000;
    /** L'unità di un valore («ng/mL»); {@code lab_values.unit VARCHAR(24)}. */
    public static final int LAB_UNIT = 24;
    /**
     * Un valore o un estremo del riferimento, come si scrive: «1.234,5». {@code NUMERIC(12, 4)} tiene otto cifre prima
     * della virgola e quattro dopo, e dodici caratteri ci stanno con i separatori.
     */
    public static final int LAB_NUMBER = 12;

    // ---------- referti medici ----------

    /** Il nome di un referto; {@code medical_reports.name VARCHAR(80)}. */
    public static final int REPORT_NAME = 80;
    /** Il centro che ha fatto l'esame; {@code medical_reports.center VARCHAR(80)}. */
    public static final int REPORT_CENTER = 80;
    /** Il testo di un referto; {@code medical_reports.body}, con il suo {@code CHECK}. */
    public static final int REPORT_BODY = 12_000;

    // ---------- date segnate ----------

    /** Il nome di una data segnata. */
    public static final int EVENT_TITLE = 120;
    /** La nota di una data segnata. */
    public static final int EVENT_NOTE = 300;

    // ---------- allenamento ----------

    /** Il nome di una scheda di palestra. */
    public static final int PLAN_NAME = 120;
    /**
     * I campi di una serie di un blocco di una scheda non di palestra (V149, le serie da V157): il passo («4:38/km»,
     * «Z2»), i metri («100000»), il tempo («10:00:00») e il recupero («60:00», e dal 19/10 «1' 30''» o «90 sec», che con
     * cinque caratteri si fermavano a meta'). I numeri li legge {@code BlockFields}, che rifiuta quello che non sa leggere.
     */
    public static final int BLOCK_TARGET = 40;

    /** The name of a block of another sport («Shadow boxing»), and how it is done (V285). */
    public static final int BLOCK_TITLE = 60;
    public static final int BLOCK_HOW = 400;

    /** What the athlete adds for Myono when it writes a card of another sport. */
    public static final int SPORT_CARD_WISHES = 400;
    public static final int BLOCK_DISTANCE = 9;
    public static final int BLOCK_DURATION = 8;
    public static final int BLOCK_RECOVERY = 8;

    /** Le ripetizioni di una serie di un blocco (V272): «999 rip». I chili usano {@link #SET_WEIGHT}, come la palestra. */
    public static final int BLOCK_REPS = 7;
    /** Il nome di un piano di allenamento ({@code macro_cycles.title}, V128). */
    public static final int TRAINING_PLAN_TITLE = 120;
    /** Lo sport da migliorare, scritto dall'atleta ({@code macro_cycles.sport_name}, V128). */
    public static final int TRAINING_PLAN_SPORT = 60;

    /** Il nome di uno sport che l'app non ha, in «Nuova seduta» e in «Scegli la scheda» (08/11, V222), e dal 28/11 la disciplina scritta nell'ingresso (V261). */
    public static final int OTHER_SPORT_NAME = 40;
    /** Il nome di un esercizio. */
    public static final int EXERCISE_NAME = 120;
    /** La variante di un esercizio, scritta dall'atleta («braccio singolo», «con sbarra»; 23/12, V302). */
    public static final int EXERCISE_VARIANT = app.myono.model.ExerciseVariant.MAX;
    /** Le note di un esercizio nella scheda. */
    public static final int EXERCISE_NOTES = 300;
    /** Le ripetizioni di una serie, che sono testo: «8», «8-10», «max». */
    public static final int SET_REPS = 20;
    /**
     * Il carico di una serie come si scrive, con la virgola o con il punto: «1000,00» al massimo
     * ({@code NUMERIC(6,2)} fino a 1000). È un campo di testo dal 26/09, perché in un campo numerico
     * la virgola si perdeva e «62,5» diventava 625 ({@code SetFields.WEIGHT_PATTERN}).
     */
    public static final int SET_WEIGHT = 7;
    /**
     * Il recupero di una serie come si scrive, in secondi interi: «3600» al massimo. Un campo di testo
     * dal 26/09, come il carico: in un campo numerico «1,5» diventava 15 ({@code SetFields.REST_PATTERN}).
     */
    public static final int SET_REST = 4;
    /** The rest of a set of a plan, which can be a range: «3600 / 3600» ({@link SetFields#PLAN_REST_PATTERN}). */
    public static final int PLAN_SET_REST = 11;
    /**
     * Quante serie di un esercizio, come si scrive nel foglio «Sostituisci per oggi»: due cifre, da 1 a 20
     * ({@code WorkoutSessionService.MAX_SETS_PER_EXERCISE}).
     */
    public static final int SET_COUNT = 2;
    /**
     * Una casella del tempo effettivo (ore, minuti o secondi), come si scrive: due cifre al massimo.
     * Un campo di testo dal 26/09, come il recupero: in un campo numerico «5.0» passava il browser e
     * non il server, e la pagina rispondeva 404 ({@code EffectiveTimeForm}).
     */
    public static final int TIME_BOX = 2;
    /**
     * I minuti della durata stimata di una gara: fino a 1440, quattro cifre. Una casella di testo dal
     * 27/09: in una numerica «1.0» nelle ore era una pagina 404 ({@code EventDuration}).
     */
    public static final int EVENT_MINUTES = 4;
    /** La nota dell'atleta su un esercizio, durante la seduta. */
    public static final int EXERCISE_NOTE = 500;
    /** Le note di tutta la seduta. */
    public static final int WORKOUT_NOTES = 2_000;
    /** La descrizione di un'attivita' inserita a mano. */
    public static final int MANUAL_ACTIVITY_DESCRIPTION = 120;
    /** La nota di una seduta programmata, e il perche' di una seduta saltata. */
    public static final int PLANNED_NOTE = 300;
    /** I km di una seduta programmata, come si scrivono: «12,5». */
    public static final int PLANNED_DISTANCE_KM = 6;
    /** I minuti di una seduta programmata. */
    public static final int PLANNED_DURATION_MIN = 3;
    /** I km settimanali di partenza di un programma. */
    public static final int BASELINE_KM = 6;
    /**
     * La nota del feedback su una settimana del programma; {@code macro_cycle_feedback.note
     * VARCHAR(600)}.
     */
    public static final int PROGRAMME_FEEDBACK = 600;
    /**
     * Un numero delle discipline nell'iscrizione e negli obiettivi: sedute e km a settimana, i due
     * massimali.
     */
    public static final int DISCIPLINE_NUMBER = 5;
    /**
     * I km a settimana di una disciplina sulla pagina degli obiettivi, come si scrivono: «1999,5».
     * Un campo di testo dal 26/09 (taglio 6): in un campo numerico «12,5» diventava 125, valido, e si
     * salvava in silenzio ({@code DisciplineChoice.KM_PATTERN}).
     */
    public static final int WEEKLY_KM = 7;
    /**
     * Il peso del corpo come si scrive, la pesata e il peso target: «400,00» al massimo. Un campo di
     * testo dal 26/09 (taglio 6): in un campo numerico «62,5» diventava 625 ({@code BodyWeightField}).
     */
    public static final int BODY_WEIGHT = 6;
    /**
     * L'altezza e le tre circonferenze del profilo come si scrivono: «168,50» al massimo. Campi di testo
     * dal 27/09 (taglio 9, D2): in un campo numerico «168,5» diventava 1685 ({@code BodyMeasureField}).
     */
    public static final int BODY_MEASURE = 6;
    /**
     * La frequenza cardiaca massima del profilo come si scrive: tre cifre, un numero intero. Un campo di
     * testo dal 27/09 (taglio 9): in un campo numerico «187,5» diventava 1875
     * ({@code ProfileController.MAX_HR_PATTERN}).
     */
    public static final int HEART_RATE = 3;
    /**
     * Le sedute a settimana e gli anni d'allenamento dell'iscrizione come si scrivono: due cifre, un numero intero.
     * Campi di testo dal 27/09 (taglio 10, D6): un campo numerico ha sempre uno step, e dentro una riga che il foglio
     * di stile nasconde «2,5» anni fermava «Avanti» senza una parola ({@code OnboardingController.wholeUpTo}).
     */
    public static final int WHOLE_COUNT = 2;

    /**
     * Una data scritta come la si dice, «14/05/1994»: dieci caratteri. La nascita nella piega del nome della
     * configurazione, di testo dal 03/10 (verifiche del taglio 10, regole 2.6): un campo data scritto a meta' fermava
     * «Avanti» dentro la piega chiusa ({@code ProfileController.readDate}).
     */
    public static final int TYPED_DATE = 10;

    // ---------- gare e storico ----------

    /** La distanza di un risultato in km, come si scrive: «42,195». */
    public static final int RESULT_DISTANCE_KM = 7;
    /** Il battito medio di un risultato. */
    public static final int RESULT_HEART_RATE = 3;
    /**
     * Il dislivello di un risultato in metri, come si scrive: «29999,9», quanto tiene la colonna
     * ({@code NUMERIC(6,1)}) e dice {@code RaceResultForm.ELEVATION_PATTERN}. Era 6: la forma lasciava
     * passare «12000,5», la casella smetteva di prendere l'ultima cifra e il server rifiutava il risultato
     * intero (verifica del codice del taglio 8, 27/09).
     */
    public static final int RESULT_ELEVATION = 7;

    /** I chili o le ripetizioni di un'alzata del test di forza, e i minuti del secondo tempo del nuoto (03/11): «187,5». */
    public static final int RESULT_LIFT = 5;
    /** Il nome di un infortunio; {@code athlete_injuries.name VARCHAR(120)}. */
    public static final int INJURY_NAME = 120;
    /** La nota di un infortunio; {@code athlete_injuries.note VARCHAR(1000)}. */
    public static final int INJURY_NOTE = 1_000;
    /** Il nome di un record scritto a mano; {@code athlete_records.label VARCHAR(120)}. */
    public static final int RECORD_LABEL = 120;
    /** Il valore di un record scritto a mano, come si scrive: «142,5». */
    public static final int RECORD_VALUE = 12;

    /** I chilometri di una distanza piu' lunga (05/10): fino a 999. */
    public static final int RECORD_KM = 3;
    /** Le considerazioni dell'atleta su un risultato di gara. */
    public static final int RESULT_NOTE = 1_000;

    // ---------- check-up ----------

    /** Ciascuna risposta libera del check-up. */
    public static final int CHECKIN_FEEDBACK = 500;

    private TextLimits() {
    }

    /**
     * Il testo libero come il server lo tiene: senza spazi ai bordi, al piu' {@code most} caratteri,
     * null se vuoto. Per chi scrive dalla pagina non cambia niente, perche' il browser si e' gia'
     * fermato allo stesso numero.
     */
    public static String clip(String typed, int most) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        String clean = typed.strip();
        return clean.length() <= most ? clean : clean.substring(0, most);
    }

    /**
     * The athlete's words on one line, for a prompt the model reads line by line.
     *
     * <p>A note, or the reason for a skipped session, is one line of a block the server writes: a
     * newline inside it would end the server's line and start one the model takes for ours (analisi di
     * sicurezza del 03/10). Runs of whitespace become one space; null stays null.
     */
    public static String oneLine(String typed) {
        return typed == null ? null : typed.strip().replaceAll("\\s+", " ");
    }

    /**
     * Vero quando un numero scritto come testo sta nel suo limite, e quindi si puo' leggere.
     *
     * <p>Si chiede <b>prima</b> di costruire il numero. Sui campi corti chiude anche la forma
     * {@code 1e-9999…}, che {@code BigDecimal.setScale} impiega secondi o minuti a calcolare: in sei o
     * sette caratteri l'esponente non puo' essere grande. Sui campi piu' lunghi non basta, e quella e'
     * una correzione a parte (scan di produzione S-022). Un vuoto sta nel limite: e' il chiamante a
     * decidere se un campo vuoto va bene.
     */
    public static boolean fits(String typed, int most) {
        return typed == null || typed.strip().length() <= most;
    }
}
