package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Una rotta, un gestore: due metodi sulla stessa strada, con lo stesso verbo e le stesse condizioni, e Spring non parte.
 *
 * <p>Il 22/11 (lotto 5) «I piani» nasceva su {@code GET /piani}, che era già la pagina dei piani di allenamento
 * ({@code PlanBookController}): verde tutta la suite, perché ogni prova costruisce il suo controller da solo, e al primo
 * avvio vero «Ambiguous mapping», cioè un deploy che non parte. Qui si leggono le rotte di ogni controller come le legge
 * Spring - il prefisso della classe, il verbo, i parametri e le intestazioni che le distinguono - e una doppia è rossa.
 */
class EveryRouteHasOneHandlerTest {

    @Test
    @DisplayName("nessuna strada ha due gestori con lo stesso verbo e le stesse condizioni")
    void noRouteIsMappedTwice() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scan = new ClassPathScanningCandidateComponentProvider(false);
        scan.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        Map<String, List<String>> handlers = new HashMap<>();
        for (BeanDefinition found : scan.findCandidateComponents("app.myono")) {
            Class<?> type = Class.forName(found.getBeanClassName());
            RequestMapping onClass = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            String[] prefixes = onClass == null || onClass.path().length == 0 ? new String[] {""} : onClass.path();
            for (Method method : type.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                String[] paths = mapping.path().length == 0 ? new String[] {""} : mapping.path();
                RequestMethod[] verbs = mapping.method().length == 0 ? RequestMethod.values() : mapping.method();
                String conditions = Arrays.toString(sorted(mapping.params())) + Arrays.toString(sorted(mapping.headers()))
                        + Arrays.toString(sorted(mapping.consumes())) + Arrays.toString(sorted(mapping.produces()));
                for (String prefix : prefixes) {
                    for (String path : paths) {
                        for (RequestMethod verb : verbs) {
                            handlers.computeIfAbsent(verb + " " + prefix + path + " " + conditions, key -> new ArrayList<>())
                                    .add(type.getSimpleName() + "#" + method.getName());
                        }
                    }
                }
            }
        }
        assertThat(handlers).as("le rotte trovate").hasSizeGreaterThan(100);
        Map<String, List<String>> twice = new HashMap<>();
        handlers.forEach((route, who) -> {
            if (who.size() > 1) {
                twice.put(route, who);
            }
        });
        assertThat(twice).as("una strada, un gestore: Spring non parte con due").isEmpty();
    }

    private static String[] sorted(String[] values) {
        String[] copy = values.clone();
        Arrays.sort(copy);
        return copy;
    }
}
