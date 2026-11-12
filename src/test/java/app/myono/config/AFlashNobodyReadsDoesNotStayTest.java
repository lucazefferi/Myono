package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.FlashMap;

/**
 * Una sessione tiene pochi flash, qualunque cosa faccia chi la usa (scan, giro 5).
 *
 * <p>Venti POST che non seguono il redirect erano venti flash in sessione fino alla sua scadenza, e
 * ognuno poteva portare un megabyte: sessanta erano sessanta megabyte di heap dopo cinque minuti.
 */
class AFlashNobodyReadsDoesNotStayTest {

    @Test
    @DisplayName("venti flash mai letti: in sessione restano gli ultimi cinque")
    void onlyTheNewestStay() {
        BoundedFlashMaps flashes = new BoundedFlashMaps();
        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < 20; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/chat/ask");
            request.setSession(session);
            FlashMap flash = new FlashMap();
            flash.put("pendingBox", "box-" + i);
            flash.setTargetRequestPath("/chat");
            flashes.saveOutputFlashMap(flash, request, new MockHttpServletResponse());
        }

        @SuppressWarnings("unchecked")
        List<FlashMap> kept = (List<FlashMap>) session.getAttribute(
                BoundedFlashMaps.class.getSuperclass().getName() + ".FLASH_MAPS");
        assertThat(kept).hasSize(BoundedFlashMaps.MOST);
        // Spring reads the list outside its lock on every request, trusting it to be a
        // CopyOnWriteArrayList: an ArrayList put back after the cut was a
        // ConcurrentModificationException - a 500 - in retrieveAndUpdate (giro 6).
        assertThat(kept).isInstanceOf(java.util.concurrent.CopyOnWriteArrayList.class);
        assertThat(kept.get(kept.size() - 1).get("pendingBox"))
                .as("l'ultimo, quello del redirect che il browser sta seguendo, resta")
                .isEqualTo("box-19");
    }
}
