package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * Nessun cerchio fra i bean dell'applicazione: un cerchio vuol dire che l'applicazione non parte.
 *
 * <p><b>Il deploy del 23/09 non è partito</b> per questo. {@code HeavyLegs} chiamava
 * {@code ExerciseReader}, il lettore dipende dal client del modello, il client dagli strumenti del
 * coach, gli strumenti dal pianificatore della settimana, e il pianificatore da {@code HeavyLegs}.
 * Spring Boot rifiuta i riferimenti circolari all'avvio, quindi il servizio è andato in crash. E la
 * suite era verde: le prove costruiscono i servizi a mano, con i mock, e le sole che avviano il
 * contesto sono gli {@code *IT}, che qui si saltano senza Docker.
 *
 * <p>Questa legge il grafo dalle classi, senza avviare niente: i costruttori dei componenti e i
 * parametri dei metodi {@code @Bean}. Un {@link ObjectProvider}, un {@link Optional} o un
 * {@code @Lazy} non sono archi - sono proprio il modo di spezzare un cerchio che serve. Il resto è
 * quello che fa Spring: un parametro dipende da ogni bean del suo tipo, e un bean fatto da un metodo
 * {@code @Bean} dipende anche dalla sua classe di configurazione.
 */
class TheBeansHaveNoCycleTest {

    @Test
    @DisplayName("il grafo dei bean non ha cerchi, cioè l'applicazione parte")
    void thereIsNoCycle() throws ClassNotFoundException {
        Map<Class<?>, List<Type>> needs = graph();
        assertThat(needs).as("il grafo si legge davvero").hasSizeGreaterThan(100);

        List<String> cycles = new ArrayList<>();
        Set<Class<?>> done = new HashSet<>();
        List<Class<?>> nodes = new ArrayList<>(needs.keySet());
        nodes.sort(Comparator.comparing(Class::getName));
        for (Class<?> start : nodes) {
            walk(start, needs, new ArrayDeque<>(), new HashSet<>(), done, cycles);
        }
        assertThat(cycles).as("cerchi fra i bean: Spring non avvia l'applicazione").isEmpty();
    }

    /**
     * Un componente con più costruttori dice a Spring quale usare: con {@code @Autowired}, o con uno senza argomenti. Senza,
     * Spring cerca quello senza argomenti, non lo trova, e l'applicazione non parte (21/11, {@code Turnstile}: visto solo
     * dalle IT, che senza Docker si saltano, e in produzione sarebbe stato un deploy fallito).
     */
    @Test
    @DisplayName("ogni componente con più costruttori dice a Spring quale usare")
    void everyBeanHasAConstructorSpringCanChoose() throws ClassNotFoundException {
        List<String> undecided = new ArrayList<>();
        for (var definition : new ClassPathScanningCandidateComponentProvider(true).findCandidateComponents("app.myono")) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            Constructor<?>[] all = type.getDeclaredConstructors();
            boolean chosen = all.length == 1
                    || Arrays.stream(all).anyMatch(c -> c.isAnnotationPresent(Autowired.class) || c.getParameterCount() == 0);
            if (!chosen) {
                undecided.add(type.getName());
            }
        }
        assertThat(undecided).as("più costruttori e nessun @Autowired: l'applicazione non parte").isEmpty();
    }

    /** Ogni tipo che produce un bean, con i tipi di cui ha bisogno per nascere. */
    private static Map<Class<?>, List<Type>> graph() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(true);
        Map<Class<?>, List<Type>> needs = new LinkedHashMap<>();
        for (var definition : scanner.findCandidateComponents("app.myono")) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            constructor(type).ifPresent(made -> needs.put(type, parameters(made)));
            needs.putIfAbsent(type, List.of());
            if (type.isAnnotationPresent(Configuration.class)) {
                for (Method method : type.getDeclaredMethods()) {
                    if (method.isAnnotationPresent(Bean.class)) {
                        List<Type> deps = new ArrayList<>(parameters(method));
                        deps.add(type);
                        needs.merge(method.getReturnType(), deps, (a, b) -> {
                            List<Type> all = new ArrayList<>(a);
                            all.addAll(b);
                            return all;
                        });
                    }
                }
            }
        }
        return needs;
    }

    /** Il costruttore che Spring usa: quello con {@code @Autowired}, o l'unico. */
    private static Optional<Constructor<?>> constructor(Class<?> type) {
        Constructor<?>[] all = type.getDeclaredConstructors();
        return Arrays.stream(all).filter(c -> c.isAnnotationPresent(Autowired.class)).findFirst()
                .or(() -> all.length == 1 ? Optional.of(all[0]) : Optional.empty());
    }

    private static List<Type> parameters(Executable made) {
        List<Type> out = new ArrayList<>();
        for (Parameter parameter : made.getParameters()) {
            if (parameter.isAnnotationPresent(Lazy.class)) {
                continue;
            }
            Type type = parameter.getParameterizedType();
            if (type instanceof ParameterizedType generic) {
                Type raw = generic.getRawType();
                if (raw == ObjectProvider.class || raw == Optional.class) {
                    continue;
                }
                if (raw instanceof Class<?> c && Collection.class.isAssignableFrom(c)) {
                    out.add(generic.getActualTypeArguments()[0]);
                    continue;
                }
                out.add(raw);
                continue;
            }
            out.add(type);
        }
        return out;
    }

    /** I bean che soddisfano un parametro: ogni tipo prodotto assegnabile a quello chiesto. */
    private static List<Class<?>> providers(Type wanted, Map<Class<?>, List<Type>> needs) {
        if (!(wanted instanceof Class<?> asked)) {
            return List.of();
        }
        return needs.keySet().stream().filter(asked::isAssignableFrom).toList();
    }

    private static void walk(Class<?> node, Map<Class<?>, List<Type>> needs, Deque<Class<?>> path,
            Set<Class<?>> onPath, Set<Class<?>> done, List<String> cycles) {
        if (done.contains(node)) {
            return;
        }
        if (onPath.contains(node)) {
            List<String> cycle = new ArrayList<>();
            boolean in = false;
            for (Class<?> step : (Iterable<Class<?>>) path::descendingIterator) {
                in |= step == node;
                if (in) {
                    cycle.add(step.getSimpleName());
                }
            }
            cycle.add(node.getSimpleName());
            cycles.add(String.join(" -> ", cycle));
            return;
        }
        onPath.add(node);
        path.push(node);
        Map<Class<?>, Boolean> seen = new HashMap<>();
        for (Type dep : needs.getOrDefault(node, List.of())) {
            for (Class<?> next : providers(dep, needs)) {
                if (seen.put(next, true) == null) {
                    walk(next, needs, path, onPath, done, cycles);
                }
            }
        }
        path.pop();
        onPath.remove(node);
        done.add(node);
    }
}
