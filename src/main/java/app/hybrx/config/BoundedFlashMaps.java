package app.hybrx.config;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

/**
 * The flash attributes of a session, at most {@link #MOST} at a time.
 *
 * <p>Spring keeps every flash map in the session until the redirect that reads it arrives, or until
 * a later request of the same session finds it three minutes old - with no limit on how many. A
 * script with a session that posts and never follows the redirect piles them up for the life of the
 * session: sixty POSTs to {@code /chat/ask} with a one-megabyte {@code box} were sixty megabytes of
 * heap still there five minutes later, and the check-up carries its whole form back the same way when
 * validation fails, before any limiter (scan, giro 5). One athlete could have taken the process down
 * for everybody.
 *
 * <p>A browser needs one: the redirect it is following. Five leave room for a double submit and two
 * tabs; the oldest goes first, which is the one nobody is coming back for.
 */
@Component(DispatcherServlet.FLASH_MAP_MANAGER_BEAN_NAME)
public class BoundedFlashMaps extends SessionFlashMapManager {

    static final int MOST = 5;

    @Override
    protected void updateFlashMaps(List<FlashMap> flashMaps, HttpServletRequest request,
            HttpServletResponse response) {
        List<FlashMap> kept = flashMaps.size() <= MOST ? flashMaps
                : new ArrayList<>(flashMaps.subList(flashMaps.size() - MOST, flashMaps.size()));
        super.updateFlashMaps(kept, request, response);
    }
}
