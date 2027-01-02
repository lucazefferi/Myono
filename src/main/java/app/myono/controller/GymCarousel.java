package app.myono.controller;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Zone;
import app.myono.dto.GymCard;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.service.ExerciseCatalog;

/**
 * «Le tue schede» (01/01, Davide: <i>«le schede palestra create devono avere carosello orizzontale con counter sopra»</i>): what each
 * card of the carousel says, in the plan's proposal and in «Nuova scheda» ({@code fragments/gym-cards}).
 */
@Component
public class GymCarousel {

    /** A card trains the legs from two exercises on: one is a recall. */
    private static final int LEG_DAY = 2;

    private final ExerciseCatalog catalog;

    GymCarousel(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * @param day     «Lun», or null when the card has no day yet
     * @param minutes how long it is, or null
     * @param zones   the keys of the one or two parts of the body it trains most; empty when its exercises are not ours
     * @param legs    whether it is a day for the legs
     * @param recall  whether it is not, and has a little work for them
     */
    public record Item(GymCard card, String day, Integer minutes, List<String> zones, boolean legs, boolean recall) {
        public Item {
            zones = List.copyOf(zones);
        }
    }

    /** The cards of «Nuova scheda»: each with the day the coach gave it, when all of them have one (28/11). */
    List<Item> items(List<GymCard> cards, Locale locale) {
        boolean days = cards.size() > 1 && cards.stream().allMatch(card -> card.day() != null);
        return cards.stream().map(card -> item(card, days ? card.day().getDisplayName(TextStyle.SHORT, locale) : null, null)).toList();
    }

    /** A day of the week of the cards (02/01): what it trains, or nothing. {@code at} is the card in the carousel. */
    public record Day(String name, String fullName, List<Session> sessions) {
        public Day {
            sessions = List.copyOf(sessions);
        }
    }

    public record Session(int at, Item item) {
    }

    /** The week of «Il tuo piano» for the cards alone: Monday to Sunday, or nothing when a card has no day. */
    static List<Day> week(List<Item> items, Locale locale) {
        if (items.isEmpty() || items.stream().anyMatch(item -> item.day() == null)) {
            return List.of();
        }
        return Arrays.stream(DayOfWeek.values()).map(day -> new Day(day.getDisplayName(TextStyle.SHORT, locale),
                day.getDisplayName(TextStyle.FULL, locale), IntStream.range(0, items.size())
                        .filter(at -> items.get(at).card().day() == day).mapToObj(at -> new Session(at, items.get(at))).toList())).toList();
    }

    Item item(GymCard card, String day, Integer minutes) {
        Map<Zone, Integer> sets = new EnumMap<>(Zone.class);
        int forTheLegs = 0;
        for (ScannedExercise one : card.exercises()) {
            Optional<CatalogExercise> known = one.catalogId() == null ? catalog.recognised(one.name()) : catalog.find(one.catalogId());
            Optional<Zone> zone = known.flatMap(found -> found.zones().stream().findFirst())
                    .map(found -> found == Zone.GLUTES ? Zone.LEGS : found);
            zone.ifPresent(found -> sets.merge(found, one.sets().size(), Integer::sum));
            forTheLegs += zone.filter(found -> found == Zone.LEGS).isPresent() ? 1 : 0;
        }
        List<String> most = new ArrayList<>(sets.entrySet().stream().sorted(Map.Entry.<Zone, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(2).map(found -> "catalog.zone." + found.getKey().name()).toList());
        return new Item(card, day, minutes, most, forTheLegs >= LEG_DAY, forTheLegs > 0 && forTheLegs < LEG_DAY);
    }
}
