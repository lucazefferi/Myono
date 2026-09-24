package app.hybrx.config;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

/**
 * The flash maps of a session - one per redirect still to be followed - at most {@link #MOST} at a
 * time.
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
 * tabs; the oldest goes first, which is the one nobody is coming back for. The cap counts redirects,
 * not attributes: one map carries every attribute its redirect flashed.
 */
@Component(DispatcherServlet.FLASH_MAP_MANAGER_BEAN_NAME)
public class BoundedFlashMaps extends SessionFlashMapManager {

    static final int MOST = 5;

    @Override
    protected void updateFlashMaps(List<FlashMap> flashMaps, HttpServletRequest request,
            HttpServletResponse response) {
        // A CopyOnWriteArrayList, like the one Spring keeps: retrieveAndUpdate reads the list outside
        // its lock, and a plain ArrayList there is a ConcurrentModificationException between two tabs.
        List<FlashMap> kept = flashMaps.size() <= MOST ? flashMaps
                : new CopyOnWriteArrayList<>(flashMaps.subList(flashMaps.size() - MOST, flashMaps.size()));
        super.updateFlashMaps(kept, request, response);
    }
}
