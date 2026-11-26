package app.myono.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.BlockFields;
import app.myono.dto.PlanBlocksForm;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.repository.UserDisciplineRepository;

/**
 * <b>Le schede che propone Myono, scritte da Java</b> (DA-FARE §37 L6, decisione 11 dell'08/10): modelli fissi - il
 * lento, le ripetute, la soglia, il lungo, il fartlek, le vasche, la simulazione Hyrox - con i passi dell'atleta. Costo zero di
 * modello: «prima Java, poi il modello» ({@code src/main/java/app/myono/service/CLAUDE.md}). La foto di una scheda di
 * corsa e il modello che sceglie fra candidati sono dopo.
 *
 * <p><b>I passi sono quelli dei piani di Myono</b>: il chilometro secco dichiarato dall'atleta (la domanda della
 * configurazione, {@code AthleteDiscipline.Level.paceOneKm}), 5:00 se non l'ha detto, e gli stessi scarti che usa
 * {@link PlanWriter} per le sue sedute ({@link PlanWriter#EASY_OFFSET} e i fratelli): una regola in un posto.
 *
 * <p><b>Il modello riempie la pagina e non salva niente</b>: «Nuova scheda» si apre con i blocchi gia' scritti, e la
 * scheda nasce quando l'atleta preme «Salva la scheda» - si corregge prima, come la proposta della palestra.
 */
@Service
public class ScheduleTemplates {

    /** Il chilometro secco di chi non l'ha detto: lo stesso ripiego di {@code PlanCalendar.specOf}. */
    static final int PACE_IF_UNSAID = 300;
    /** I cento metri in vasca di chi non l'ha detto: quelli del piano ({@link PlanWriter#SWIM_PACE_IF_UNSAID}). */
    static final int SWIM_PACE_IF_UNSAID = PlanWriter.SWIM_PACE_IF_UNSAID;

    private final UserDisciplineRepository disciplines;
    private final org.springframework.context.MessageSource messages;

    public ScheduleTemplates(UserDisciplineRepository disciplines, org.springframework.context.MessageSource messages) {
        this.disciplines = disciplines;
        this.messages = messages;
    }

    /** Un modello: la sua chiave (nell'indirizzo e nei messaggi), lo sport. */
    public enum Template {
        RUN_EASY(SportType.RUNNING), RUN_INTERVALS(SportType.RUNNING), RUN_THRESHOLD(SportType.RUNNING),
        RUN_LONG(SportType.RUNNING), RUN_PROGRESSIVE(SportType.RUNNING), RUN_FARTLEK(SportType.RUNNING),
        TRAIL_EASY(SportType.TRAIL), TRAIL_LONG(SportType.TRAIL),
        WALK_BRISK(SportType.WALKING), HIKE_LONG(SportType.HIKING),
        SWIM_EASY(SportType.SWIMMING), SWIM_PACE(SportType.SWIMMING), SWIM_LONG(SportType.SWIMMING),
        HYROX_SIMULATION(SportType.HYROX), HYROX_STATIONS(SportType.HYROX);

        private final SportType sport;

        Template(SportType sport) {
            this.sport = sport;
        }

        public SportType sport() {
            return sport;
        }

        /** La chiave dell'indirizzo, minuscola: {@code run_intervals}. */
        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static List<Template> of(SportType sport) {
            return Arrays.stream(values()).filter(template -> template.sport == sport).toList();
        }
    }

    /** Il modello di questo sport con questa chiave, o null: una chiave sconosciuta e' nessun modello. */
    public static Template find(SportType sport, String id) {
        return Template.of(sport).stream().filter(template -> template.id().equals(id)).findFirst().orElse(null);
    }

    /**
     * La scheda del modello, scritta come la pagina la legge: il nome e i blocchi con i passi dell'atleta. Le righe non
     * hanno id: la scheda nasce al salvataggio ({@code TrainingPlanService.createBlocks}).
     *
     * @param locale la lingua della pagina, per il nome della scheda ({@code plan.template.*})
     */
    public PlanBlocksForm fill(UUID userId, Template template, java.util.Locale locale) {
        String name = messages.getMessage("plan.template." + template.id(), null, template.id(), locale);
        int flat = paceOf(userId, SportType.RUNNING, PACE_IF_UNSAID);
        int swim = swimPaceOf(userId);
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setSport(template.sport().id());
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        switch (template) {
            case RUN_EASY, TRAIL_EASY -> {
                rows.add(row(Kind.WORK, 1, 8000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_INTERVALS -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 6, 1000, null, km(flat + PlanWriter.INTERVALS_OFFSET), 90, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_THRESHOLD -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 3, null, 600, km(flat + PlanWriter.THRESHOLD_OFFSET), 60, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_LONG, TRAIL_LONG -> {
                rows.add(row(Kind.WORK, 1, 16000, null, km(flat + PlanWriter.LONG_OFFSET), null, null));
            }
            case RUN_PROGRESSIVE -> {
                rows.add(row(Kind.WORK, 1, 4000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 1, 3000, null, km(flat + PlanWriter.PROGRESSIVE_END_OFFSET), null, null));
                rows.add(row(Kind.COOLDOWN, 1, 1000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            // Il fartlek (Luca, 09/10: «Come metodo di allenamento corsa metti anche fartlek»): a tempo e non a
            // distanza, perche' il gioco di velocita' si corre a sensazione e non su un chilometro misurato. Otto tratti
            // svelti da due minuti al passo della soglia, due minuti di corsa lenta fra uno e l'altro. I numeri sono da
            // rivedere con Davide, come quelli degli altri modelli.
            case RUN_FARTLEK -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 8, null, 120, km(flat + PlanWriter.THRESHOLD_OFFSET), 120, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case WALK_BRISK -> {
                rows.add(row(Kind.WARMUP, 1, null, 600, null, null, null));
                rows.add(row(Kind.WORK, 5, null, 300, "Z3", 120, null));
            }
            case HIKE_LONG -> {
                rows.add(row(Kind.WORK, 1, 12000, null, "Z2", null, null));
            }
            case SWIM_EASY -> {
                rows.add(row(Kind.WARMUP, 1, 200, null, null, null, null));
                rows.add(row(Kind.WORK, 1, 1000, null, hundred(swim + PlanWriter.SWIM_EASY_OFFSET), null, null));
                rows.add(row(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_PACE -> {
                rows.add(row(Kind.WARMUP, 1, 300, null, null, null, null));
                rows.add(row(Kind.WORK, 10, 100, null, hundred(swim + PlanWriter.SWIM_PACE_OFFSET), 20, null));
                rows.add(row(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_LONG -> {
                rows.add(row(Kind.WORK, 1, 2000, null, hundred(swim + PlanWriter.SWIM_LONG_OFFSET), null, null));
            }
            case HYROX_SIMULATION -> {
                for (HyroxStation station : HyroxStation.values()) {
                    rows.add(row(Kind.WORK, 1, 1000, null, km(flat + PlanWriter.THRESHOLD_OFFSET), null, null));
                    rows.add(row(Kind.WORK, 1, null, null, null, null, station.name()));
                }
            }
            case HYROX_STATIONS -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 4, 1000, null, km(flat + PlanWriter.THRESHOLD_OFFSET), 60, null));
                rows.add(row(Kind.WORK, 4, null, null, null, 60, HyroxStation.WALL_BALLS.name()));
            }
        }
        form.setBlocks(rows);
        return form;
    }

    private int paceOf(UUID userId, SportType sport, int fallback) {
        return disciplines.findFor(userId).stream()
                .filter(row -> row.sport() == sport && row.level() != null && row.level().flatKilometre() != null)
                // Il km secco detto, o ricavato dai 5 km (26/11).
                .map(row -> row.level().flatKilometre())
                .filter(pace -> pace > 0)
                .findFirst().orElse(fallback);
    }

    /**
     * Il passo del nuoto sui 100 m: quello dichiarato in «Cosa alleni» (V190, 31/10), o per una riga scritta prima il passo sul
     * km di allora diviso dieci, o il ripiego. Leggeva solo il secondo, vuoto per chi ha salvato il nuoto dopo il 31/10: i
     * modelli davano a tutti 2:00 (03/11, trovato rileggendo).
     */
    private int swimPaceOf(UUID userId) {
        return disciplines.findFor(userId).stream()
                .filter(row -> row.sport() == SportType.SWIMMING && row.level() != null)
                .map(row -> row.level().paceHundredM() != null ? row.level().paceHundredM()
                        : row.level().paceOneKm() != null ? Integer.valueOf(row.level().paceOneKm() / 10) : null)
                .filter(pace -> pace != null && pace > 0)
                .findFirst().orElse(SWIM_PACE_IF_UNSAID);
    }

    /** Un blocco del modello: {@code repeats} serie uguali, i metri o i secondi di ognuna, il recupero fra l'una e l'altra. */
    private static PlanBlocksForm.BlockRow row(Kind kind, int repeats, Integer metres, Integer seconds, String target,
            Integer recoveryS, String station) {
        return PlanBlocksForm.BlockRow.uniform(kind, repeats, metres, seconds, target, recoveryS, station);
    }

    /** «4:38/km». */
    static String km(int secondsPerKm) {
        return BlockFields.clock(secondsPerKm) + "/km";
    }

    /** «1:55/100m». */
    static String hundred(int secondsPerHundred) {
        return BlockFields.clock(Math.max(45, secondsPerHundred)) + "/100m";
    }
}
