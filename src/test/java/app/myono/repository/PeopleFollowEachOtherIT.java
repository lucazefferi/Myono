package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.FollowRepository.Followed;
import app.myono.dto.Person;

/**
 * Following without asking, following back, blocking and the search (V286, 13/12), on a real PostgreSQL: who may see
 * whom is decided inside the queries, so it is proved on them.
 */
@SpringBootTest
@RequiresDocker
class PeopleFollowEachOtherIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowRepository follows;

    private String codeOf(UUID athlete) {
        return jdbc.queryForObject("SELECT profile_code FROM users WHERE id = ?", String.class, athlete);
    }

    @Test
    @DisplayName("si segue senza chiedere, chi è seguito lo vede e può ricambiare")
    void followAndFollowBack() {
        UUID luca = ItUsers.insert(jdbc, "follow-luca");
        UUID marco = ItUsers.insert(jdbc, "follow-marco");

        assertThat(follows.follow(luca, marco)).isEqualTo(Followed.FOLLOWED);
        assertThat(follows.follow(luca, marco)).isEqualTo(Followed.ALREADY);

        assertThat(follows.followers(marco, 0, 10)).singleElement().satisfies(p -> {
            assertThat(p.id()).isEqualTo(luca);
            assertThat(p.followsMe()).isTrue();
            assertThat(p.iFollow()).as("Marco non ha ancora ricambiato").isFalse();
        });
        assertThat(follows.follow(marco, luca)).isEqualTo(Followed.FOLLOWED);
        assertThat(follows.following(luca, 0, 10)).singleElement()
                .satisfies(p -> assertThat(p.followsMe()).isTrue());
        assertThat(follows.me(luca).followers()).isEqualTo(1);
        assertThat(follows.me(luca).following()).isEqualTo(1);
    }

    @Test
    @DisplayName("un blocco toglie i due follow e nasconde chi blocca: niente ricerca, niente link, niente follow")
    void aBlockHidesTheBlocker() {
        UUID luca = ItUsers.insert(jdbc, "block-luca");
        UUID marco = ItUsers.insert(jdbc, "block-marco");
        String name = "Blocco" + Long.toString(System.nanoTime(), 36);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", name, luca);
        follows.follow(luca, marco);
        follows.follow(marco, luca);

        follows.block(luca, marco);

        assertThat(follows.following(luca, 0, 10)).isEmpty();
        assertThat(follows.followers(luca, 0, 10)).isEmpty();
        assertThat(follows.byCode(marco, codeOf(luca))).as("Marco non apre il link di Luca").isEmpty();
        assertThat(follows.search(marco, FollowRepository.folded(name), 20)).as("né lo trova").isEmpty();
        assertThat(follows.follow(marco, luca)).isEqualTo(Followed.NOT_THERE);
        assertThat(follows.byCode(luca, codeOf(marco))).as("Luca vede chi ha bloccato, per sbloccarlo")
                .hasValueSatisfying(p -> assertThat(p.iBlocked()).isTrue());

        follows.unblock(luca, marco);
        assertThat(follows.following(luca, 0, 10)).as("sbloccare non rimette i follow").isEmpty();
        assertThat(follows.follow(marco, luca)).isEqualTo(Followed.FOLLOWED);
    }

    @Test
    @DisplayName("si cerca un pezzo del nome dell'iscrizione, senza maiuscole né accenti, e il trattino basso è una lettera")
    void theSearchIsByTheName() {
        String tag = Long.toString(System.nanoTime(), 36);
        UUID me = ItUsers.insert(jdbc, "search-me");
        UUID nicolo = ItUsers.insert(jdbc, "search-nicolo");
        UUID other = ItUsers.insert(jdbc, "search-other");
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", "Nicolò Rossi_" + tag, nicolo);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", "Nicola Rossix" + tag, other);

        assertThat(follows.search(me, FollowRepository.folded("NICOLÒ"), 20)).extracting(Person::id)
                .contains(nicolo).doesNotContain(other);
        assertThat(follows.search(me, FollowRepository.folded("rossi_" + tag), 20)).extracting(Person::id)
                .containsExactly(nicolo);
        assertThat(follows.search(nicolo, FollowRepository.folded("rossi_" + tag), 20)).as("non trova sé stesso").isEmpty();
    }

    @Test
    @DisplayName("un account non attivo non si trova, non si apre e non si segue")
    void onlyActiveAccountsShow() {
        String name = "solo" + Long.toString(System.nanoTime(), 36);
        UUID first = ItUsers.insert(jdbc, "name-first");
        UUID viewer = ItUsers.insert(jdbc, "name-viewer");
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", name, first);
        assertThat(follows.search(viewer, name, 20)).extracting(Person::id).containsExactly(first);

        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", first);
        assertThat(follows.search(viewer, name, 20)).isEmpty();
        assertThat(follows.byCode(viewer, codeOf(first))).isEmpty();
        assertThat(follows.follow(viewer, first)).isEqualTo(Followed.NOT_THERE);
    }

    @Test
    @DisplayName("i nuovi follower si contano finché non si apre la pagina, e dopo solo chi arriva dopo")
    void theNewFollowersAreCountedUntilSeen() {
        UUID me = ItUsers.insert(jdbc, "new-me");
        UUID one = ItUsers.insert(jdbc, "new-one");
        UUID two = ItUsers.insert(jdbc, "new-two");
        UUID gone = ItUsers.insert(jdbc, "new-gone");
        follows.follow(one, me);
        follows.follow(gone, me);
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", gone);
        assertThat(follows.newFollowers(me)).as("mai aperta: tutti, tranne un account non attivo").isEqualTo(1);

        assertThat(follows.seeTheFollowers(me)).as("la prima volta non c'era una visita").isEmpty();
        assertThat(follows.newFollowers(me)).isZero();
        follows.follow(two, me);
        jdbc.update("UPDATE follows SET created_at = now() + interval '1 minute' WHERE user_id = ? AND followed_id = ?",
                two, me);
        assertThat(follows.newFollowers(me)).isEqualTo(1);
        assertThat(follows.seeTheFollowers(me)).as("la visita prima").isPresent();
    }

    @Test
    @DisplayName("si seguono al più cinquecento persone")
    void atMostFiveHundred() {
        UUID me = ItUsers.insert(jdbc, "cap-me");
        UUID last = ItUsers.insert(jdbc, "cap-last");
        for (int i = 0; i < FollowRepository.MOST_FOLLOWED; i++) {
            jdbc.update("INSERT INTO follows (user_id, followed_id) VALUES (?, ?)", me, ItUsers.insert(jdbc, "cap-many"));
        }

        assertThat(follows.follow(me, last)).isEqualTo(Followed.FULL);
    }

    @Test
    @DisplayName("ogni account ha il suo codice del link, diverso da tutti")
    void everyAccountHasItsCode() {
        UUID one = ItUsers.insert(jdbc, "code-one");
        UUID two = ItUsers.insert(jdbc, "code-two");
        assertThat(codeOf(one)).matches("[0-9a-f]{12}").isNotEqualTo(codeOf(two));
    }

    @Test
    @DisplayName("la foto profilo si vede da quando è cambiata, e solo di chi l'ha caricata")
    void theFaceSaysWhenItChanged() {
        UUID luca = ItUsers.insert(jdbc, "face-luca");
        UUID marco = ItUsers.insert(jdbc, "face-marco");
        UUID elena = ItUsers.insert(jdbc, "face-elena");
        jdbc.update("INSERT INTO user_photos (user_id, content_type, bytes, updated_at) VALUES (?, 'image/jpeg', ?, "
                + "TIMESTAMPTZ '2026-12-13 10:00:00+00')", marco, new byte[] {1, 2, 3});
        follows.follow(luca, marco);
        follows.follow(luca, elena);

        assertThat(follows.byCode(luca, codeOf(marco))).hasValueSatisfying(
                p -> assertThat(p.photoAt()).isEqualTo(1797156000L));
        assertThat(follows.byCode(luca, codeOf(elena))).hasValueSatisfying(p -> assertThat(p.photoAt()).isNull());
        assertThat(follows.following(luca, 0, 10)).extracting(Person::photoAt)
                .containsExactlyInAnyOrder(1797156000L, null);
    }
}
