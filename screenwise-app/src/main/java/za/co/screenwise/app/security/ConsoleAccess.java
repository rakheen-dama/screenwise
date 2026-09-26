package za.co.screenwise.app.security;

import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.http.server.PathContainer;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Who may open which route outside the client API: one first-match table, denying anything it
 * does not name. A plain class, so the rules are unit-tested by calling it; the filter chain around it (the
 * redirect to login, the 403, CSRF) is proven by Playwright against prof-test (ADR 0007).
 *
 * <p>An anonymous caller denied here is sent to the login page by Spring Security; a signed-in
 * caller denied here gets 403.
 */
final class ConsoleAccess implements AuthorizationManager<RequestAuthorizationContext> {

    /** What a route requires. */
    sealed interface Requirement {
        record Anyone() implements Requirement {}

        record SignedIn() implements Requirement {}

        record Role(String name) implements Requirement {}

        record Nobody() implements Requirement {}
    }

    private record Rule(PathPattern pattern, Requirement requirement) {}

    private static final PathPatternParser PARSER = PathPatternParser.defaultInstance;

    // First match wins. PathPattern decodes each segment before matching, as Spring MVC does when it
    // routes, so an encoded variant of a path is judged as the page it will actually reach.
    private static final List<Rule> RULES = List.of(
            rule("/admin/login", new Requirement.Anyone()),
            rule("/admin/assets/**", new Requirement.Anyone()),
            rule("/vendor/htmx/**", new Requirement.Anyone()),
            rule("/admin", new Requirement.SignedIn()),
            rule("/admin/", new Requirement.SignedIn()),
            rule("/admin/logout", new Requirement.SignedIn()),
            rule("/admin/queue/**", new Requirement.Role("reviewer")),
            // Two-person rule (docs/standards/security.md): activation is the approver's page, and
            // it must come before the editor's rule for the rest of the lexicon.
            rule("/admin/lexicon/drafts/**", new Requirement.Role("approver")),
            rule("/admin/lexicon/**", new Requirement.Role("lexicon_editor")),
            rule("/**", new Requirement.Nobody()));

    private final AuthenticationTrustResolver trust = new AuthenticationTrustResolverImpl();

    private static Rule rule(String pattern, Requirement requirement) {
        return new Rule(PARSER.parse(pattern), requirement);
    }

    /** The requirement for a path relative to the context root. */
    static Requirement requirement(String path) {
        PathContainer container = PathContainer.parsePath(path);
        for (Rule rule : RULES) {
            if (rule.pattern().matches(container)) {
                return rule.requirement();
            }
        }
        return new Requirement.Nobody();
    }

    @Override
    public AuthorizationResult authorize(
            Supplier<? extends @Nullable Authentication> authentication, RequestAuthorizationContext context) {
        var request = context.getRequest();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return new AuthorizationDecision(allows(requirement(path), authentication.get()));
    }

    private boolean allows(Requirement requirement, @Nullable Authentication authentication) {
        return switch (requirement) {
            case Requirement.Anyone anyone -> true;
            case Requirement.Nobody nobody -> false;
            case Requirement.SignedIn signedIn -> trust.isAuthenticated(authentication);
            case Requirement.Role role -> trust.isAuthenticated(authentication) && hasRole(authentication, role.name());
        };
    }

    private static boolean hasRole(@Nullable Authentication authentication, String role) {
        if (authentication == null) {
            return false;
        }
        String authority = "ROLE_" + role;
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
