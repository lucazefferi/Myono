package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LiveWorkoutService;
import app.myono.service.PlannedSessionService;
import app.myono.util.RateLimiter;

/**
 * «Salva allenamento» della corsa dal vivo (10/10): il corpo porta quello che la pagina manda, e niente di diverso
 * (revisione di sicurezza del lotto 1). L'ObjectMapper di Spring Boot ignora un campo in piu', prende 12,9 per 12, un
 * null per zero e l'ultima di due chiavi uguali: qui ognuna e' un 400, e il servizio non viene nemmeno chiamato. E il
 * corpo ha un tetto prima di Jackson, l'atleta un limite, e la copia sul telefono un'impronta che non dice chi e'.
 */
class ALiveRunSavesOnlyWhatThePageSendsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String GOOD = """
            {"key":"0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b","sport":"RUNNING","startedAt":1760100000000,
             "stoppedAt":1760103300000,"movingSeconds":3000,"distanceMeters":10020,"pauses":2,"sentAt":1760103310000,
             "owner":"%s","distanceTyped":false,"trailSeconds":null,"trailMeters":null}"""
            .formatted(LiveWorkoutController.draftOwnerOf(ATHLETE));
    /** Il corpo di prima del 13/12, senza il passo: lo manda una pagina aperta prima del rilascio. */
    private static final String BEFORE = GOOD.replace(",\"trailSeconds\":null,\"trailMeters\":null", "");

    private final LiveWorkoutService live = mock(LiveWorkoutService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final RateLimiter limiter = new RateLimiter();
    private final LiveWorkoutController controller;

    ALiveRunSavesOnlyWhatThePageSendsTest() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "A", Role.USER));
        when(live.save(eq(ATHLETE), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(new LiveWorkoutService.Saved(UUID.randomUUID(), null));
        controller = new LiveWorkoutController(currentUser, mock(CurrentAthlete.class),
                mock(PlannedSessionService.class), live, mock(app.myono.service.TrainingPlanService.class),
                mock(app.myono.service.WorkoutSessionService.class), limiter,
                mock(app.myono.service.HealthConsentService.class));
    }

    private static MockHttpServletRequest post(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/allenamento/corsa");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private int status(String body) throws Exception {
        return controller.save(post(body)).getStatusCode().value();
    }

    /** Un controller con il suo limitatore: il limite conta anche i rifiuti, e qui si prova il lettore. */
    private LiveWorkoutController fresh() {
        return new LiveWorkoutController(currentUser, mock(CurrentAthlete.class), mock(PlannedSessionService.class),
                live, mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.WorkoutSessionService.class),
                new RateLimiter(), mock(app.myono.service.HealthConsentService.class));
    }

    @Test
    @DisplayName("il corpo della pagina si salva, e la risposta porta la seduta da aprire")
    void theRealBodySaves() throws Exception {
        var answer = controller.save(post(GOOD));

        assertThat(answer.getStatusCode().value()).isEqualTo(200);
        assertThat(answer.getBody().get("redirect")).matches("^/sessions/[0-9a-f-]{36}$");
        ArgumentCaptor<LiveWorkoutService.LiveRun> sent = ArgumentCaptor.forClass(LiveWorkoutService.LiveRun.class);
        verify(live).save(eq(ATHLETE), sent.capture(), any(), any(), any(), anyBoolean(), any());
        assertThat(sent.getValue().sport()).isEqualTo(SportType.RUNNING);
        assertThat(sent.getValue().distanceMeters()).isEqualTo(10_020);
        assertThat(sent.getValue().phoneNow().toEpochMilli()).isEqualTo(1760103310000L);
    }

    @Test
    @DisplayName("un campo in piu', una chiave doppia, un decimale, un null, un campo che manca, testo in coda: 400")
    void anythingElseIsRefused() throws Exception {
        String[] refused = {
            GOOD.replace("\"pauses\":2", "\"pauses\":2,\"lat\":45.4"),
            GOOD.replace("\"pauses\":2", "\"pauses\":2,\"pauses\":3"),
            GOOD.replace("\"movingSeconds\":3000", "\"movingSeconds\":3000.5"),
            GOOD.replace("\"pauses\":2", "\"pauses\":null"),
            GOOD.replace("\"pauses\":2,", ""),
            GOOD.replace("\"distanceMeters\":10020,", ""),
            GOOD.replace("\"movingSeconds\":3000", "\"movingSeconds\":\"3000\""),
            GOOD + "{}",
            GOOD.replace("\"sport\":\"RUNNING\"", "\"sport\":\"STRENGTH\""),
            GOOD.replace("\"key\":\"0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b\"", "\"key\":\"una-chiave\""),
            "[]",
            "non e' JSON"
        };
        for (String body : refused) {
            assertThat(fresh().save(post(body)).getStatusCode().value()).as(body).isEqualTo(400);
        }
        verify(live, never()).save(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    /**
     * Un browser condiviso: l'atleta A lascia la corsa aperta, B entra da un'altra scheda e la sessione e' sua. Il corpo
     * porta l'impronta di A, e il server non la scrive nello storico di B (revisione di sicurezza del lotto 1).
     */
    @Test
    @DisplayName("la corsa di un'altra atleta, salvata con questa sessione, e' 409 e non si scrive")
    void aRunOfAnotherAthleteIsNotSavedHere() throws Exception {
        String hers = GOOD.replace(LiveWorkoutController.draftOwnerOf(ATHLETE),
                LiveWorkoutController.draftOwnerOf(UUID.randomUUID()));
        var answer = controller.save(post(hers));
        assertThat(answer.getStatusCode().value()).isEqualTo(409);
        assertThat(answer.getBody()).containsEntry("code", "OWNER");
        assertThat(fresh().save(post(GOOD.replaceAll(",\\s*\"owner\":\"[0-9a-f]+\"", ""))).getStatusCode().value())
                .as("senza impronta, un campo che manca").isEqualTo(400);
        verify(live, never()).save(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    /**
     * I km del tapis roulant scritti a mano (lotto 1b, 10/10): si salvano come tali, con gli stessi controlli. Un segno
     * che non e' un booleano e' un corpo che la pagina non manda; «scritto a mano» senza i km lo rifiuta il servizio, una
     * regola sola (LiveWorkoutServiceTest.typedWithoutKilometres, scan del lotto 1b).
     */
    @Test
    @DisplayName("i km scritti a mano si salvano come tali; con un segno che non e' un booleano, 400")
    void typedKilometres() throws Exception {
        String typed = GOOD.replace("\"distanceTyped\":false", "\"distanceTyped\":true");
        assertThat(status(typed)).isEqualTo(200);
        ArgumentCaptor<LiveWorkoutService.LiveRun> sent = ArgumentCaptor.forClass(LiveWorkoutService.LiveRun.class);
        verify(live).save(eq(ATHLETE), sent.capture(), any(), any(), any(), anyBoolean(), any());
        assertThat(sent.getValue().distanceTyped()).isTrue();
        assertThat(sent.getValue().distanceMeters()).isEqualTo(10_020);

        String[] refused = {
            GOOD.replace("\"distanceTyped\":false", "\"distanceTyped\":\"true\""),
            GOOD.replace("\"distanceTyped\":false", "\"distanceTyped\":1"),
            GOOD.replace("\"distanceTyped\":false", "\"distanceTyped\":null")
        };
        for (String body : refused) {
            assertThat(fresh().save(post(body)).getStatusCode().value()).as(body).isEqualTo(400);
        }
    }

    /**
     * Una pagina aperta prima del 13/12 manda il corpo di prima, senza il passo: una corsa a meta' durante il rilascio
     * prendeva un 400, «eliminalo e riprova». Si legge come una corsa senza passo, finche' la copia sul telefono di prima
     * puo' esistere (48 ore).
     */
    @Test
    @DisplayName("il corpo di una pagina aperta prima del 13/12 si salva ancora, senza il passo")
    void theBodyOfBeforeStillSaves() throws Exception {
        assertThat(status(BEFORE)).isEqualTo(200);
        ArgumentCaptor<LiveWorkoutService.LiveRun> sent = ArgumentCaptor.forClass(LiveWorkoutService.LiveRun.class);
        verify(live).save(eq(ATHLETE), sent.capture(), any(), any(), any(), anyBoolean(),
                org.mockito.ArgumentMatchers.isNull());
        assertThat(sent.getValue().distanceTyped()).isFalse();
        assertThat(fresh().save(post(BEFORE.replace("\"pauses\":2", "\"pauses\":2,\"lat\":45.4")))
                .getStatusCode().value()).as("lo stesso lettore severo").isEqualTo(400);
    }

    /** Il passo della corsa (13/12): secondi e metri, due elenchi di interi; il servizio li controlla. */
    @Test
    @DisplayName("il passo arriva al servizio com'e' scritto; un decimale o un elenco solo sono un 400")
    void theTrailReachesTheService() throws Exception {
        String withTrail = GOOD.replace("\"trailSeconds\":null,\"trailMeters\":null",
                "\"trailSeconds\":[0,5,10],\"trailMeters\":[0,17,34]");
        assertThat(status(withTrail)).isEqualTo(200);
        ArgumentCaptor<LiveWorkoutService.RunTrail> trail = ArgumentCaptor.forClass(LiveWorkoutService.RunTrail.class);
        verify(live).save(eq(ATHLETE), any(), any(), any(), any(), anyBoolean(), trail.capture());
        assertThat(trail.getValue().seconds()).containsExactly(0, 5, 10);
        assertThat(trail.getValue().meters()).containsExactly(0, 17, 34);
        assertThat(fresh().save(post(withTrail.replace("[0,17,34]", "[0,17.5,34]"))).getStatusCode().value())
                .isEqualTo(400);
        assertThat(fresh().save(post(GOOD.replace("\"trailMeters\":null,", "").replace(",\"trailMeters\":null", "")
                .replace("\"trailSeconds\":null", "\"trailSeconds\":[0,5]"))).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    @DisplayName("un tipo che non e' JSON e' un 400 in JSON, non la pagina d'errore")
    void aBodyThatIsNotJsonIsRefusedInJson() throws Exception {
        MockHttpServletRequest form = post(GOOD);
        form.setContentType("application/x-www-form-urlencoded");
        assertThat(controller.save(form).getBody()).containsEntry("code", "INVALID");
        MockHttpServletRequest broken = post(GOOD);
        broken.setContentType("non/un;tipo=\"");
        assertThat(fresh().save(broken).getStatusCode().value()).isEqualTo(400);
        MockHttpServletRequest charset = post(GOOD);
        charset.setContentType("application/json;charset=UTF-8");
        assertThat(fresh().save(charset).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("zero metri sono un GPS che non ha misurato niente: solo il tempo, non un rifiuto")
    void zeroMetresAreTimeOnly() throws Exception {
        assertThat(status(GOOD.replace("\"distanceMeters\":10020", "\"distanceMeters\":0"))).isEqualTo(200);
        ArgumentCaptor<LiveWorkoutService.LiveRun> sent = ArgumentCaptor.forClass(LiveWorkoutService.LiveRun.class);
        verify(live).save(eq(ATHLETE), sent.capture(), any(), any(), any(), anyBoolean(), any());
        assertThat(sent.getValue().distanceMeters()).isNull();
    }

    @Test
    @DisplayName("oltre il tetto e' 413, anche senza Content-Length, prima di Jackson")
    void aBodyHasACeiling() throws Exception {
        String padded = GOOD.substring(0, GOOD.length() - 1) + ",\"x\":\"" + "a".repeat(LiveWorkoutController.MOST_BYTES) + "\"}";
        MockHttpServletRequest request = post(padded);
        assertThat(controller.save(request).getStatusCode().value()).isEqualTo(413);
        verify(live, never()).save(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("una distanza impossibile per lo sport e' 422 IMPLAUSIBLE: il telefono offre di salvare senza")
    void anImpossibleDistanceIsTheOneThePhoneCanFix() throws Exception {
        when(live.save(eq(ATHLETE), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(new LiveWorkoutService.Saved(null, LiveWorkoutService.Refusal.IMPLAUSIBLE));
        var answer = controller.save(post(GOOD));
        assertThat(answer.getStatusCode().value()).isEqualTo(422);
        assertThat(answer.getBody()).containsEntry("code", "IMPLAUSIBLE");
    }

    @Test
    @DisplayName("l'undicesimo salvataggio in dieci minuti e' 429 con Retry-After; il gettone ha il secchio suo")
    void anAthleteHasALimit() throws Exception {
        for (int i = 0; i < LiveWorkoutController.SAVES_PER_WINDOW; i++) {
            assertThat(status(GOOD)).isEqualTo(200);
        }
        var refused = controller.save(post(GOOD));
        assertThat(refused.getStatusCode().value()).isEqualTo(429);
        assertThat(refused.getHeaders().getFirst("Retry-After")).isEqualTo("600");
        assertThat(controller.token(new org.springframework.security.web.csrf.DefaultCsrfToken("X-CSRF-TOKEN",
                "_csrf", "t")).getStatusCode().value()).as("il gettone non e' fermato dai salvataggi").isEqualTo(200);
    }

    @Test
    @DisplayName("l'impronta della copia: fissa per l'atleta, diversa per un'altra, e non contiene l'id")
    void theDraftOwnerIsStableAndSaysNothing() {
        String mine = LiveWorkoutController.draftOwnerOf(ATHLETE);
        assertThat(mine).matches("^[0-9a-f]{32}$");
        assertThat(LiveWorkoutController.draftOwnerOf(ATHLETE)).isEqualTo(mine);
        assertThat(LiveWorkoutController.draftOwnerOf(UUID.randomUUID())).isNotEqualTo(mine);
        assertThat(mine).doesNotContain(ATHLETE.toString().replace("-", "").substring(0, 8));
    }

    /**
     * La distanza di «Altro sport» la decide il server (15/11): il corpo e' quello di sempre, senza un campo che dica
     * «misuralo in distanza». Il controller lo chiede per la seduta dell'indirizzo, cercata per atleta, e lo passa al
     * servizio; senza una seduta, o con una che non lo dice, il salvataggio e' quello a tempo.
     */
    @Test
    @DisplayName("il salvataggio di «Altro sport» dice al servizio se la seduta dell'indirizzo si misura in distanza")
    void theServerDecidesWhetherTheOtherSportHasADistance() throws Exception {
        PlannedSessionService planned = mock(PlannedSessionService.class);
        UUID motocross = UUID.randomUUID();
        UUID yoga = UUID.randomUUID();
        when(planned.ownNameOf(ATHLETE, motocross)).thenReturn("Motocross");
        when(planned.ownNameOf(ATHLETE, yoga)).thenReturn("Yoga");
        when(planned.measuredByDistance(ATHLETE, motocross)).thenReturn(true);
        when(live.save(eq(ATHLETE), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(new LiveWorkoutService.Saved(UUID.randomUUID(), null));
        LiveWorkoutController mine = new LiveWorkoutController(currentUser, mock(CurrentAthlete.class), planned, live,
                mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.WorkoutSessionService.class),
                new RateLimiter(), mock(app.myono.service.HealthConsentService.class));
        String other = GOOD.replace("\"sport\":\"RUNNING\"", "\"sport\":\"OTHER\"");
        assertThat(other).as("il corpo di prova ha lo sport dove lo cerco").isNotEqualTo(GOOD);

        MockHttpServletRequest byDistance = post(other);
        byDistance.setParameter("seduta", motocross.toString());
        assertThat(mine.save(byDistance).getStatusCode().value()).isEqualTo(200);
        org.mockito.Mockito.verify(live).save(eq(ATHLETE), any(), any(), any(), eq("Motocross"), eq(true), any());

        MockHttpServletRequest byTime = post(other);
        byTime.setParameter("seduta", yoga.toString());
        assertThat(mine.save(byTime).getStatusCode().value()).isEqualTo(200);
        org.mockito.Mockito.verify(live).save(eq(ATHLETE), any(), any(), any(), eq("Yoga"), eq(false), any());
    }

    /**
     * La pagina dice al server che una registrazione e' aperta, e che e' stata eliminata (15/11, V234): l'atleta e' quello
     * della sessione, mai un parametro, e il bottone del messaggio in chat porta alla seduta aperta di chi lo tocca.
     */
    @Test
    @DisplayName("«aperta» e «chiusa» passano al servizio con l'atleta della sessione; «apri l'allenamento» porta alla sua seduta aperta")
    void theOpenRecordingIsNotedForTheAthleteOfTheSession() {
        app.myono.service.WorkoutSessionService workouts = mock(app.myono.service.WorkoutSessionService.class);
        LiveWorkoutController mine = new LiveWorkoutController(currentUser, mock(CurrentAthlete.class),
                mock(PlannedSessionService.class), live, mock(app.myono.service.TrainingPlanService.class), workouts,
                new RateLimiter(), mock(app.myono.service.HealthConsentService.class));
        UUID key = UUID.randomUUID();
        UUID session = UUID.randomUUID();

        assertThat(mine.noteOpen(key, "OTHER", 1760100000000L, 1760100005000L, session).getStatusCode().value())
                .isEqualTo(204);
        verify(live).noteOpen(eq(ATHLETE), eq(key), eq("OTHER"), eq(1760100000000L), eq(1760100005000L), eq(session),
                any());
        assertThat(mine.forgetOpen(key).getStatusCode().value()).isEqualTo(204);
        verify(live).forgetOpen(ATHLETE, key);

        for (int i = 0; i < LiveWorkoutController.OPEN_NOTES_PER_WINDOW; i++) {
            mine.noteOpen(key, "OTHER", 1760100000000L, null, null);
        }
        assertThat(mine.noteOpen(key, "OTHER", 1760100000000L, null, null).getStatusCode().value()).as("un tetto anche qui")
                .isEqualTo(429);

        UUID open = UUID.randomUUID();
        when(workouts.inProgress(ATHLETE)).thenReturn(java.util.Optional.of(
                new app.myono.dto.RunningWorkout(open, "Push day", java.time.Instant.now(), false)));
        assertThat(mine.openWorkout()).isEqualTo("redirect:/sessions/" + open);
        when(workouts.inProgress(ATHLETE)).thenReturn(java.util.Optional.empty());
        assertThat(mine.openWorkout()).as("chiusa nel frattempo: la Home").isEqualTo("redirect:/dashboard");
    }
}
