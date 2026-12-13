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
import app.myono.service.PeopleService.Act;
import app.myono.service.PeopleService.Acted;
import app.myono.service.PeopleService.Named;
import app.myono.service.PeopleService.Tab;
import app.myono.util.RateLimiter;

/** The rules of «Persone» that are not SQL: the user name, the search, the limits and what an act comes to. */
class PeopleServiceTest {

    private final UUID me = UUID.randomUUID();
    private final FollowRepository follows = mock(FollowRepository.class);
    private final RateLimiter limits = mock(RateLimiter.class);
    private final PeopleService people = new PeopleService(follows, limits);

    private void allowed(boolean yes) {
        when(limits.tryConsumeFor(any(UUID.class), anyString(), anyLong(), any(Duration.class))).thenReturn(yes);
    }

    @Test
    @DisplayName("un nome utente si scrive minuscolo e senza @, con lettere, cifre, punto e trattino basso")
    void theNameIsCleanedAndChecked() {
        allowed(true);
        when(follows.setHandle(me, "luca.z")).thenReturn(true);

        assertThat(people.name(me, "  @Luca.Z ")).isEqualTo(Named.SAVED);
        verify(follows).setHandle(me, "luca.z");
        assertThat(people.name(me, "lu")).isEqualTo(Named.BAD);
        assertThat(people.name(me, "luca z")).isEqualTo(Named.BAD);
        assertThat(people.name(me, "lucà")).isEqualTo(Named.BAD);
        assertThat(people.name(me, "a".repeat(25))).isEqualTo(Named.BAD);
        assertThat(people.name(me, "")).isEqualTo(Named.CLEARED);
        verify(follows).setHandle(me, null);
    }

    @Test
    @DisplayName("un nome già preso lo dice, e oltre i cambi del giorno non si scrive niente")
    void takenAndTooOften() {
        allowed(true);
        when(follows.setHandle(me, "marco")).thenReturn(false);
        assertThat(people.name(me, "marco")).isEqualTo(Named.TAKEN);

        allowed(false);
        assertThat(people.name(me, "marco.r")).isEqualTo(Named.TOO_OFTEN);
        verify(follows, never()).setHandle(me, "marco.r");
    }

    @Test
    @DisplayName("si cerca da due caratteri in su, e oltre il tetto la ricerca non parte")
    void theSearch() {
        when(follows.me(me)).thenReturn(new PeopleMe(null, "abcdef012345", 0, 0, 0));
        when(follows.followers(eq(me), anyInt(), anyInt())).thenReturn(List.of());
        allowed(true);

        PeopleService.Page one = people.page(me, Tab.FOLLOWERS, 0, "M");
        assertThat(one.searched()).as("una lettera sola: troppo poco, e non un nome").isTrue();
        verify(follows, never()).search(any(), anyString(), anyInt());

        people.page(me, Tab.FOLLOWERS, 0, "@Ma");
        verify(follows).search(me, "ma", PeopleService.MOST_FOUND);

        allowed(false);
        assertThat(people.page(me, Tab.FOLLOWERS, 0, "marco").searchRefused()).isTrue();
    }

    @Test
    @DisplayName("una pagina in più dice che ce n'è un'altra, e mostra solo le sue righe")
    void onePageMore() {
        when(follows.me(me)).thenReturn(new PeopleMe(null, "abcdef012345", 0, 11, 0));
        List<Person> eleven = new java.util.ArrayList<>();
        for (int i = 0; i < PeopleService.A_PAGE + 1; i++) {
            eleven.add(new Person(UUID.randomUUID(), "abcdef01234" + (i % 10), "P" + i, null, true, false, false, null, null));
        }
        when(follows.following(me, 0, PeopleService.A_PAGE + 1)).thenReturn(eleven);

        PeopleService.Page page = people.page(me, Tab.FOLLOWING, 0, null);
        assertThat(page.more()).isTrue();
        assertThat(page.rows()).hasSize(PeopleService.A_PAGE);
    }

    @Test
    @DisplayName("un codice che non è un codice, o la propria persona, non fa niente")
    void notThere() {
        allowed(true);
        assertThat(people.act(me, "../../x", Act.FOLLOW)).isEqualTo(Acted.NOT_THERE);
        when(follows.byCode(me, "abcdef012345")).thenReturn(Optional.of(
                new Person(me, "abcdef012345", "Io", null, false, false, false, null, null)));
        assertThat(people.act(me, "abcdef012345", Act.BLOCK)).isEqualTo(Acted.NOT_THERE);
        verify(follows, never()).block(any(), any());
    }

    @Test
    @DisplayName("seguire oltre il tetto lo dice, e oltre i gesti dell'ora non si fa niente")
    void fullAndTooOften() {
        UUID marco = UUID.randomUUID();
        when(follows.byCode(me, "abcdef012345")).thenReturn(Optional.of(
                new Person(marco, "abcdef012345", "Marco", null, false, true, false, null, null)));
        allowed(true);
        when(follows.follow(me, marco)).thenReturn(Followed.FULL);
        assertThat(people.act(me, "abcdef012345", Act.FOLLOW)).isEqualTo(Acted.FULL);

        when(follows.follow(me, marco)).thenReturn(Followed.FOLLOWED);
        assertThat(people.act(me, "abcdef012345", Act.FOLLOW)).isEqualTo(Acted.DONE);

        allowed(false);
        assertThat(people.act(me, "abcdef012345", Act.REMOVE)).isEqualTo(Acted.TOO_OFTEN);
        verify(follows, never()).removeFollower(any(), any());
    }

    @Test
    @DisplayName("la faccia di una riga è la prima lettera intera del nome")
    void theInitial() {
        assertThat(new Person(me, "c", "élodie", null, false, false, false, null, null).initial()).isEqualTo("É");
        assertThat(new Person(me, "c", "🏃 Run", null, false, false, false, null, null).initial())
                .isEqualTo("🏃");
        assertThat(new Person(me, "c", " ", "marco", false, false, false, null, null).initial()).isEqualTo("M");
    }
}
