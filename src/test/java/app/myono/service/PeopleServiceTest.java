package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.FollowRepository;
import app.myono.repository.FollowRepository.Followed;
import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.event.FollowStarted;
import app.myono.service.PeopleService.Act;
import app.myono.service.PeopleService.Acted;
import app.myono.service.PeopleService.Tab;
import app.myono.util.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;

/** The rules of «Follower» that are not SQL: the search, the limits, the new ones and what an act comes to. */
class PeopleServiceTest {

    private final UUID me = UUID.randomUUID();
    private final FollowRepository follows = mock(FollowRepository.class);
    private final RateLimiter limits = mock(RateLimiter.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PeopleService people = new PeopleService(follows, limits, events);

    private void allowed(boolean yes) {
        when(limits.tryConsumeFor(any(UUID.class), anyString(), anyLong(), any(Duration.class))).thenReturn(yes);
    }

    @Test
    @DisplayName("si cerca per nome da due caratteri in su, senza maiuscole né accenti, e oltre il tetto non si cerca")
    void theSearch() {
        when(follows.me(me)).thenReturn(new PeopleMe("Luca", "abcdef012345", 0, 0, 0));
        when(follows.followers(eq(me), anyInt(), anyInt())).thenReturn(List.of());
        when(follows.seeTheFollowers(me)).thenReturn(Optional.empty());
        allowed(true);

        PeopleService.Page one = people.page(me, Tab.FOLLOWERS, 0, "M", null);
        assertThat(one.searched()).as("una lettera sola: troppo poco").isTrue();
        verify(follows, never()).search(any(), anyString(), anyInt());

        PeopleService.Page two = people.page(me, Tab.FOLLOWERS, 0, "  Nicolò   Rossi ", null);
        verify(follows).search(me, "nicolo rossi", PeopleService.MOST_FOUND);
        assertThat(two.typed()).as("nella casella resta com'è scritto").isEqualTo("Nicolò   Rossi");

        allowed(false);
        assertThat(people.page(me, Tab.FOLLOWERS, 0, "marco", null).searchRefused()).isTrue();
    }

    @Test
    @DisplayName("aprire la pagina vede i follower: è nuovo solo chi è arrivato dopo la visita prima")
    void openingSeesTheFollowers() {
        java.time.Instant before = java.time.Instant.parse("2026-12-13T10:00:00Z");
        when(follows.me(me)).thenReturn(new PeopleMe("Luca", "abcdef012345", 2, 0, 0));
        when(follows.followers(eq(me), anyInt(), anyInt())).thenReturn(List.of());
        when(follows.seeTheFollowers(me)).thenReturn(Optional.of(before));

        PeopleService.Page page = people.page(me, Tab.FOLLOWERS, 0, null, null);
        verify(follows).seeTheFollowers(me);
        assertThat(page.isNew(new Person(UUID.randomUUID(), "c", "Nuovo", false, true, false, before.plusSeconds(1), null, 0)))
                .isTrue();
        assertThat(page.isNew(new Person(UUID.randomUUID(), "c", "Vecchio", false, true, false, before, null, 0))).isFalse();
        assertThat(page.isNew(new Person(UUID.randomUUID(), "c", "Seguito", true, false, false, before.plusSeconds(1), null, 0)))
                .as("chi segui tu non è un follower").isFalse();
    }

    @Test
    @DisplayName("una pagina in più dice che ce n'è un'altra, e mostra solo le sue righe")
    void onePageMore() {
        when(follows.me(me)).thenReturn(new PeopleMe("Luca", "abcdef012345", 0, 11, 0));
        when(follows.seeTheFollowers(me)).thenReturn(Optional.empty());
        List<Person> eleven = new java.util.ArrayList<>();
        for (int i = 0; i < PeopleService.A_PAGE + 1; i++) {
            eleven.add(new Person(UUID.randomUUID(), "abcdef01234" + (i % 10), "P" + i, true, false, false, null, null, 0));
        }
        when(follows.following(me, 0, PeopleService.A_PAGE + 1)).thenReturn(eleven);

        PeopleService.Page page = people.page(me, Tab.FOLLOWING, 0, null, null);
        assertThat(page.more()).isTrue();
        assertThat(page.rows()).hasSize(PeopleService.A_PAGE);
    }

    @Test
    @DisplayName("un codice che non è un codice, o la propria persona, non fa niente")
    void notThere() {
        allowed(true);
        assertThat(people.act(me, "../../x", Act.FOLLOW)).isEqualTo(Acted.NOT_THERE);
        when(follows.byCode(me, "abcdef012345")).thenReturn(Optional.of(
                new Person(me, "abcdef012345", "Io", false, false, false, null, null, 0)));
        assertThat(people.act(me, "abcdef012345", Act.BLOCK)).isEqualTo(Acted.NOT_THERE);
        verify(follows, never()).block(any(), any());
    }

    @Test
    @DisplayName("seguire oltre il tetto lo dice, e oltre i gesti dell'ora non si fa niente")
    void fullAndTooOften() {
        UUID marco = UUID.randomUUID();
        when(follows.byCode(me, "abcdef012345")).thenReturn(Optional.of(
                new Person(marco, "abcdef012345", "Marco", false, true, false, null, null, 0)));
        allowed(true);
        when(follows.follow(me, marco)).thenReturn(Followed.FULL);
        assertThat(people.act(me, "abcdef012345", Act.FOLLOW)).isEqualTo(Acted.FULL);
        verify(events, never()).publishEvent(any(Object.class));

        when(follows.follow(me, marco)).thenReturn(Followed.FOLLOWED);
        assertThat(people.act(me, "abcdef012345", Act.FOLLOW)).isEqualTo(Acted.DONE);
        verify(events).publishEvent(new FollowStarted(marco, me));

        allowed(false);
        assertThat(people.act(me, "abcdef012345", Act.REMOVE)).isEqualTo(Acted.TOO_OFTEN);
        verify(follows, never()).removeFollower(any(), any());
    }

    @Test
    @DisplayName("la faccia di una riga è la prima lettera intera del nome")
    void theInitial() {
        assertThat(new Person(me, "c", "élodie", false, false, false, null, null, 0).initial()).isEqualTo("É");
        assertThat(new Person(me, "c", "🏃 Run", false, false, false, null, null, 0).initial())
                .isEqualTo("🏃");
        assertThat(new Person(me, "c", " ", false, false, false, null, null, 0).initial()).isEqualTo("?");
    }
}
