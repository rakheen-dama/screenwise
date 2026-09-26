package za.co.screenwise.app.security;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Admin console users with passwords from configuration. Empty by default, so nobody can sign in
 * until a profile or the environment configures someone. The {@code e2e} profile does; a developer
 * running prof-dev sets them through the environment (docs/runbook/prerequisites.md). OIDC login,
 * which docs/standards/security.md asks for, has no task yet.
 *
 * @param users the users; usernames unique
 */
@ConfigurationProperties("screenwise.console")
record ConsoleUserProperties(@DefaultValue List<User> users) {

    /** The console roles of docs/standards/security.md. */
    static final Set<String> ROLES = Set.of("reviewer", "lexicon_editor", "legal_editor", "approver", "auditor");

    // Names the data path writes as an actor (lexicon_version.created_by), so no operator can be
    // mistaken for the seed, the import command or a migration in the version history and the audit log.
    static final Set<String> RESERVED_USERNAMES = Set.of("seed", "import", "migration");

    ConsoleUserProperties {
        users = List.copyOf(users);
        Set<String> names = new HashSet<>();
        for (int i = 0; i < users.size(); i++) {
            if (!names.add(users.get(i).username())) {
                throw new IllegalArgumentException("screenwise.console.users[" + i + "].username is a duplicate");
            }
        }
    }

    /**
     * One console user.
     *
     * @param username the login name, recorded as the actor in the audit log
     * @param password in Spring Security's {@code {id}encoded} form: {@code {bcrypt}...} for real
     *     users; {@code {noop}...} only in the e2e profile
     * @param roles at least one of {@link #ROLES}
     */
    record User(String username, String password, List<String> roles) {

        User {
            Objects.requireNonNull(username, "username");
            Objects.requireNonNull(password, "password");
            roles = List.copyOf(roles);
            if (username.isBlank()) {
                throw new IllegalArgumentException("screenwise.console.users[].username must not be blank");
            }
            // Case-insensitively: Spring's user store matches names that way, and so does a reader.
            if (RESERVED_USERNAMES.contains(username.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("console username " + username + " is reserved for the data path");
            }
            // Messages name the user, never the password.
            if (!password.startsWith("{") || password.indexOf('}') < 2) {
                throw new IllegalArgumentException("screenwise.console.users[] password for " + username
                        + " must name its encoding, for example {bcrypt}");
            }
            if (roles.isEmpty()) {
                throw new IllegalArgumentException("console user " + username + " has no roles");
            }
            for (String role : roles) {
                if (!ROLES.contains(role)) {
                    throw new IllegalArgumentException("console user " + username + " has an unknown role");
                }
            }
        }

        @Override
        public String toString() {
            return "User[username=" + username + ", password=<hidden>, roles=" + roles + "]";
        }
    }
}
