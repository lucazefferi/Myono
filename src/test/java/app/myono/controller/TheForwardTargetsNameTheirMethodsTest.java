package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Le due pagine che ricevono un forward dicono quali metodi accettano, e un gestore non mescola chi legge e chi scrive
 * (13/11, SpotBugs SPRING_CSRF_UNRESTRICTED_REQUEST_MAPPING). Un {@code @RequestMapping} senza metodo li accetta tutti,
 * anche {@code TRACE}; e uno che mette insieme GET e POST è la forma in cui un'azione che scrive finisce raggiungibile
 * da un collegamento. {@code /login/throttled} riceve il POST dell'accesso rifiutato dal limite e si apre anche a mano;
 * {@code /error/403} riceve qualunque richiesta rifiutata, anche quelle che scrivono.
 */
class TheForwardTargetsNameTheirMethodsTest {

    private static final Set<RequestMethod> READING = EnumSet.of(RequestMethod.GET, RequestMethod.HEAD,
            RequestMethod.OPTIONS);

    /** I metodi di ogni gestore della classe che risponde a quel percorso, uno per gestore. */
    private static List<Set<RequestMethod>> handlersOf(Class<?> type, String path) {
        List<Set<RequestMethod>> handlers = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping != null && Arrays.asList(mapping.path()).contains(path)) {
                assertThat(mapping.method()).as("%s.%s dice i suoi metodi", type.getSimpleName(), method.getName())
                        .isNotEmpty();
                handlers.add(EnumSet.copyOf(Arrays.asList(mapping.method())));
            }
        }
        return handlers;
    }

    private static void noHandlerMixes(List<Set<RequestMethod>> handlers) {
        for (Set<RequestMethod> handler : handlers) {
            boolean reads = handler.stream().anyMatch(READING::contains);
            boolean writes = handler.stream().anyMatch(method -> !READING.contains(method));
            assertThat(reads && writes).as("un gestore che legge e scrive insieme: %s", handler).isFalse();
        }
    }

    private static Set<RequestMethod> all(List<Set<RequestMethod>> handlers) {
        Set<RequestMethod> all = EnumSet.noneOf(RequestMethod.class);
        handlers.forEach(all::addAll);
        return all;
    }

    @Test
    @DisplayName("la pagina dei tentativi esauriti accetta GET, HEAD e POST, in due gestori, e nient'altro")
    void theThrottledPage() {
        List<Set<RequestMethod>> handlers = handlersOf(AuthController.class, "/login/throttled");
        noHandlerMixes(handlers);
        assertThat(all(handlers)).containsExactlyInAnyOrder(RequestMethod.GET, RequestMethod.HEAD, RequestMethod.POST);
    }

    @Test
    @DisplayName("la pagina del 403 accetta i metodi di una richiesta rifiutata, in due gestori, e non TRACE")
    void theForbiddenPage() {
        List<Set<RequestMethod>> handlers = handlersOf(ForbiddenPageController.class, "/error/403");
        noHandlerMixes(handlers);
        assertThat(all(handlers)).doesNotContain(RequestMethod.TRACE)
                .contains(RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH,
                        RequestMethod.DELETE);
    }
}
