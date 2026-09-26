package za.co.screenwise.app.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Stores the caller's {@link ClientId}, the principal name the token converter took from the
 * client-id claim, as the request attribute controllers read. Spring Security has already refused
 * unauthenticated calls; if one gets here anyway, it is 401 (fail closed), never a request without a
 * tenant.
 */
final class ClientIdFilter extends OncePerRequestFilter {

    private final AuthenticationTrustResolver trust = new AuthenticationTrustResolverImpl();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!trust.isAuthenticated(authentication)
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            ApiProblems.ENTRY_POINT.commence(
                    request, response, new InsufficientAuthenticationException("no authenticated client"));
            return;
        }
        request.setAttribute(ClientId.ATTRIBUTE, new ClientId(authentication.getName()));
        chain.doFilter(request, response);
    }
}
