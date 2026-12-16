package app.myono.controller;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.LastSessionCard;
import app.myono.dto.Pages;
import app.myono.dto.ProfilePhoto;
import app.myono.dto.ProfileRecap;
import app.myono.exception.NotFoundException;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.ProfilePhotoService;
import app.myono.service.ProfileRecapService;
import app.myono.service.WorkoutFireService;
import app.myono.service.PeopleService.Act;
import app.myono.service.PeopleService.Acted;
import app.myono.service.PeopleService.Tab;

/**
 * «Follower» (13/12): who follows the athlete and whom they follow, the search by name, the profile behind a shared link,
 * and the acts on a person. Plain forms with a redirect, so everything works without a script; with it a row of the page
 * answers in place.
 */
@Controller
public class PeopleController {

    /** The acts a row of the people page answers in place. */
    private static final Set<Act> ROW_ACTS = Set.of(Act.FOLLOW, Act.UNFOLLOW, Act.REMOVE);

    /** The acts a form may ask for, by the word in the address; any other word is a 404 ({@code EveryFormHasADoorTest}). */
    private static final Map<String, Act> ACTS = Map.of("segui", Act.FOLLOW, "smetti", Act.UNFOLLOW,
            "togli", Act.REMOVE, "blocca", Act.BLOCK, "sblocca", Act.UNBLOCK);

    /** The words of {@link #ACTS}, the real doors behind {@code /persone/p/{code}/{act}}. */
    public static Set<String> actWords() {
        return ACTS.keySet();
    }

    private final PeopleService people;
    private final ProfilePhotoService photos;
    private final ProfileRecapService recaps;
    private final WorkoutFireService fires;
    private final CurrentUserProvider currentUser;

    public PeopleController(PeopleService people, ProfilePhotoService photos, ProfileRecapService recaps,
            WorkoutFireService fires, CurrentUserProvider currentUser) {
        this.people = people;
        this.recaps = recaps;
        this.photos = photos;
        this.fires = fires;
        this.currentUser = currentUser;
    }

    /**
     * The page: a tab, its page, a search, and «Tutti» ({@code tutti} the page of every athlete). Opening it sees the new
     * followers, which lose their «Nuovo».
     */
    @GetMapping("/persone")
    public String page(@RequestParam(name = "tab", required = false) String tab,
            @RequestParam(name = "pagina", required = false) String page,
            @RequestParam(name = "q", required = false) String typed,
            @RequestParam(name = "tutti", required = false) String everyone,
            @RequestParam(name = "cerca", required = false) String search, Model model) {
        UUID viewer = currentUser.get().id();
        model.addAttribute("people", people.page(viewer, Tab.of(tab), Pages.read(page), typed,
                everyone == null ? null : Pages.read(everyone)));
        model.addAttribute("hidesWorkouts", people.hidesWorkouts(viewer));
        // The feed's magnifier (16/12) arrives with ?cerca: the search field takes the focus.
        model.addAttribute("searchFocus", search != null);
        return "people/index";
    }

    /**
     * «Nascondi i miei allenamenti a chi non mi segue» (14/12, Luca: the feed shows everybody's workouts «senza chiedere»,
     * with this switch to keep them from strangers). A plain form, back to «Follower».
     */
    @PostMapping("/persone/nascondi")
    public String hide(@RequestParam(name = "hidden", required = false) String hidden) {
        people.hideWorkouts(currentUser.get().id(), "true".equals(hidden));
        return "redirect:/persone#nascondi";
    }

    /** The profile behind a shared link. A code that is nobody's, or of somebody who blocked the athlete, is a 404. */
    @GetMapping("/persone/p/{code}")
    public String profile(@PathVariable String code, Model model) {
        UUID viewer = currentUser.get().id();
        var person = people.person(viewer, code).orElseThrow(() -> new NotFoundException("No person"));
        if (person.id().equals(viewer)) {
            return "redirect:/persone";
        }
        model.addAttribute("person", person);
        ProfileRecap recap = recaps.recap(viewer, person);
        model.addAttribute("recap", recap);
        model.addAttribute("fires", fires.of(viewer, idsOf(recap.workouts())));
        return "people/profile";
    }

    /** «Tutti gli allenamenti» of a followed athlete, one page at a time; anybody else is sent back to the profile. */
    @GetMapping("/persone/p/{code}/allenamenti")
    public String workouts(@PathVariable String code, @RequestParam(name = "pagina", required = false) String page,
            Model model) {
        UUID viewer = currentUser.get().id();
        var person = people.person(viewer, code).orElseThrow(() -> new NotFoundException("No person"));
        if (person.id().equals(viewer)) {
            return "redirect:/sessions";
        }
        if (!ProfileRecapService.mayView(person)) {
            return "redirect:/persone/p/" + person.code();
        }
        model.addAttribute("person", person);
        ProfileRecapService.WorkoutsPage workouts = recaps.workouts(viewer, person, Pages.read(page));
        model.addAttribute("workouts", workouts);
        model.addAttribute("fires", fires.of(viewer, idsOf(workouts.workouts())));
        return "people/workouts";
    }

    /**
     * A tap on the flame of a followed athlete's workout (14/12): gives the athlete's flame or takes it back. With the script
     * the answer is the flame alone; without it, back to the page the form came from.
     */
    @PostMapping("/persone/p/{code}/allenamenti/{id}/fiamma")
    public String fire(@PathVariable String code, @PathVariable UUID id,
            @RequestParam(name = "back", required = false) String back,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, RedirectAttributes flash) {
        UUID viewer = currentUser.get().id();
        var person = people.person(viewer, code).orElseThrow(() -> new NotFoundException("No person"));
        WorkoutFireService.Tap tap = fires.tap(viewer, person, id);
        if (tap.tapped() == WorkoutFireService.Tapped.NOT_THERE) {
            throw new NotFoundException("No workout");
        }
        if (htmx != null) {
            model.addAttribute("fireCode", person.code());
            model.addAttribute("fireId", id);
            model.addAttribute("fire", tap.fires());
            model.addAttribute("fireBack", fireBackOf(back, person.code()));
            return "fragments/follow-workouts :: fire";
        }
        if (tap.tapped() == WorkoutFireService.Tapped.TOO_MANY) {
            flash.addFlashAttribute("peopleRefused", "fire.tooMany");
        }
        return "redirect:" + fireBackOf(back, person.code());
    }

    /** Back to the profile, a page of its workouts or the feed; any other address the form carries is ignored. */
    static String fireBackOf(String back, String code) {
        String profile = "/persone/p/" + code;
        if (back != null && (back.equals(profile) || back.matches(Pattern.quote(profile)
                + "/allenamenti\\?pagina=[0-9]{1,4}") || back.matches(FEED_BACK))) {
            return back;
        }
        return profile;
    }

    /** The feed on the home, with its view and page: where a flame or a «Segui» of a post goes back to. */
    static final String FEED_BACK = "/dashboard\\?tab=feed(&vista=(tutti|seguiti))?(&pagina=[0-9]{1,4})?";

    private static List<UUID> idsOf(List<LastSessionCard> cards) {
        List<UUID> ids = new ArrayList<>();
        for (LastSessionCard card : cards) {
            ids.add(card.activity().id());
        }
        return ids;
    }

    /**
     * The person's profile picture (Luca, 13/12: «Profilo follower deve avere la foto profilo caricata da utente»). Reached
     * only by the opaque code of the link, and only where the profile itself opens: an inactive account, or one that
     * blocked the athlete, is a 404 like a code that is nobody's. Cached privately, revalidated by ETag.
     */
    @GetMapping("/persone/p/{code}/foto")
    public ResponseEntity<byte[]> photo(@PathVariable String code,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        UUID viewer = currentUser.get().id();
        ProfilePhoto photo = people.person(viewer, code).flatMap(person -> photos.find(person.id())).orElse(null);
        if (photo == null) {
            return ResponseEntity.notFound().build();
        }
        String etag = photo.etag();
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(304).eTag(etag).build();
        }
        return ResponseEntity.ok()
                .eTag(etag)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate().mustRevalidate())
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.bytes());
    }

    /**
     * Follows, stops following, removes, blocks or unblocks the person, and goes back where the form was. A row of the
     * people page with the script (Luca, 14/12: the page reloaded at every «Segui» and went back to the top) gets its row
     * alone, gone for a removed follower, and the two tabs' counts; a refusal still goes back to the page, which says why.
     */
    @PostMapping("/persone/p/{code}/{act}")
    public String act(@PathVariable String code, @PathVariable String act,
            @RequestParam(name = "back", required = false) String back,
            @RequestParam(name = "removable", required = false) String removable,
            @RequestParam(name = "fresh", required = false) String fresh,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, RedirectAttributes flash,
            HttpServletRequest request, HttpServletResponse response) {
        Act asked = ACTS.get(act);
        if (asked == null) {
            throw new NotFoundException("No act");
        }
        UUID viewer = currentUser.get().id();
        Acted acted = people.act(viewer, code, asked);
        if (acted == Acted.NOT_THERE) {
            throw new NotFoundException("No person");
        }
        if (htmx != null && acted == Acted.DONE && asked == Act.FOLLOW && back != null && back.matches(FEED_BACK)) {
            model.addAttribute("followed", people.person(viewer, code).orElse(null));
            return "fragments/feed :: followed";
        }
        if (htmx != null && acted == Acted.DONE && ROW_ACTS.contains(asked)) {
            model.addAttribute("rowWho", asked == Act.REMOVE ? null : people.person(viewer, code).orElse(null));
            model.addAttribute("rowBack", backOf(back, code));
            model.addAttribute("rowRemovable", "true".equals(removable));
            model.addAttribute("rowFresh", "true".equals(fresh));
            model.addAttribute("rowMe", people.me(viewer));
            return "people/index :: rowAnswer";
        }
        if (acted == Acted.DONE) {
            flash.addFlashAttribute("peopleSaid", "people.done." + act);
        } else {
            flash.addFlashAttribute("peopleRefused", "people.refused." + acted.name().toLowerCase(Locale.ROOT));
        }
        return HtmxRedirect.answer("redirect:" + backOf(back, code), flash, request, response);
    }

    /** Back to the people page, «Notifiche» (its «Ricambia», 14/12) or the profile; any other address the form carries is ignored. */
    static String backOf(String back, String code) {
        if (back != null && (back.matches("/persone(\\?[a-z0-9=&._%-]{0,80})?|/notifiche(\\?pagina=[0-9]{1,4})?")
                || back.matches(FEED_BACK))) {
            return back;
        }
        return "/persone/p/" + code;
    }
}
