package app.myono;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Il mapper JSON delle prove che non avviano Spring: quello di Jackson 3 con i default di Jackson 2.
 *
 * <p>Il 18/10 (Spring Boot 4) Jackson passa alla 3, che ha cambiato dei default: un campo primitivo assente è un errore,
 * le proprietà escono in ordine alfabetico, un enum si scrive con {@code toString()}. L'applicazione tiene quelli di
 * prima ({@code spring.jackson.use-jackson2-defaults=true}), e le prove, scritte su un {@code new ObjectMapper()} di
 * Jackson 2, li tengono da qui: un {@code new ObjectMapper()} di Jackson 3 rifiutava il catalogo degli esercizi, che
 * l'applicazione legge senza errori.
 */
public final class TestJson {

    private TestJson() {
    }

    public static ObjectMapper mapper() {
        return JsonMapper.builder().configureForJackson2().build();
    }
}
