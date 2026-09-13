package app.hybrx.service;

/**
 * Whether a week is on track, merely unplanned, or genuinely late.
 *
 * <p>Three states, and the middle one is the whole reason this type exists. The coach used to be
 * handed a percentage and left to judge: given "0 of 25 km" it wrote <i>"sei in ritardo sulla corsa
 * e questo potrebbe costarti nel lungo periodo"</i> to an athlete who had trained that morning, on a
 * Monday. He replied: <i>"come faccio ad essere in ritardo alla corsa se è lunedì?"</i> He cannot.
 * On day one of seven nothing has happened yet by definition, and a week that has not happened is
 * not a week you are behind on.
 *
 * <p>The distinction is arithmetic, so it belongs in code rather than in a rule the model is asked
 * to remember: <b>does what is still missing fit in the days that remain?</b> If it does, the gap is
 * something to put in the agenda. If it does not, that — and only that — is being behind.
 *
 * <p>Counted in disciplines rather than in kilometres on purpose. Twenty-five kilometres owed means
 * nothing on its own; "running has nothing booked" is one thing to schedule, and it needs one of the
 * days that are left. Two disciplines with nothing booked need two.
 */
enum WeekPace {

    /** Everything the week still owes is already written down. Nothing to chase. */
    COVERED,

    /**
     * Something has nothing booked against it, and there is still room for it.
     *
     * <p>The ordinary state of a Monday, and of most days. It is not a failure and must not be
     * described as one — the useful answer is a day to do it on.
     */
    NOT_PLANNED,

    /**
     * What is left cannot fit in the days that remain.
     *
     * <p>The only state in which "in ritardo" is true. Reachable on a Saturday with three sessions
     * outstanding; unreachable on a Monday, which is the point.
     */
    BEHIND,

    /**
     * La settimana sta chiudendo, e quello che manca non si recupera piu'.
     *
     * <p><b>Il quarto stato, e l'atleta ha spiegato perche' serviva meglio di quanto avrei fatto
     * io:</b> <i>"un allenamento saltato va considerato per cio' che e', saltato, ma non
     * necessariamente deve essere recuperato — sennò nella sua logica, se salto tutti gli
     * allenamenti, domenica mi direbbe di fare tre sedute di palestra, sei km di camminata e venti
     * di corsa per chiudere la settimana?"</i>
     *
     * <p>Con tre soli stati la risposta era si'. {@link #BEHIND} dice "e' un divario da colmare" e
     * invita a nominare cosa tagliare, ma resta un invito a fare: l'aritmetica sottrae e basta, e
     * sull'ultimo giorno la sottrazione produce una lista della spesa. Una settimana che si chiude
     * sotto il bersaglio non e' un compito rimasto da fare: e' una settimana andata cosi', e il
     * posto dove si agisce e' la settimana dopo.
     *
     * <p>Distinto da {@link #BEHIND} perche' sono due consigli opposti. Di mercoledi' con due
     * discipline scoperte "taglia o accorcia" e' il consiglio giusto. Di domenica sera non lo e': non
     * c'e' piu' niente da tagliare, c'e' da prendere atto.
     */
    CLOSING_SHORT;

    /**
     * Reads the week.
     *
     * @param disciplinesNotCovered how many disciplines still owe something that is not booked
     * @param daysLeft              days remaining in the week, today included
     */
    static WeekPace of(int disciplinesNotCovered, int daysLeft) {
        if (disciplinesNotCovered <= 0) {
            return COVERED;
        }
        // Equal fits: two disciplines and two days left is one each, which is tight and possible.
        // Calling that "behind" would be the same mistake in a smaller size.
        if (disciplinesNotCovered <= daysLeft) {
            return NOT_PLANNED;
        }
        /*
          Non ci sta. Restano due risposte opposte, e a separarle e' se c'e' ancora margine per
          trattare.

          Con due o piu' giorni davanti "taglia o accorcia" e' un consiglio: qualcosa si puo' ancora
          spostare, ridurre, mettere in agenda. Sull'ULTIMO giorno non c'e' piu' niente da tagliare -
          quello che manca non entra in una sera - e l'unica risposta onesta e' che la settimana
          chiude sotto il bersaglio.

          La condizione e' stretta apposta: una disciplina sola con un giorno davanti CI STA, ed e'
          l'ultima occasione, non una causa persa. Allargarla a "ultimo giorno, punto" toglierebbe
          all'atleta il "puoi ancora farlo oggi" che e' giusto e utile.
        */
        return daysLeft <= 1 ? CLOSING_SHORT : BEHIND;
    }

    /** Whether the coach may use the word "behind" at all. */
    boolean isLate() {
        return this == BEHIND;
    }

    /** Se la settimana sta finendo e quello che manca non si recupera piu'. */
    boolean isClosingShort() {
        return this == CLOSING_SHORT;
    }
}
