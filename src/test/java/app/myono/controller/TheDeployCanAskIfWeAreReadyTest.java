package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * S-004: il deploy chiede «sei pronto?», e la risposta dice la verità e non dice altro.
 *
 * <p>Senza questo percorso Railway considerava buono un deploy appena il contenitore partiva, anche
 * se Spring non si avviava: il 23/09 il cerchio fra i bean ha tenuto il sito giù finché non è
 * arrivata la correzione. Eseguito sul controller vero, con un database finto che risponde o no.
 */
class TheDeployCanAskIfWeAreReadyTest {

    /** Un database che risponde 1 a un SELECT, contando le domande. */
    private static DataSource answering(boolean up) throws SQLException {
        DataSource data = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        if (!up) {
            when(data.getConnection()).thenThrow(new SQLException("password authentication failed"));
            return data;
        }
        when(data.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(connection.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true, false);
        when(rows.getInt(1)).thenReturn(1);
        when(rows.getObject(1, Integer.class)).thenReturn(1);
        when(rows.getMetaData()).thenReturn(mock(java.sql.ResultSetMetaData.class));
        when(rows.getMetaData().getColumnCount()).thenReturn(1);
        return data;
    }

    private static Clock at(long seconds) {
        return Clock.fixed(Instant.ofEpochSecond(1_790_000_000L + seconds), ZoneOffset.UTC);
    }

    @Test
    @DisplayName("database su: 200 «ok»")
    void readyWhenTheDatabaseAnswers() throws SQLException {
        ResponseEntity<String> answer = new ReadinessController(answering(true), at(0)).ready();
        assertThat(answer.getStatusCode().value()).isEqualTo(200);
        assertThat(answer.getBody()).isEqualTo("ok");
    }

    @Test
    @DisplayName("database giù: 503 «unavailable», e il motivo non arriva alla pagina")
    void notReadyAndSilentAboutWhy() throws SQLException {
        ResponseEntity<String> answer = new ReadinessController(answering(false), at(0)).ready();
        assertThat(answer.getStatusCode().value()).isEqualTo(503);
        assertThat(answer.getBody()).isEqualTo("unavailable").doesNotContain("password");
    }

    @Test
    @DisplayName("chiamato in un ciclo, arriva al database al più una volta al secondo")
    void aLoopDoesNotReachTheDatabase() throws SQLException {
        DataSource data = answering(true);
        ReadinessController first = new ReadinessController(data, at(0));
        for (int i = 0; i < 50; i++) {
            first.ready();
        }
        verify(data, times(1)).getConnection();
    }
}
