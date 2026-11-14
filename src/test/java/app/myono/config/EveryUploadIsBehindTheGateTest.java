package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import jakarta.servlet.http.Part;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/**
 * Ogni handler che prende un file ha il suo indirizzo in {@link UploadGate#PATHS}, e l'elenco non ha indirizzi in più
 * (14/11).
 *
 * <p>Il cancello fa passare un multipart solo verso un elenco chiuso di indirizzi, e un elenco scritto a mano si allontana
 * dal codice: un caricamento nuovo risponderebbe 415 senza che niente lo dica, e un indirizzo tolto resterebbe aperto ai
 * file. Qui gli handler si leggono per riflessione, come {@code EveryToolFailsClosedWithoutAnAthleteTest} legge gli
 * strumenti: ogni metodo di un {@code @Controller} con una mappatura, e un parametro che è un file - un
 * {@link MultipartFile}, un elenco o un array di loro, una {@link Part}, un {@link MultipartHttpServletRequest}, o un
 * oggetto nostro con un campo di quei tipi - dà i suoi indirizzi, con quello della classe davanti.
 */
class EveryUploadIsBehindTheGateTest {

    @Test
    @DisplayName("gli indirizzi del cancello sono esattamente quelli degli handler che prendono file")
    void theListIsTheHandlers() throws Exception {
        Set<String> handlers = new TreeSet<>();
        int controllers = 0;
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        for (var candidate : scanner.findCandidateComponents("app.myono")) {
            Class<?> type = Class.forName(candidate.getBeanClassName());
            if (type.getProtectionDomain().getCodeSource().getLocation().getPath().contains("test-classes")) {
                continue; // i controller finti delle prove, come quello di AFullSpoolIsNotAFiveHundredTest
            }
            controllers++;
            RequestMapping onTheClass = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            List<String> prefixes = onTheClass == null || onTheClass.path().length == 0
                    ? List.of("") : List.of(onTheClass.path());
            for (Method method : type.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null || !takesAFile(method)) {
                    continue;
                }
                for (String prefix : prefixes) {
                    for (String path : mapping.path().length == 0 ? new String[] {""} : mapping.path()) {
                        handlers.add(prefix + path);
                    }
                }
            }
        }

        assertThat(controllers).as("i controller si trovano davvero").isGreaterThan(20);
        assertThat(handlers).as("gli handler che prendono file si trovano davvero").hasSizeGreaterThanOrEqualTo(10);
        assertThat(new TreeSet<>(UploadGate.PATHS))
                .as("UploadGate.PATHS: un indirizzo nuovo che prende file si scrive lì, uno tolto se ne va")
                .isEqualTo(handlers);
    }

    @Test
    @DisplayName("la ricerca vede ogni forma di un parametro che porta un file")
    void theGuardSeesEveryShape() throws Exception {
        for (String name : List.of("one", "many", "array", "part", "request", "form")) {
            assertThat(takesAFile(Shapes.class.getDeclaredMethod(name, parameterOf(name))))
                    .as(name).isTrue();
        }
        assertThat(takesAFile(Shapes.class.getDeclaredMethod("words", List.class))).isFalse();
        assertThat(takesAFile(Shapes.class.getDeclaredMethod("text", String.class))).isFalse();
    }

    private static Class<?> parameterOf(String name) {
        return switch (name) {
            case "one" -> MultipartFile.class;
            case "many" -> List.class;
            case "array" -> MultipartFile[].class;
            case "part" -> Part.class;
            case "request" -> MultipartHttpServletRequest.class;
            default -> AForm.class;
        };
    }

    @SuppressWarnings("unused")
    private static final class Shapes {
        void one(MultipartFile file) { }
        void many(List<MultipartFile> files) { }
        void array(MultipartFile[] files) { }
        void part(Part part) { }
        void request(MultipartHttpServletRequest request) { }
        void form(AForm form) { }
        void words(List<String> words) { }
        void text(String text) { }
    }

    @SuppressWarnings("unused")
    private static final class AForm {
        private String name;
        private MultipartFile photo;
    }

    /** Se uno dei parametri del metodo porta un file. */
    static boolean takesAFile(Method method) {
        for (int i = 0; i < method.getParameterCount(); i++) {
            Parameter parameter = method.getParameters()[i];
            ResolvableType type = ResolvableType.forMethodParameter(new MethodParameter(method, i));
            if (isAFile(type) || ownFormWithAFile(parameter.getType())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAFile(ResolvableType type) {
        Class<?> raw = type.resolve(Object.class);
        if (MultipartFile.class.isAssignableFrom(raw) || Part.class.isAssignableFrom(raw)
                || MultipartHttpServletRequest.class.isAssignableFrom(raw)) {
            return true;
        }
        if (raw.isArray()) {
            return isAFile(type.getComponentType());
        }
        if (Collection.class.isAssignableFrom(raw)) {
            return isAFile(type.asCollection().getGeneric(0));
        }
        return false;
    }

    /** Un oggetto nostro legato dal modulo, con un campo che è un file: anche lui fa leggere le parti. */
    private static boolean ownFormWithAFile(Class<?> type) {
        if (!type.getName().startsWith("app.myono.")) {
            return false;
        }
        for (Field field : type.getDeclaredFields()) {
            if (isAFile(ResolvableType.forField(field))) {
                return true;
            }
        }
        return false;
    }
}
