package za.co.screenwise.app.platform;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

class AuditLogTest {

    @Test
    void recordsActorActionEntityAndTheStateAfterAsJson() {
        JdbcClient jdbc = mock(JdbcClient.class);
        JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);

        new AuditLog(jdbc, JsonMapper.builder().build())
                .record("editor", "lexicon.activate", "lexicon_entry:LEX-en-1", Map.of("status", "ACTIVE"));

        verify(statement).param("actor", "editor");
        verify(statement).param("action", "lexicon.activate");
        verify(statement).param("entity", "lexicon_entry:LEX-en-1");
        verify(statement).param("after", "{\"status\":\"ACTIVE\"}");
        verify(statement).update();
    }
}
