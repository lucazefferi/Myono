package app.hybrx.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.BlockFields;
import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.model.HyroxStation;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock.Kind;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * <b>Le schede che propone Hybrx, scritte da Java</b> (DA-FARE §37 L6, decisione 11 dell'08/10): modelli fissi - il
 * lento, le ripetute, la soglia, il lungo, il fartlek, le vasche, la simulazione Hyrox - con i passi dell'atleta. Costo zero di
 * modello: «prima Java, poi il modello» ({@code src/main/java/app/hybrx/service/CLAUDE.md}). La foto di una scheda di
 * corsa e il modello che sceglie fra candidati sono dopo.
 *
 * <p><b>I passi sono quelli dei piani di Hybrx</b>: il chilometro secco dichiarato dall'atleta (la domanda della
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
    /** I cento metri in vasca di chi non l'ha detto. */
    static final int SWIM_PACE_IF_UNSAID = 120;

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
        int swim = paceOf(userId, SportType.SWIMMING, SWIM_PACE_IF_UNSAID * 10) / 10;
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setSport(template.sport().id());
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        switch (template) {
            case RUN_EASY, TRAIL_EASY -> {
                rows.add(row(Kind.WORK, 1, "8", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_INTERVALS -> {
                rows.add(row(Kind.WARMUP, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 6, "1000", "m", null, km(flat + PlanWriter.INTERVALS_OFFSET), "1:30", null));
                rows.add(row(Kind.COOLDOWN, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_THRESHOLD -> {
                rows.add(row(Kind.WARMUP, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 3, null, "km", "10:00", km(flat + PlanWriter.THRESHOLD_OFFSET), "1:00",
                        null));
                rows.add(row(Kind.COOLDOWN, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_LONG, TRAIL_LONG -> {
                rows.add(row(Kind.WORK, 1, "16", "km", null, km(flat + PlanWriter.LONG_OFFSET), null, null));
            }
            case RUN_PROGRESSIVE -> {
                rows.add(row(Kind.WORK, 1, "4", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 1, "3", "km", null, km(flat + PlanWriter.PROGRESSIVE_END_OFFSET), null,
                        null));
                rows.add(row(Kind.COOLDOWN, 1, "1", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            // Il fartlek (Luca, 09/10: «Come metodo di allenamento corsa metti anche fartlek»): a tempo e non a
            // distanza, perche' il gioco di velocita' si corre a sensazione e non su un chilometro misurato. Otto tratti
            // svelti da due minuti al passo della soglia, due minuti di corsa lenta fra uno e l'altro. I numeri sono da
            // rivedere con Davide, come quelli degli altri modelli.
            case RUN_FARTLEK -> {
                rows.add(row(Kind.WARMUP, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 8, null, "km", "2:00", km(flat + PlanWriter.THRESHOLD_OFFSET), "2:00", null));
                rows.add(row(Kind.COOLDOWN, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case WALK_BRISK -> {
                rows.add(row(Kind.WARMUP, 1, null, "km", "10:00", null, null, null));
                rows.add(row(Kind.WORK, 5, null, "km", "5:00", "Z3", "2:00", null));
            }
            case HIKE_LONG -> {
                rows.add(row(Kind.WORK, 1, "12", "km", null, "Z2", null, null));
            }
            case SWIM_EASY -> {
                rows.add(row(Kind.WARMUP, 1, "200", "m", null, null, null, null));
                rows.add(row(Kind.WORK, 1, "1000", "m", null, hundred(swim + 10), null, null));
                rows.add(row(Kind.COOLDOWN, 1, "200", "m", null, null, null, null));
            }
            case SWIM_PACE -> {
                rows.add(row(Kind.WARMUP, 1, "300", "m", null, null, null, null));
                rows.add(row(Kind.WORK, 10, "100", "m", null, hundred(swim - 5), "0:20", null));
                rows.add(row(Kind.COOLDOWN, 1, "200", "m", null, null, null, null));
            }
            case SWIM_LONG -> {
                rows.add(row(Kind.WORK, 1, "2000", "m", null, hundred(swim + 15), null, null));
            }
            case HYROX_SIMULATION -> {
                for (HyroxStation station : HyroxStation.values()) {
                    rows.add(row(Kind.WORK, 1, "1", "km", null, km(flat + PlanWriter.THRESHOLD_OFFSET), null, null));
                    rows.add(row(Kind.WORK, 1, null, "km", null, null, null, station.name()));
                }
            }
            case HYROX_STATIONS -> {
                rows.add(row(Kind.WARMUP, 1, "2", "km", null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 4, "1", "km", null, km(flat + PlanWriter.THRESHOLD_OFFSET), "1:00", null));
                rows.add(row(Kind.WORK, 4, null, "km", null, null, "1:00", HyroxStation.WALL_BALLS.name()));
            }
        }
        form.setBlocks(rows);
        return form;
    }

    private int paceOf(UUID userId, SportType sport, int fallback) {
        return disciplines.findFor(userId).stream()
                .filter(row -> row.sport() == sport && row.level() != null && row.level().paceOneKm() != null)
                .map(row -> row.level().paceOneKm())
                .filter(pace -> pace > 0)
                .findFirst().orElse(fallback);
    }

    private static PlanBlocksForm.BlockRow row(Kind kind, int repeats, String distance, String unit, String duration,
            String target, String recovery, String station) {
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setKind(kind.name());
        row.setRepeats(String.valueOf(repeats));
        row.setDistance(distance);
        row.setUnit(unit);
        row.setDuration(duration);
        row.setTarget(target);
        row.setRecovery(recovery);
        row.setStation(station);
        return row;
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
