package app.myono.controller;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

import app.myono.dto.Pages;
import app.myono.dto.ProfilePhoto;
import app.myono.exception.NotFoundException;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.ProfilePhotoService;
import app.myono.service.PeopleService.Act;
import app.myono.service.PeopleService.Acted;
import app.myono.service.PeopleService.Named;
import app.myono.service.PeopleService.Tab;

/**
 * «Persone» (13/12): who follows the athlete and whom they follow, the search by user name, the profile behind a shared
 * link, and the acts on a person. Plain forms with a redirect, so everything works without a script.
 */
@Controller
public class PeopleController {

    /** The acts a form may ask for, by the word in the address; any other word is a 404 ({@code EveryFormHasADoorTest}). */
    private static final Map<String, Act> ACTS = Map.of("segui", Act.FOLLOW, "smetti", Act.UNFOLLOW,
            "togli", Act.REMOVE, "blocca", Act.BLOCK, "sblocca", Act.UNBLOCK);

    /** The words of {@link #ACTS}, the real doors behind {@code /persone/p/{code}/{act}}. */
    public static Set<String> actWords() {
        return ACTS.keySet();
    }

    private final PeopleService people;
    private final ProfilePhotoService photos;
    private final CurrentUserProvider currentUser;

    public PeopleController(PeopleService people, ProfilePhotoService photos, CurrentUserProvider currentUser) {
        this.people = people;
        this.photos = photos;
        this.currentUser = currentUser;
    }

    /** The people page: a tab, its page, a search, and the user-name sheet with {@code ?nome}. */
    @GetMapping("/persone")
    public String page(@RequestParam(name = "tab", required = false) String tab,
            @RequestParam(name = "pagina", required = false) String page,
            @RequestParam(name = "q", required = false) String typed,
            @RequestParam Map<String, String> asked, Model model) {
        UUID viewer = currentUser.get().id();
        model.addAttribute("people", people.page(viewer, Tab.of(tab), Pages.read(page), typed));
        model.addAttribute("openSheet",
                asked.containsKey("nome") || model.getAttribute("peopleNameError") != null ? "nome" : null);
        return "people/index";
    }

    /** Saves, changes or clears the user name. */
    @PostMapping("/persone/nome")
    public String name(@RequestParam(name = "handle", required = false) String handle, RedirectAttributes flash) {
        Named named = people.name(currentUser.get().id(), handle);
        switch (named) {
            case SAVED -> flash.addFlashAttribute("peopleSaid", "people.name.saved");
            case CLEARED -> flash.addFlashAttribute("peopleSaid", "people.name.cleared");
            default -> {
                flash.addFlashAttribute("peopleNameError", "people.name." + named.name().toLowerCase(Locale.ROOT));
                flash.addFlashAttribute("peopleNameTyped", handle);
            }
        }
        return "redirect:/persone";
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
        return "people/profile";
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

    /** Follows, stops following, removes, blocks or unblocks the person, and goes back where the form was. */
    @PostMapping("/persone/p/{code}/{act}")
    public String act(@PathVariable String code, @PathVariable String act,
            @RequestParam(name = "back", required = false) String back, RedirectAttributes flash) {
        Act asked = ACTS.get(act);
        if (asked == null) {
            throw new NotFoundException("No act");
        }
        Acted acted = people.act(currentUser.get().id(), code, asked);
        if (acted == Acted.NOT_THERE) {
            throw new NotFoundException("No person");
        }
        if (acted == Acted.DONE) {
            flash.addFlashAttribute("peopleSaid", "people.done." + act);
        } else {
            flash.addFlashAttribute("peopleRefused", "people.refused." + acted.name().toLowerCase(Locale.ROOT));
        }
        return "redirect:" + backOf(back, code);
    }

    /** Back to the people page or the profile; any other address the form carries is ignored. */
    static String backOf(String back, String code) {
        if (back != null && back.matches("/persone(\\?[a-z0-9=&._%-]{0,80})?")) {
            return back;
        }
        return "/persone/p/" + code;
    }
}
