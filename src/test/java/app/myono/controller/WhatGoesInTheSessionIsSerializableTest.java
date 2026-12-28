package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Serializable;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Quello che un controller mette in sessione è serializzabile fino in fondo (13/11, SpotBugs
 * J2EE_STORE_OF_NON_SERIALIZABLE_OBJECT_INTO_SESSION). Oggi le sessioni stanno in memoria e non si scrivono mai; il giorno
 * che si salvano altrove (su disco a uno spegnimento, in un archivio condiviso) un oggetto che non si serializza le fa
 * cadere tutte, e chi era a metà della scheda della palestra o della lettura dal telefono la perde.
 *
 * <p>La prova percorre i componenti di ogni record, anche dentro una {@code List} o un {@code Set}, e chiede che ogni tipo
 * dell'applicazione sia {@link Serializable}: così un campo nuovo di un tipo nostro non serializzabile diventa rosso.
 */
class WhatGoesInTheSessionIsSerializableTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "app.myono.controller.HealthSyncController$Ticket",
        "app.myono.controller.TrainingPlanController$BuilderProposal",
        // La proposta di un piano in attesa del sì (30/11): lo diceva, e la richiesta e il mix dentro non lo erano. Con le
        // risposte di «Nuovo piano» (28/12), che stanno in sessione anche da sole.
        "app.myono.controller.PendingPlans$Pending",
        "app.myono.dto.PlanAnswers"})
    void everythingInsideIsSerializable(String name) throws Exception {
        List<String> notSerializable = new ArrayList<>();
        walk(Class.forName(name), new HashSet<>(), notSerializable);
        assertThat(notSerializable).as("tipi non serializzabili dentro %s", name).isEmpty();
    }

    private static void walk(Type type, Set<Type> seen, List<String> notSerializable) {
        if (!seen.add(type)) {
            return;
        }
        if (type instanceof ParameterizedType parameterized) {
            walk(parameterized.getRawType(), seen, notSerializable);
            for (Type argument : parameterized.getActualTypeArguments()) {
                walk(argument, seen, notSerializable);
            }
            return;
        }
        if (!(type instanceof Class<?> raw) || raw.isPrimitive()) {
            return;
        }
        if (!raw.getName().startsWith("app.myono.")) {
            // Le interfacce delle collezioni non lo dicono, ma ogni implementazione del JDK lo è; il resto del JDK lo dice.
            if (!raw.isInterface() && !Serializable.class.isAssignableFrom(raw)) {
                notSerializable.add(raw.getName());
            }
            return;
        }
        if (!Serializable.class.isAssignableFrom(raw)) {
            notSerializable.add(raw.getName());
        }
        if (raw.isRecord()) {
            for (RecordComponent component : raw.getRecordComponents()) {
                walk(component.getGenericType(), seen, notSerializable);
            }
        }
    }
}
