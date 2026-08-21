-- The table behind "mantieni l'accesso".
--
-- Asked for, with a condition: "attiva 'mantieni l'accesso' ma solo dopo aver verificato che non crei
-- problemi". The check-in-place matters more than the feature, so the shape here is the cautious one.
--
-- Spring offers two remember-me schemes and this is deliberately the second.
--
-- The hash-based one needs no table: the cookie carries the username, an expiry and an MD5 of both
-- with a server secret. It is also a bearer credential valid until it expires, with no way to revoke
-- it - somebody who takes the cookie is signed in as that athlete until the clock runs out, and the
-- only cure is changing every password. On an application holding weight, injuries and heart rates,
-- no.
--
-- The persistent scheme stores a series and a token per remembered device. The token is rotated on
-- every use, so a stolen cookie is a cookie that stops working the moment either party uses it again -
-- and the mismatch is DETECTABLE: Spring sees a valid series with a stale token, concludes theft, and
-- invalidates the whole series, signing out both. Revocation is a DELETE.
--
-- The column names and types are Spring's own JdbcTokenRepositoryImpl contract, not ours to choose:
-- CREATE_TABLE_SQL in that class is exactly this shape. Deviating means writing a repository too.
--
-- On the Postgres side series is the primary key, which is what makes rotation an UPDATE rather than
-- a delete and an insert, and username is indexed because signing somebody out of every device is a
-- delete by username - the operation behind "log out everywhere" and behind a password change.

CREATE TABLE persistent_logins (
    username  VARCHAR(320) NOT NULL,
    series    VARCHAR(64) PRIMARY KEY,
    token     VARCHAR(64) NOT NULL,
    last_used TIMESTAMP NOT NULL
);

CREATE INDEX idx_persistent_logins_username ON persistent_logins (username);
