package app.koraei.controller;

import app.koraei.dto.SchedulePhoto;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.NutritionService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Logging what the athlete ate, and removing a mistake.
 *
 * <p>Answers twice like every other action in the application: the card alone for HTMX, swapped
 * where the athlete is standing, and a redirect to the dashboard for a plain form post. Logging a
 * meal must not scroll them back to the top of the page they were reading.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and the
 * service reaches entries only through {@code (id, userId)} (spec §7.6).
 */
@Controller
public class NutritionController {

    private static final Logger log = LoggerFactory.getLogger(NutritionController.class);

    /** The fragment every action answers with. */
    private static final String CARD = "fragments/nutrition-card :: nutritionCard";

    private final NutritionService nutrition;
    private final CurrentUserProvider currentUser;

    public NutritionController(NutritionService nutrition, CurrentUserProvider currentUser) {
        this.nutrition = nutrition;
        this.currentUser = currentUser;
    }

    /**
     * "Registra un pasto": a line of text, a photograph of the plate, or both.
     *
     * <p>The photographs are passed straight through as bytes and never stored — see
     * {@code MealEstimateService}. Reading them happens before any transaction is opened, because a
     * call to the model takes seconds and a database connection held that long is one another
     * athlete cannot have.
     */
    @PostMapping("/nutrition")
    public String logMeal(
            @RequestParam(value = "meal", required = false) String meal,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        String errorKey = nutrition.log(userId, meal, read(photos));
        return answer(errorKey, htmx, model, redirect);
    }

    /** Removes one entry: the way to correct a meal, since an entry is never edited. */
    @PostMapping("/nutrition/{entryId}/delete")
    public String delete(@PathVariable UUID entryId,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        nutrition.delete(currentUser.get().id(), entryId);
        return answer(null, htmx, model, redirect);
    }

    /**
     * Reads the uploads into memory, once.
     *
     * <p>{@code getBytes()} rather than a stream because every image has to be base64-encoded into
     * the request to the model anyway, and the size is capped twice: Spring rejects anything over
     * {@code spring.servlet.multipart.max-file-size} before this method runs, and the shared photo
     * rules refuse anything over their own, smaller limit.
     *
     * <p>Empty parts are dropped rather than rejected: a browser sends an empty file part for a file
     * input the athlete did not fill in, and that is not an error worth a message.
     */
    private List<SchedulePhoto> read(List<MultipartFile> photos) {
        List<SchedulePhoto> images = new ArrayList<>();
        if (photos == null) {
            return images;
        }
        for (MultipartFile photo : photos) {
            if (photo == null || photo.isEmpty()) {
                continue;
            }
            try {
                images.add(new SchedulePhoto(photo.getContentType(), photo.getBytes()));
            } catch (IOException e) {
                log.warn("Could not read an uploaded meal photo: {}", e.toString());
            }
        }
        return images;
    }

    /** The card in place for HTMX, a redirect to the dashboard for everyone else. */
    private String answer(String errorKey, String htmx, Model model, RedirectAttributes redirect) {
        if (htmx != null) {
            model.addAttribute("nutrition", nutrition.today(currentUser.get().id()));
            model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
            model.addAttribute("nutritionError", errorKey);
            return CARD;
        }
        if (errorKey != null) {
            // Survives the redirect, and lands in the model under the same name the swapped
            // fragment uses - so the template has one expression, not two.
            redirect.addFlashAttribute("nutritionError", errorKey);
        }
        return "redirect:/dashboard#nutrition";
    }
}
