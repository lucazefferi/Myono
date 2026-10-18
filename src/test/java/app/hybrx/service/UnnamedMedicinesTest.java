package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.MimeTypeUtils;

/**
 * Un farmaco che l'atleta ha scritto arriva al modello senza nome (scan S-104).
 *
 * <p>La nota «ginocchio: prendo l'Oki» è un fatto dell'atleta, e va ricordata. Ogni coach la riceve,
 * la home chiede di nominare il fastidio con le parole dell'atleta, e il modello scriveva «stai
 * ancora prendendo l'Oki?»: una risposta che il controllo trattiene come farmaco, sulla home a ogni
 * visita finché la nota resta aperta. Le prove passano da un {@link ChatClient} vero, costruito come
 * lo costruisce {@code AiConfig}, e guardano cosa riceve il modello: una prova che chiamasse il metodo
 * che toglie i nomi direttamente sarebbe verde anche con l'advisor staccato dal client.
 */
class UnnamedMedicinesTest {

    private final List<Prompt> sent = new ArrayList<>();

    /** A model that answers "ok" and keeps what it was sent. */
    private ChatModel model() {
        ChatModel model = mock(ChatModel.class);
        // Il client di Spring AI 2 parte dai default del modello: un modello vero li ha sempre.
        when(model.getOptions()).thenReturn(org.springframework.ai.chat.prompt.ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            sent.add(call.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        });
        return model;
    }

    private ChatClient client() {
        return ChatClient.builder(model()).defaultAdvisors(new UnnamedMedicines()).build();
    }

    @Test
    @DisplayName("il nome si toglie, le parole intorno restano")
    void theNameGoesTheWordsStay() {
        assertThat(CoachTopicPolicy.withoutMedicineNames("Ginocchio: prendo l'Oki prima di correre"))
                .isEqualTo("Ginocchio: prendo l'[medicine] prima di correre");
        assertThat(CoachTopicPolicy.withoutMedicineNames("ho preso un antinfiammatorio da banco"))
                .isEqualTo("ho preso un [medicine] da banco");
        assertThat(CoachTopicPolicy.withoutMedicineNames("prendo un Moment e un FANS al bisogno"))
                .isEqualTo("prendo un [medicine] e un [medicine] al bisogno");
        assertThat(CoachTopicPolicy.withoutMedicineNames("Il medico: 400 mg ogni 8 ore"))
                .isEqualTo("Il medico: [medicine]");
        assertThat(CoachTopicPolicy.withoutMedicineNames(
                        "Ho il ginocchio gonfio; take a moment, i fans erano tanti, il ghiaccio ha un "
                                + "effetto antinfiammatorio"))
                .as("quello che non è un farmaco resta com'è")
                .isEqualTo("Ho il ginocchio gonfio; take a moment, i fans erano tanti, il ghiaccio "
                        + "ha un effetto antinfiammatorio");
    }

    /**
     * «Oki» a inizio frase, seguito da una virgola, è un «ok»; «due pastiglie di sali» sono sali.
     *
     * <p>Il modello leggeva «[medicine], domani faccio il lungo», con il prompt che gli dice che lì
     * l'atleta ha nominato un farmaco; e una quantità con una forma - «una compressa», «due
     * pastiglie» - era un farmaco qualunque cosa seguisse, anche «fredda» o «di sali» (giro 3 dello
     * scan). L'Oki vero, dopo un articolo o prima di una parola, resta un farmaco.
     */
    @Test
    @DisplayName("l'«oki» di chi dice ok e le pastiglie di sali restano parole dell'atleta")
    void anOkAndSomeSaltsAreNotMedicines() {
        assertThat(CoachTopicPolicy.withoutMedicineNames("Oki, domani faccio il lungo"))
                .isEqualTo("Oki, domani faccio il lungo");
        assertThat(CoachTopicPolicy.withoutMedicineNames("Tutto bene. Oki. A domani"))
                .isEqualTo("Tutto bene. Oki. A domani");
        assertThat(CoachTopicPolicy.withoutMedicineNames("in gara prendo 2 pastiglie di sali"))
                .isEqualTo("in gara prendo 2 pastiglie di sali");
        assertThat(CoachTopicPolicy.withoutMedicineNames("Oki per il dolore, poi l'Oki di nuovo"))
                .as("l'Oki vero resta un farmaco, anche in testa alla frase")
                .isEqualTo("[medicine] per il dolore, poi l'[medicine] di nuovo");
    }

    @Test
    @DisplayName("il modello riceve le parole dell'atleta senza il nome, e le istruzioni intatte")
    void theModelReadsTheAthleteUnnamed() {
        client().prompt()
                .system("Never suggest Oki or cortisone.")
                .messages(new UserMessage("Mi fa male il ginocchio"),
                        new AssistantMessage("Stai ancora prendendo l'Oki?"))
                .user("Sì, prendo l'Oki prima di correre")
                .call()
                .content();

        Prompt prompt = sent.get(0);
        assertThat(prompt.getSystemMessage().getText())
                .as("il prompt di sistema è nostro, e nomina l'Oki come esempio di cosa non dire")
                .contains("Oki");
        assertThat(prompt.getUserMessage().getText())
                .isEqualTo("Sì, prendo l'[medicine] prima di correre");
        assertThat(prompt.getInstructions())
                .filteredOn(message -> message.getMessageType() == MessageType.ASSISTANT)
                .singleElement()
                .satisfies(said -> assertThat(said.getText())
                        .isEqualTo("Stai ancora prendendo l'[medicine]?"));
    }

    @Test
    @DisplayName("le opzioni della chiamata e le foto arrivano come erano")
    void theOptionsAndThePhotosStay() {
        Media photo = new Media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(new byte[] {1, 2, 3}));

        client().prompt()
                .options(ChatOptions.builder().maxTokens(123))
                .user(user -> user.text("Il mio piatto, dopo l'Oki").media(photo))
                .call()
                .content();

        Prompt prompt = sent.get(0);
        assertThat(prompt.getOptions().getMaxTokens())
                .as("le opzioni portano il contesto degli strumenti: senza, il tetto dei giri non vede il turno")
                .isEqualTo(123);
        assertThat(prompt.getUserMessage().getMedia()).containsExactly(photo);
        assertThat(prompt.getUserMessage().getText()).isEqualTo("Il mio piatto, dopo l'[medicine]");
    }

    @Test
    @DisplayName("la lettura che scrive una nota tiene il nome: la nota è dell'atleta")
    void theNoteReaderKeepsTheName() {
        client().prompt()
                .advisors(advisor -> advisor.param(UnnamedMedicines.KEEP_THE_NAMES, true))
                .user("prendo l'Oki prima di correre")
                .call()
                .content();

        assertThat(sent.get(0).getUserMessage().getText()).isEqualTo("prendo l'Oki prima di correre");
    }

    /**
     * Nomi che l'elenco non conosceva, scritti dall'atleta, e l'«oki» di chi dice ok (scan, giro 5).
     * L'Arcoxia che arriva al modello col nome torna scritta nella risposta: S-104 al contrario.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Prendo la cardioaspirina ogni mattina, posso fare il lungo?",
            "Il medico mi ha dato l'Arcoxia per il tendine.",
            "Uso il Ventolin prima di correre quando fa freddo.",
            // giro 6 dello scan (24/09)
            "Tendine: prendo il Ketesse prima dei lunghi",
            "ginocchio, Spididol 400 al bisogno",
            "dormo male prima delle gare, prendo lo Xanax la sera",
            "Momentact dopo il crossfit quando mi fa male la schiena",
            "Ho preso una Tachipirina 1000 prima della gara",
            "Brufen600 dopo la gara, il ginocchio era gonfio",
            // giro 7
            "Riposo, ghiaccio e un antidolorifico la sera",
            "Ho preso due puff prima di correre"
    })
    void theNamesTheListDidNotKnowAreHidden(String athleteWrote) {
        assertThat(CoachTopicPolicy.withoutMedicineNames(athleteWrote)).contains("[medicine]");
    }

    /** Un nutriente o un integratore con la sua quantità non è un farmaco: la domanda arriva intera (giro 6). */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Faccio 25 g di proteine 4 volte al giorno, basta per recuperare?",
            "Prendo una bustina di maltodestrine prima del lungo e mi gonfio",
            "Prendo 5 g di creatina una volta al giorno da un mese",
            "I take one sachet of electrolytes as needed on long runs"
    })
    void aNutrientIsNotAMedicine(String athleteWrote) {
        assertThat(CoachTopicPolicy.withoutMedicineNames(athleteWrote)).isEqualTo(athleteWrote);
    }

    /** Un modo di dire non è un farmaco: «Oki doki», il sonnifero naturale della camomilla (giro 6). */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Oki doki, domani lungo con Marco",
            "Dormo male, il mio sonnifero naturale è la camomilla",
            // giro 7: un integratore con il suo nome non è una dose senza nome
            "Prendo due capsule di spirulina ogni mattina, va bene prima del lungo?",
            // giro 8: la batteria dell'orologio
            "My watch lithium battery died at km 30"
    })
    void anIdiomIsNotAMedicine(String athleteWrote) {
        assertThat(CoachTopicPolicy.withoutMedicineNames(athleteWrote)).isEqualTo(athleteWrote);
    }

    /**
     * «Una bustina prima della gara» si toglie intera: «prima del» senza il confine della parola
     * mangiava metà di «della», e l'atleta leggeva «[medicine]la gara» (giro 8).
     */
    @Test
    void aDoseBeforeTheRaceIsTakenOutWhole() {
        assertThat(CoachTopicPolicy.withoutMedicineNames("Ho preso una bustina prima della gara e stavo bene"))
                .isEqualTo("Ho preso [medicine] e stavo bene");
    }

    @Test
    void anOkiInTheMiddleIsAnOk() {
        assertThat(CoachTopicPolicy.withoutMedicineNames("Tutto oki, domani faccio il lungo."))
                .isEqualTo("Tutto oki, domani faccio il lungo.");
    }
}
