package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;

/**
 * Nessuno strumento fa niente senza sapere di chi sono i dati che tocca.
 *
 * <p>Viene dall'audit di sicurezza del settembre 2026, M-9, e da una CVE che non si può chiudere
 * aggiornando: Spring AI 1.1.8 ricade sul resolver globale dei tool, quindi una richiesta che non
 * ha dichiarato alcuno strumento può vederselo eseguire lo stesso. Qui è raggiungibile davvero,
 * perché {@code CoachClient.withoutTools()} è proprio la strada di chi legge materiale non fidato —
 * la foto di una scheda, la foto di un pasto, il testo che l'atleta ha scritto — e legge tutto
 * questo attraverso lo stesso modello che conosce il catalogo.
 *
 * <p>L'attenuante era che quelle strade non passano alcun {@code ToolContext}, quindi uno strumento
 * dispacciato lì si troverebbe senza atleta. <b>Ma l'audit non ha potuto verificarla metodo per
 * metodo, ed era quella verifica a decidere se il finding fosse Medio o Alto:</b> sarebbe bastato
 * un solo strumento che legge la chiave assente come «nessun filtro» perché diventasse
 * cross-tenant. Questo test è quella verifica, fatta una volta per tutte e ripetuta a ogni build —
 * e copre anche gli strumenti che non leggono dati di nessuno e che senza la guardia sarebbero
 * semplicemente partiti.
 *
 * <p>I delegati sono mock: se la guardia sparisse, la chiamata tornerebbe {@code null} invece di
 * lanciare, ed è esattamente il fallimento che si vuole vedere in rosso.
 */
class EveryToolFailsClosedWithoutAnAthleteTest {

    private final CoachTools tools = mock(CoachTools.class);
    private final CoachOperations operations = mock(CoachOperations.class);
    private final CoachLongView longView = mock(CoachLongView.class);
    private final CoachGestures gestures = mock(CoachGestures.class);
    private final AiCoachToolCatalog catalog = new AiCoachToolCatalog(tools, operations, longView, gestures);

    @Test
    @DisplayName("ogni @Tool rifiuta un contesto vuoto, e nessuno raggiunge il servizio sotto")
    void everyToolRefusesAnEmptyContext() {
        List<String> ranAnyway = new ArrayList<>();
        int checked = 0;

        for (Method tool : AiCoachToolCatalog.class.getDeclaredMethods()) {
            if (!tool.isAnnotationPresent(Tool.class)) {
                continue;
            }
            checked++;
            // Due contesti, perché sono due assenze diverse: la mappa vuota è la ricaduta sul
            // resolver globale, il null è la chiamata che non ne ha mai avuto uno.
            for (ToolContext missing : new ToolContext[] {new ToolContext(Map.of()), null}) {
                try {
                    tool.invoke(catalog, argumentsFor(tool, missing));
                    ranAnyway.add(tool.getName() + (missing == null ? " (null)" : " (vuoto)"));
                } catch (InvocationTargetException refused) {
                    assertThat(refused.getCause())
                            .as("%s deve rifiutare, non fallire in un altro modo", tool.getName())
                            .isInstanceOf(IllegalStateException.class);
                } catch (IllegalAccessException impossible) {
                    throw new AssertionError(impossible);
                }
            }
        }

        assertThat(ranAnyway)
                .as("uno strumento eseguito senza atleta nel contesto: è la condizione della CVE")
                .isEmpty();
        // Un pavimento contro «non ha guardato niente», non un conteggio: l'insieme esatto lo fissa
        // AiCoachToolCatalogBoundaryTest, e un pavimento a 21 andava rosso quando si toglievano
        // strumenti apposta (scan S-099, S-100).
        assertThat(checked)
                .as("il catalogo deve esporre gli strumenti, o questo test non ha guardato nulla")
                .isGreaterThanOrEqualTo(10);
        // E il rifiuto arriva prima del delegato: nessuna query è stata preparata per nessuno.
        verifyNoInteractions(tools, operations, longView, gestures);
    }

    /** Valori qualsiasi per i parametri del modello: quello che conta è il contesto. */
    private static Object[] argumentsFor(Method tool, ToolContext context) {
        Parameter[] parameters = tool.getParameters();
        Object[] arguments = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            Class<?> type = parameters[i].getType();
            if (type == ToolContext.class) {
                arguments[i] = context;
            } else if (type == int.class) {
                arguments[i] = 7;
            } else if (type == double.class) {
                arguments[i] = 1.0;
            } else if (type == boolean.class) {
                arguments[i] = false;
            } else if (type == List.class) {
                arguments[i] = List.of("GOALS");
            } else {
                arguments[i] = null;
            }
        }
        return arguments;
    }
}
