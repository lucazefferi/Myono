package app.myono.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.model.BodyPlace;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Gli infortuni che l'atleta ha segnato e non ha ancora chiuso, scritti per il coach - in un posto
 * solo, per tutti i coach.
 *
 * <p><b>Il difetto.</b> La pagina Storico → Infortuni scriveva in {@code athlete_injuries} e nessun
 * prompt la leggeva: {@link HistoryAndRecordsService#openInjuries} esisteva, con un javadoc che diceva
 * «è la domanda che serve al coach», e non aveva un solo chiamante (scan di produzione S-059). Un
 * atleta segnava «tendine d'Achille, aperto» e il giorno dopo il coach poteva proporgli ripetute in
 * salita. E un coach che non sa dell'infortunio può dare soltanto il consiglio generico - chiesto
 * così: <i>«bisogna affinare al massimo i consigli che vengono dati, spesso sono troppo generici»</i>.
 *
 * <p><b>Perché una classe e non un metodo privato</b>, come {@link MarkedDates}: un blocco che vive
 * dentro una superficie è un blocco che le altre non hanno. Lo leggono la chat, i riquadri della
 * home, il coach della palestra e la scheda scritta da Myono (fino al 09/10 anche la settimana proposta), e
 * {@code EveryCoachKnowsTheInjuriesTest} rifiuta il coach che se lo dimentica.
 *
 * <p><b>E i dolori detti alla chat</b> (05/10, {@code pain_reports}): nello stesso blocco perché arrivino agli stessi
 * coach, detti come dolori e non come infortuni.
 *
 * <p><b>I giorni li conta Java</b>, non il modello: «da 13 giorni» e non una data da cui sottrarre.
 * Il nome e la nota sono testo dell'atleta, quindi dati e mai istruzioni, come ogni nota.
 */
@Component
public class OpenInjuries {

    /**
     * Quanti infortuni aperti arrivano al prompt, dal più recente. Oltre, una riga dice quanti ne
     * restano: il coach sa che ci sono e chiede, invece di ignorarli in silenzio.
     */
    static final int MOST = 12;

    /** Quanto della nota arriva al prompt. La nota intera sta sulla pagina; qui serve il senso. */
    static final int NOTE_CHARS = 240;

    private final HistoryAndRecordsService history;
    private final PainReportRepository pains;

    public OpenInjuries(HistoryAndRecordsService history, PainReportRepository pains) {
        this.history = history;
        this.pains = pains;
    }

    /** Il blocco per questo atleta, o niente quando non ha infortuni aperti né dolori detti alla chat. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        List<PainReportRepository.PainReport> open = pains.openFor(userId);
        appendTo(text, history.openInjuries(userId), open, today);
        appendPains(text, open, today);
        // Una lettura sola quando non c'è niente; il fuso solo per dire l'ora di quello che c'è. Senza un giorno di
        // riferimento non si dice quando: le prove che non lo danno.
        if (today == null) {
            return;
        }
        List<PainReportRepository.Passed> passed = pains.passedSince(userId,
                today.minusDays(PASSED_FOR_DAYS + 1L).atStartOfDay(java.time.ZoneOffset.UTC).toInstant());
        if (passed != null && !passed.isEmpty()) {
            appendPassed(text, passed, today, clock == null ? java.time.ZoneOffset.UTC : clock.zoneOf(userId));
        }
    }

    /**
     * Un posto che oggi fa male: un dolore aperto, o la zona di un infortunio che limita ancora ({@link InjuryWindow#stillLimits}).
     *
     * @param intensity il numero del dolore, da 1 a 10; 0 per un infortunio, che non ne ha uno
     */
    public record Hurt(BodyArea area, BodyArea.Side side, int intensity, boolean injury) {
    }

    /**
     * A place to mark on the silhouette of the home (23/12): a pain on the place of its area, an injury where the coach read it
     * is ({@link AthleteInjury#placeRead}).
     *
     * @param intensity from 1 to 10 for a pain; 0 for an injury, which has none
     */
    public record Mark(BodyPlace place, BodyArea.Side side, int intensity, boolean injury) {
    }

    /**
     * The names of an injury of the collarbone (23/12, Luca, with an acromioclavicular dislocation drawn on the deltoid): the area
     * is the shoulder, the place is not. The subacromial ones are of the shoulder. Only until the coach has read the injury.
     */
    private static final java.util.regex.Pattern COLLARBONE = java.util.regex.Pattern.compile(
            "(?<!sub)(?<!sub[- ])acromi|clavic|clavear|collar ?bone|\\bac[- ]joint\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * I posti che fanno male oggi, per dire accanto a ogni seduta di oggi e di domani se la carica (01/12,
     * {@link ScheduledSessions}). Luca: <i>«se io segnalo un dolore forte alle gambe e oggi ho in programma corsa e ripetute,
     * deve capirlo»</i>. Anche un dolore da 1 a 2, che in palestra alleggerisce gli esercizi sulla zona (Luca, 01/12); un
     * infortunio oltre i giorni della sua natura, o con cui l'atleta convive, no.
     */
    public List<Hurt> hurting(UUID userId, LocalDate today) {
        return hurting(userId, today, null, null);
    }

    /** The same from what the page has read (23/12); null to read it here. */
    List<Hurt> hurting(UUID userId, LocalDate today, List<PainReport> openPains, OnePageReads reads) {
        List<PainReport> open = openPains != null ? openPains : pains.openFor(userId);
        List<Hurt> hurts = new java.util.ArrayList<>();
        for (PainReport pain : open) {
            hurts.add(new Hurt(pain.area(), pain.side(), pain.intensity(), false));
        }
        for (AthleteInjury injury : openInjuries(userId, reads)) {
            if (today != null && InjuryWindow.stillLimits(injury, open, today)) {
                injury.zones().forEach(zone -> hurts.add(new Hurt(zone, injury.side(), 0, true)));
            }
        }
        return hurts;
    }

    /**
     * Where the silhouette of the home marks the pains and the injuries of today (23/12, Luca, with «Frattura tre costole dx»
     * that it did not show: <i>«Dolori e infortuni vanno sempre letti dal modello e posizionati nella parte corretta della
     * silouette»</i>). The same pains and injuries as {@link #hurting}; an injury is where the coach read it is, and until it
     * is read, or when the reading found no place, where the closed words say. One without a reading of now is asked for.
     */
    List<Mark> marks(UUID userId, LocalDate today, List<PainReport> openPains, OnePageReads reads) {
        List<PainReport> open = openPains != null ? openPains : pains.openFor(userId);
        List<Mark> marks = new java.util.ArrayList<>();
        for (PainReport pain : open) {
            marks.add(new Mark(BodyPlace.of(pain.area()), pain.side(), pain.intensity(), false));
        }
        for (AthleteInjury injury : openInjuries(userId, reads)) {
            if (today == null || !InjuryWindow.stillLimits(injury, open, today)) {
                continue;
            }
            if (!injury.checkIntervalIsCurrent() && events != null) {
                events.publishEvent(new app.myono.event.InjuryToRead(userId, injury.getId()));
            }
            BodyPlace read = injury.placeRead();
            if (read != null) {
                marks.add(new Mark(read, injury.sideRead(), 0, true));
                continue;
            }
            if (injury.getName() != null && COLLARBONE.matcher(injury.getName()).find()) {
                marks.add(new Mark(BodyPlace.COLLARBONE, injury.side(), 0, true));
                continue;
            }
            injury.zones().forEach(zone -> marks.add(new Mark(BodyPlace.of(zone), injury.side(), 0, true)));
        }
        return marks.stream().distinct().toList();
    }

    /** The open injuries, once for the page when there is one ({@link OnePageReads#openInjuries}). */
    private List<AthleteInjury> openInjuries(UUID userId, OnePageReads reads) {
        OnePageReads page = OnePageReads.forThe(reads, userId);
        return page == null ? history.openInjuries(userId) : page.openInjuries(() -> history.openInjuries(userId));
    }

    /** For how many days a new injury is the health subject (13/12): no question about an old note meanwhile. */
    static final int FRESH_DAYS = 14;

    /**
     * Whether an open injury began or was registered in the last {@value #FRESH_DAYS} days (13/12): with a suspected C6
     * fracture just in, the home closed by asking about the left shoulder with dumbbells, from an old note. While one is
     * fresh, no question about an old note, on the home ({@code DashboardCommentService}) or in the chat ({@link NoteFollowUp}).
     */
    static boolean anyFresh(List<AthleteInjury> open, LocalDate today, java.time.ZoneId zone) {
        if (today == null) {
            return false;
        }
        LocalDate since = today.minusDays(FRESH_DAYS);
        for (AthleteInjury injury : open) {
            LocalDate registered = injury.getCreatedAt() == null ? null : injury.getCreatedAt().atZone(zone).toLocalDate();
            if (!injury.getStartedOn().isBefore(since) || registered != null && !registered.isBefore(since)) {
                return true;
            }
        }
        return false;
    }

    /** {@link #anyFresh} for this athlete. */
    public boolean anyFresh(UUID userId, LocalDate today) {
        return anyFresh(history.openInjuries(userId), today, clock == null ? java.time.ZoneOffset.UTC : clock.zoneOf(userId));
    }

    /** Da quanti giorni un dolore passato arriva ai coach (27/11): due settimane, il tempo in cui una nota o un check-up di prima
     * lo può ancora riportare. La tabella lo tiene trenta ({@code NightlyJobs.KEEP_PASSED_PAINS_FOR_DAYS}). */
    static final int PASSED_FOR_DAYS = 14;

    /** Il fuso dell'atleta, per dire «ieri alle 16:31»; null nelle prove che costruiscono la classe a mano (allora UTC). */
    private AthleteClock clock;

    /** Who asks the coach to read an injury the silhouette found unread; null in the tests that build the class by hand. */
    private org.springframework.context.ApplicationEventPublisher events;

    @org.springframework.beans.factory.annotation.Autowired
    public void setEvents(org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public void setClock(AthleteClock clock) {
        this.clock = clock;
    }

    /**
     * I dolori che l'atleta ha detto passati, con quando, detto da Java (27/11). Segnalato: alle 16:31 «ho tolto il dolore
     * (polpaccio, lato destro)», e il buongiorno del mattino dopo parlava ancora della «tensione al polpaccio destro», letta in
     * una nota e nel check-up del giorno prima. Le note, il check-up e le parole di prima di quell'ora sono storia: il dolore
     * è di nuovo attuale solo se l'atleta lo dice dopo, e allora è fra i dolori aperti o in un check-up più recente.
     */
    static void appendPassed(StringBuilder text, List<PainReportRepository.Passed> passed, LocalDate today,
            java.time.ZoneId zone) {
        if (passed == null || passed.isEmpty()) {
            return;
        }
        text.append("\nPAINS THEY SAID HAVE PASSED (the app recorded when):\n");
        passed.stream().limit(MOST).forEach(gone -> {
            text.append("- ").append(gone.area().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            if (gone.side() != BodyArea.Side.NONE) {
                text.append(", ").append(gone.side().name().toLowerCase(java.util.Locale.ROOT));
            }
            text.append(": passed ").append(WhenSaid.of(gone.at(), today, zone)).append('\n');
        });
        text.append("- A note, a check-up or any words about one of these written BEFORE that time are history, not now:")
                .append(" never speak of it as current, and never change a session for it. It is current again only if")
                .append(" the athlete says so after that time - then it is among the open pains or in a newer check-up.\n");
    }

    /**
     * Un'impronta di quello che il blocco dice, per i consigli della home che si riscrivono quando i
     * fatti si muovono. Solo i campi che l'atleta cambia - quale infortunio, da quando, la nota - e
     * mai i giorni contati: quelli cambiano ogni notte, e un'impronta che si muove da sola riscrive
     * tutti i riquadri a ogni visita.
     *
     * <p>I dolori aperti la Home li ha già letti per «Come va?», e l'impronta li rileggeva (15/11, DA-FARE §83): li riceve,
     * e li legge qui solo chi non li ha.
     *
     * @param openPains i dolori aperti dell'atleta, letti in questa richiesta; null per leggerli qui
     */
    public String fingerprint(UUID userId, List<PainReport> openPains) {
        return fingerprint(userId, openPains, LocalDate.now(InjuryWindow.ROME), null);
    }

    /**
     * La stessa impronta, con il giorno dell'atleta (revisione del 30/11): la Home lo passa, ed è quello con cui il blocco dice
     * se un infortunio limita ancora; senza, il giorno di Roma. E gli infortuni dalle letture della pagina, se ci sono (23/12).
     */
    public String fingerprint(UUID userId, List<PainReport> openPains, LocalDate today, OnePageReads reads) {
        StringBuilder facts = new StringBuilder();
        List<PainReport> open = openPains != null ? openPains : pains.openFor(userId);
        for (AthleteInjury injury : openInjuries(userId, reads)) {
            // La natura, «ci convivo» e i giorni passati cambiano il blocco (30/11): nell'impronta, o i riquadri restano con le
            // cautele di prima.
            facts.append(injury.getId()).append('|').append(injury.getName()).append('|')
                    .append(injury.getStartedOn()).append('|').append(injury.getNote()).append('|')
                    .append(injury.natureIsRead() ? injury.nature() : "").append('|').append(injury.livesWith()).append('|')
                    .append(InjuryWindow.stillLimits(injury, open, today)).append(';');
        }
        return facts.append(painFingerprint(open)).toString();
    }

    /**
     * I dolori per fascia e non per numero (05/10): da 4 a 5 il consiglio è lo stesso, e un'impronta che si muove
     * a ogni punto riscriverebbe i cinque riquadri della home per niente.
     */
    static String painFingerprint(List<PainReport> open) {
        StringBuilder facts = new StringBuilder();
        for (PainReport pain : open) {
            facts.append("pain|").append(pain.area()).append('|').append(pain.side()).append('|')
                    .append(PainAdaptation.Band.of(pain.intensity())).append('|').append(pain.startedOn()).append(';');
        }
        return facts.toString();
    }

    /**
     * Le cautele si dicono una volta, per tutte le superfici (30/11, DA-FARE §115 D). Roberto, trainer della prova: <i>«se le
     * dici ho questo o quello ti continua a dire stai attento qui, stai attento là»</i>. La regola «SAY IT ONCE» di
     * {@link SecureCoachPrompt#WHEN_IT_HURTS} chiedeva a ogni superficie di capire da sé se l'aveva già detto, e la chat, i
     * riquadri e il buongiorno non si vedono fra loro. Ora lo dice il server, dal giorno: un dolore o un infortunio detto prima di
     * oggi è «già spiegato» per tutti. Un'istruzione fuori dal prompt di sistema: entra nell'impronta dei riquadri
     * ({@code DashboardCommentService.PROMPT_FINGERPRINT}).
     */
    static final String ALREADY_EXPLAINED = "- ALREADY EXPLAINED marks one the athlete was told about on an earlier day, on"
            + " some surface: do not give again the reading, the care measures (ice, heat, rest, what to avoid) or the"
            + " warning signs, and do not tell them to be careful. Name it in a few words only when it changes what you"
            + " say today, and add only what is new; if nothing about it is new, say nothing about it.\n";

    /**
     * Se l'atleta ha registrato l'infortunio prima di oggi: dal giorno in cui l'ha detto, non da quando è cominciato (dalla
     * revisione del 30/11: un infortunio di cinque giorni fa segnato oggi arrivava «già spiegato», senza esserlo mai stato).
     */
    private static boolean toldBefore(AthleteInjury injury, LocalDate today) {
        return today != null && injury.getCreatedAt() != null
                && LocalDate.ofInstant(injury.getCreatedAt(), InjuryWindow.ROME).isBefore(today);
    }

    /**
     * I dolori detti alla chat (05/10): non sono infortuni, e il blocco lo dice. Il server ha già guardato le sedute
     * dei prossimi sette giorni per ognuno; il coach deve tenerne conto in quello che consiglia, e per un numero
     * nuovo («ora va meglio») richiama lo strumento, che lo chiede con i bottoni. Di una seduta o di una gara di cui
     * il server non aveva i dati (06/10) l'atleta può scrivere com'è fatta: il coach risponde a parole.
     */
    static void appendPains(StringBuilder text, List<PainReport> open, LocalDate today) {
        if (open == null || open.isEmpty()) {
            return;
        }
        text.append("\nPAIN THEY TOLD THE CHAT, NOT AN INJURY (1-10; the server has adapted or offered to adapt")
                .append(" the next 7 days):\n");
        // Senza il giorno di oggi (una prova, una superficie che non lo dà) niente giorni e niente «già spiegato», come per gli
        // infortuni: dalla revisione del 30/11, prima si fermava qui con un'eccezione.
        open.stream().limit(MOST).forEach(pain -> {
            long days = today == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(pain.startedOn(), today));
            text.append("- ").append(pain.area().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            if (pain.side() != BodyArea.Side.NONE) {
                text.append(", ").append(pain.side().name().toLowerCase(java.util.Locale.ROOT));
            }
            text.append(": ").append(pain.intensity()).append("/10, since ").append(pain.startedOn())
                    .append(today == null ? "" : " (" + days + " day(s) ago)").append(days > 0 ? "; ALREADY EXPLAINED" : "")
                    .append('\n');
        });
        if (today != null && open.stream().limit(MOST).anyMatch(pain -> ChronoUnit.DAYS.between(pain.startedOn(), today) > 0)) {
            text.append(ALREADY_EXPLAINED);
        }
        // 04/11 (DA-FARE §54): «passato» ha lo strumento suo, la X della pagina detta in chat, che rimette le sedute.
        text.append("- Advise around it. If they say it changed, call reportPain again; if they say it has passed,")
                .append(" proposePainGone; if they mention it without a number, askHowItIsNow. In the gym the")
                .append(" workout screen offers lighter loads on the exercises that load the area: never work out kilos.")
                .append(" When they describe a session or race the server lacked data for, say in words how to keep")
                .append(" it lighter on the area.\n");
    }

    /** Il testo, separato dalla lettura perché una prova possa renderlo senza un database. */
    static void appendTo(StringBuilder text, List<AthleteInjury> open, LocalDate today) {
        appendTo(text, open, List.of(), today);
    }

    /**
     * Il blocco degli infortuni. Dal 30/11 (DA-FARE §115 C) ognuno con la sua natura, e quello oltre i giorni della sua natura
     * detto come tale: si allena con attenzione, non gli si gira intorno, e il coach chiede se è guarito. Roberto, trainer della
     * prova: <i>«se le dici ho questo o quello ti continua a dire stai attento qui, stai attento là»</i>.
     *
     * @param openPains i dolori aperti: uno nella zona di un infortunio ne fa ripartire i giorni
     */
    static void appendTo(StringBuilder text, List<AthleteInjury> open, List<PainReportRepository.PainReport> openPains,
            LocalDate today) {
        if (open == null || open.isEmpty()) {
            return;
        }
        text.append("\nINJURIES THIS ATHLETE HAS RECORDED AND NOT CLOSED (their Injuries page).")
                .append(" These outrank any plan, target or habit below:\n");
        open.stream().limit(MOST).forEach(injury -> {
            text.append("- \"").append(injury.getName()).append('"');
            if (injury.getStartedOn() != null) {
                long days = ChronoUnit.DAYS.between(injury.getStartedOn(), today);
                text.append(" since ").append(injury.getStartedOn());
                if (days >= 0) {
                    text.append(" (").append(days).append(" day(s) ago)");
                }
            }
            if (injury.natureIsRead()) {
                text.append("; kind: ").append(injury.nature().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            }
            if (toldBefore(injury, today)) {
                text.append("; ALREADY EXPLAINED");
            }
            if (injury.livesWith()) {
                text.append("; THEY LIVE WITH IT AND TRAIN NORMALLY: the gym already leaves out heavy loads on that area;")
                        .append(" otherwise do not plan around it, and never tell them to be careful about it");
            } else if (today != null && !InjuryWindow.stillLimits(injury, openPains, today)) {
                text.append("; PAST THE USUAL RECOVERY FOR ITS KIND (").append(injury.nature().days())
                        .append(" days) with no new pain there: train that area with control, do not plan around it,")
                        .append(" and ask once whether it has healed");
            }
            if (injury.getNote() != null && !injury.getNote().isBlank()) {
                String note = injury.getNote().strip().replaceAll("\\s+", " ");
                text.append("; their note: \"")
                        .append(note.length() <= NOTE_CHARS ? note : note.substring(0, NOTE_CHARS) + "…")
                        .append('"');
            }
            text.append('\n');
        });
        if (open.stream().limit(MOST).anyMatch(injury -> toldBefore(injury, today))) {
            text.append(ALREADY_EXPLAINED);
        }
        if (open.size() > MOST) {
            text.append("- and ").append(open.size() - MOST)
                    .append(" more still open, not listed: ask which of them still limit them.\n");
        }
        text.append("- EVERY RECOMMENDATION FITS AROUND THESE, except the ones PAST THE USUAL RECOVERY and the ones THEY")
                .append(" LIVE WITH. If they say they live with one and train normally, call markLivesWithInjury. Say what changes")
                .append(" because of them -")
                .append(" the load, the movement, the surface, the volume - and never propose what")
                .append(" they make risky. When one of them changes your advice, name it: that is")
                .append(" what makes the advice theirs rather than anybody's.\n")
                .append("- What it is stays a possibility, never a diagnosis (HEALTH BOUNDARY). When it")
                .append(" is recent and sharp, swelling, or worse")
                .append(" than when they recorded it, your advice includes seeing a physiotherapist")
                .append(" or a doctor - as part of the answer, not instead of it.\n")
                // Fino al 04/11 «suggest closing it on the Injuries page»: ed è quello che il coach ha detto a Luca,
                // «chiudila nella sezione Infortuni» (DA-FARE §54). Ora la chat lo propone lei, con lo strumento.
                .append("- If they say one has healed, propose marking it healed with proposeInjuryHealed")
                .append(" where you have it; one that is only better stays open - never assume it is over. If they")
                .append(" mention one without saying how it is now, askHowItIsNow with its injuryId.")
                .append(" And only these are recorded: do not invent others.\n");
    }
}
