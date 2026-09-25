package za.co.screenwise.app.platform;

import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Appends to {@code audit_log}. Call it inside the transaction that makes the change, so the change
 * and its audit row commit or roll back together: {@link JdbcClient} joins the caller's transaction.
 */
@Component
public class AuditLog {

    private static final String INSERT = """
            insert into audit_log (actor, action, entity, after)
            values (:actor, :action, :entity, cast(:after as jsonb))
            """;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    AuditLog(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Records one action.
     *
     * @param actor who did it: a console username
     * @param action what, as {@code <area>.<verb>}, for example {@code lexicon.activate}
     * @param entity what it was done to, as {@code <table>:<id>}
     * @param after the state after the action: ids and codes, never screened text; {@code lexicon.*}
     *     actions may carry the lexicon entry itself, since the audit log is the lexicon's history
     */
    public void record(String actor, String action, String entity, Map<String, ? extends @Nullable Object> after) {
        Objects.requireNonNull(actor, "actor");
        jdbc.sql(INSERT)
                .param("actor", actor)
                .param("action", action)
                .param("entity", entity)
                .param("after", json.writeValueAsString(after))
                .update();
    }
}
