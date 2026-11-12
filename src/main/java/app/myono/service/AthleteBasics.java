package app.myono.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.dto.AthleteProfile;

/**
 * Chi è l'atleta, detto a ogni coach che consiglia (07/11, Luca: <i>«Il modello deve sempre considerare anche età, sesso,
 * stile di vita, quanto è attivo utente ecc deve essere iper personalizzato e l'utente deve percepire lo sia»</i>, e subito
 * dopo <i>«Deve SEMPRE considerare tutto non solo per condizione ecc, sempre per qualsiasi cosa»</i>).
 *
 * <p>Fino ad allora l'età, il sesso, la taglia e quanto si allena l'atleta arrivavano per intero solo alla chat e a chi scrive
 * un piano o una scheda ({@link CoachPrompt#athleteContext}); i riquadri della home li avevano senza il livello di attività, e
 * il riepilogo della palestra, il voto di un allenamento e il controllo del mattino non li avevano affatto. Ora le righe sono
 * scritte qui, una volta, per tutti, e accanto c'è l'istruzione che chiede di farlo sentire: quando uno di questi fatti cambia
 * il consiglio, dirlo con poche parole sue.
 *
 * <p><b>Una classe, per ogni superficie che consiglia</b>, per la regola dei blocchi del prompt
 * ({@code src/main/java/app/myono/service/CLAUDE.md}); {@code EveryCoachKnowsWhoTheAthleteIsTest} rifiuta un coach che non
 * la chiama. Niente nome: è un dato che il prompt non porta (audit di sicurezza, A-3).
 */
@Component
public class AthleteBasics {

    static final String HEADER = "\nWHO THE ATHLETE IS (their own profile)\n";

    public static final String INSTRUCTIONS = "  - Make every suggestion theirs: weigh it by their age, sex, size and how"
            + " active they are, and when one of these changes what you advise, say so in a few plain words of their own"
            + " (for instance that at their age recovery asks for a little more time), so they can tell it was written for"
            + " them. Never invent a fact that is not here, and never lecture about it.\n";

    private final UserService users;

    public AthleteBasics(UserService users) {
        this.users = users;
    }

    /** Il blocco per questo atleta, con l'istruzione; niente se il profilo non si legge o non dice niente. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        AthleteProfile profile;
        try {
            profile = users.getProfile(userId);
        } catch (RuntimeException noProfile) {
            return;
        }
        String lines = lines(profile, today);
        if (!lines.isEmpty()) {
            text.append(HEADER).append(lines).append(INSTRUCTIONS);
        }
    }

    /**
     * Le righe del profilo, una per fatto che c'è: l'età a {@code today}, il peso, l'altezza, la frequenza massima, il sesso e
     * il livello di attività della settimana.
     */
    static String lines(AthleteProfile profile, LocalDate today) {
        StringBuilder lines = new StringBuilder();
        if (profile.birthDate() != null && today != null && !profile.birthDate().isAfter(today)) {
            lines.append("- Age: ").append(Period.between(profile.birthDate(), today).getYears()).append('\n');
        }
        if (profile.weightKg() != null) {
            lines.append("- Weight: ").append(profile.weightKg()).append(" kg\n");
        }
        if (profile.heightCm() != null) {
            lines.append("- Height: ").append(profile.heightCm()).append(" cm\n");
        }
        if (profile.effectiveMaxHr() != null) {
            lines.append("- Max heart rate: ").append(profile.effectiveMaxHr()).append(" bpm\n");
        }
        if (profile.sex() != null) {
            lines.append("- Sex: ").append(profile.sex().id()).append('\n');
        }
        if (profile.lifestyle() != null) {
            lines.append("- Weekly activity: ").append(profile.lifestyle().id())
                    .append(" (activity factor ").append(profile.lifestyle().activityFactor()).append(")\n");
        }
        return lines.toString();
    }
}
