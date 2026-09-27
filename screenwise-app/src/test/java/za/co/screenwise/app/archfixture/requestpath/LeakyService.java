package za.co.screenwise.app.archfixture.requestpath;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Holds a JDBC client, so anything that calls it waits on the database. */
public final class LeakyService {

    private final JdbcClient jdbc;

    public LeakyService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int count() {
        return jdbc.sql("select 1").query(Integer.class).single();
    }
}
