package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConsoleUserPropertiesTest {

    private static ConsoleUserProperties.User user(String name, String password, String... roles) {
        return new ConsoleUserProperties.User(name, password, List.of(roles));
    }

    @Test
    void acceptsUsersWithEncodedPasswordsAndKnownRoles() {
        var properties = new ConsoleUserProperties(List.of(
                user("reviewer", "{noop}reviewer", "reviewer"),
                user("editor", "{bcrypt}$2a$10$abc", "lexicon_editor", "approver")));

        assertThat(properties.users()).hasSize(2);
    }

    @Test
    void refusesDuplicateUsernames() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ConsoleUserProperties(
                        List.of(user("a", "{noop}x", "reviewer"), user("a", "{noop}y", "auditor"))))
                .withMessage("screenwise.console.users[1].username is a duplicate");
    }

    @Test
    void refusesAPasswordWithoutItsEncodingNamingTheUserNotThePassword() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> user("reviewer", "hunter2secret", "reviewer"))
                .withMessageContaining("reviewer")
                .withMessageNotContaining("hunter2secret");
        assertThatIllegalArgumentException().isThrownBy(() -> user("reviewer", "{}x", "reviewer"));
    }

    @Test
    void refusesUnknownOrMissingRolesAndBlankNames() {
        assertThatIllegalArgumentException().isThrownBy(() -> user("a", "{noop}x", "admin"));
        assertThatIllegalArgumentException().isThrownBy(() -> user("a", "{noop}x"));
        assertThatIllegalArgumentException().isThrownBy(() -> user(" ", "{noop}x", "reviewer"));
    }

    @Test
    void refusesTheNamesTheDataPathWritesAsActors() {
        // lexicon_version.created_by says "seed", "import" or "migration"; an operator with that name would
        // be indistinguishable from them in the version history.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> user("seed", "{noop}x", "approver"))
                .withMessageContaining("reserved");
        assertThatIllegalArgumentException().isThrownBy(() -> user("import", "{noop}x", "approver"));
        // Spring's user store matches names case-insensitively, and so does a reader of the audit log.
        assertThatIllegalArgumentException().isThrownBy(() -> user("Import", "{noop}x", "approver"));
        assertThatIllegalArgumentException().isThrownBy(() -> user("SEED", "{noop}x", "approver"));
        assertThatIllegalArgumentException().isThrownBy(() -> user("migration", "{noop}x", "approver"));
    }

    @Test
    void toStringHidesThePassword() {
        assertThat(user("a", "{noop}hunter2", "reviewer").toString()).doesNotContain("hunter2");
    }
}
