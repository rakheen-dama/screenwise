package za.co.screenwise.app.security;

import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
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
 * Who may call what on the client API, the actuator and the API document: one first-match table on
 * method and path, denying anything it does not name. A plain class, so the rules are unit-tested by
 * calling it, as {@link ConsoleAccess} is. Scopes are OAuth2 scopes on the caller's token (ADR 0010).
 *
 * <p>The actuator rule covers every {@code /actuator} path whatever is exposed, so exposing another
 * endpoint later cannot open it; only the two probes are open, for the orchestrator.
 */
final class ApiAccess implements AuthorizationManager<RequestAuthorizationContext> {

    static final String SCREEN = "screenwise.screen";
    static final String READ = "screenwise.read";
    static final String APPEAL = "screenwise.appeal";
    static final String OPS = "screenwise.ops";

    /** What a route requires. */
    sealed interface Requirement {
        record Anyone() implements Requirement {}

        record Scope(String name) implements Requirement {}

        /** Any caller with a valid token, whatever its scopes. */
        record Authenticated() implements Requirement {}

        record Nobody() implements Requirement {}
    }

    /** A rule for one method, or for every method when {@code method} is null. */
    private record Rule(@Nullable HttpMethod method, PathPattern pattern, Requirement requirement) {}

    private static final AuthenticationTrustResolver TRUST = new AuthenticationTrustResolverImpl();

    private static final PathPatternParser PARSER = PathPatternParser.defaultInstance;

    // First match wins. PathPattern decodes each segment before matching, as Spring MVC does when it
    // routes, so an encoded path is judged as the route it will actually reach.
    private static final List<Rule> RULES = List.of(
            rule(HttpMethod.POST, "/v1/screen", scope(SCREEN)),
            rule(HttpMethod.POST, "/v1/decisions/{id}/deep-review", scope(SCREEN)),
            rule(HttpMethod.POST, "/v1/decisions/{id}/appeal", scope(APPEAL)),
            rule(HttpMethod.GET, "/v1/decisions/{id}", scope(READ)),
            rule(HttpMethod.GET, "/v1/taxonomy", scope(READ)),
            // Another method on a client-API path: a caller with a token reaches Spring MVC, which
            // answers 405 with Allow, instead of a 403 that would blame the token's scopes.
            rule(null, "/v1/screen", new Requirement.Authenticated()),
            rule(null, "/v1/decisions/{id}/deep-review", new Requirement.Authenticated()),
            rule(null, "/v1/decisions/{id}/appeal", new Requirement.Authenticated()),
            rule(null, "/v1/decisions/{id}", new Requirement.Authenticated()),
            rule(null, "/v1/taxonomy", new Requirement.Authenticated()),
            rule(HttpMethod.GET, "/actuator/health/liveness", new Requirement.Anyone()),
            rule(HttpMethod.GET, "/actuator/health/readiness", new Requirement.Anyone()),
            rule(null, "/actuator/**", scope(OPS)),
            rule(HttpMethod.GET, "/v3/api-docs", new Requirement.Anyone()),
            rule(HttpMethod.GET, "/v3/api-docs/**", new Requirement.Anyone()),
            rule(HttpMethod.GET, "/v3/api-docs.yaml", new Requirement.Anyone()),
            rule(null, "/**", new Requirement.Nobody()));

    private static Rule rule(@Nullable HttpMethod method, String pattern, Requirement requirement) {
        return new Rule(method, PARSER.parse(pattern), requirement);
    }

    private static Requirement scope(String name) {
        return new Requirement.Scope(name);
    }

    /**
     * The requirement for a method and a path relative to the context root. HEAD is judged as GET:
     * Spring MVC serves it through the GET handler, so it must need what GET needs.
     */
    static Requirement requirement(String method, String path) {
        PathContainer container = PathContainer.parsePath(path);
        String judged = HttpMethod.HEAD.matches(method) ? HttpMethod.GET.name() : method;
        for (Rule rule : RULES) {
            boolean methodMatches = rule.method() == null || rule.method().matches(judged);
            if (methodMatches && rule.pattern().matches(container)) {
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
        return new AuthorizationDecision(allows(requirement(request.getMethod(), path), authentication.get()));
    }

    private static boolean allows(Requirement requirement, @Nullable Authentication authentication) {
        return switch (requirement) {
            case Requirement.Anyone anyone -> true;
            case Requirement.Nobody nobody -> false;
            case Requirement.Authenticated authenticated -> TRUST.isAuthenticated(authentication);
            case Requirement.Scope scope -> hasScope(authentication, scope.name());
        };
    }

    private static boolean hasScope(@Nullable Authentication authentication, String scope) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        String authority = "SCOPE_" + scope;
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
