package app.myono.dto;

import java.util.List;
import java.util.UUID;

/**
 * Un piano di allenamento come lo mostra la pagina «Piani di allenamento».
 *
 * <p>Una vista e non l'entita' ({@code LayeredArchitectureTest}). Il nome esce gia' risolto - quello
 * scritto dall'atleta, o composto dagli scopi - e le date gia' formattate, come ovunque qui: il
 * template non conosce nessun formato e nessuna regola per comporre un nome.
 *
 * @param purposeKeys i suffissi delle chiavi {@code trainingPlan.purpose.*}, nell'ordine dell'enum
 * @param open se e' ancora in corso: aperto, e - se non e' un blocco - con la fine non ancora passata
 * @param ofSchedules se le settimane sono le schede dell'atleta (V150) e non il generatore
 * @param paused un piano di schede in pausa (V152): la riga dice «In pausa» al posto della settimana
 * @param week la settimana di oggi, da 1; 0 prima che cominci
 * @param weeks quante settimane ha in tutto; 0 per un piano «Sempre», che non ha fine
 * @param events le date che prepara, in ordine di giorno
 * @param beside cosa fa nei giorni che hanno già altri allenamenti (30/11, V264): l'interruttore della sua pagina
 */
public record PlanCard(
        UUID id,
        String title,
        List<String> purposeKeys,
        String disciplineKey,
        String sportName,
        String startLabel,
        String endLabel,
        boolean open,
        boolean raceBlock,
        boolean ofSchedules,
        boolean paused,
        int week,
        int weeks,
        List<AthleteEventView> events,
        app.myono.model.BesideChoice beside) {

    /** Senza la scelta sui giorni con altri allenamenti: li salta, come ogni piano fino al 30/11. */
    public PlanCard(UUID id, String title, List<String> purposeKeys, String disciplineKey, String sportName,
            String startLabel, String endLabel, boolean open, boolean raceBlock, boolean ofSchedules, boolean paused,
            int week, int weeks, List<AthleteEventView> events) {
        this(id, title, purposeKeys, disciplineKey, sportName, startLabel, endLabel, open, raceBlock, ofSchedules, paused,
                week, weeks, events, app.myono.model.BesideChoice.OFF);
    }

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlanCard {
        beside = beside == null ? app.myono.model.BesideChoice.OFF : beside;
        events = events == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
        purposeKeys = purposeKeys == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(purposeKeys));
    }

    /** Quanto del piano e' passato, in percentuale intera, per la barra della riga. */
    public int progress() {
        if (weeks <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(100, Math.round(100f * week / weeks)));
    }

    public boolean hasEvents() {
        return !events.isEmpty();
    }
}
