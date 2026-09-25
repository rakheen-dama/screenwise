package za.co.screenwise.app.security;

import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what, deny by default (docs/standards/security.md). Two chains:
 *
 * <ol>
 *   <li>Client API, probes and the OpenAPI document: Spring Security steps aside (no session, no
 *       CSRF: there are no cookies to forge). {@link BearerTokenFilter} authenticates {@code /v1/*};
 *       it is a plain servlet filter at the lowest precedence, so it runs after Spring Security's
 *       chain has added its headers.
 *   <li>Everything else, the admin console included: form login, CSRF on every state-changing
 *       request, and {@link ConsoleAccess} as the complete route table (unknown paths denied).
 *       Error dispatches are let through so a 403 or 404 page can render.
 * </ol>
 *
 * <p>Console users come from configuration, with bcrypt, argon2, pbkdf2 or scrypt hashes; {@code
 * {noop}} is accepted only in the {@code e2e} profile. docs/standards/security.md asks for OIDC
 * console login; that has no task yet (T-013 follow-up).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    static final String CONSOLE_CSP = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self';"
            + " object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    @Bean
    FilterRegistrationBean<BearerTokenFilter> bearerTokenFilter(ApiClientProperties properties) {
        FilterRegistrationBean<BearerTokenFilter> registration =
                new FilterRegistrationBean<>(new BearerTokenFilter(properties));
        registration.addUrlPatterns("/v1/*");
        return registration;
    }

    // SKELETON: completed by T-036 (resource server with JWTs; actuator exposure locked down)
    @Bean
    @Order(1)
    SecurityFilterChain api(HttpSecurity http) {
        // /v3/api-docs.yaml is springdoc's YAML form of the same document.
        return http.securityMatcher("/v1/**", "/actuator/**", "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml")
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain console(HttpSecurity http) {
        return http.authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .anyRequest()
                        .access(new ConsoleAccess()))
                // A second layer under Thymeleaf's escaping: the console shows end users' text to
                // operators. Scripts and styles are files of our own; nothing inline, no framing.
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONSOLE_CSP)))
                .formLogin(login -> login.loginPage("/admin/login").defaultSuccessUrl("/admin", true))
                .logout(logout -> logout.logoutUrl("/admin/logout").logoutSuccessUrl("/admin/login?logout"))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService consoleUsers(ConsoleUserProperties properties, Environment environment) {
        return new InMemoryUserDetailsManager(users(properties, environment));
    }

    /** Slow, salted hashes only; the delegating encoder would also accept MD5 and SHA-1. */
    static final List<String> STRONG_ENCODINGS = List.of(
            "{bcrypt}", "{argon2@SpringSecurity_v5_8}", "{pbkdf2@SpringSecurity_v5_8}", "{scrypt@SpringSecurity_v5_8}");

    static List<UserDetails> users(ConsoleUserProperties properties, Environment environment) {
        boolean e2e = environment.matchesProfiles("e2e");
        return properties.users().stream()
                .map(user -> {
                    boolean strong = STRONG_ENCODINGS.stream().anyMatch(user.password()::startsWith);
                    boolean testOnly = e2e && user.password().startsWith("{noop}");
                    if (!strong && !testOnly) {
                        throw new IllegalStateException("console user " + user.username()
                                + " needs a password hashed with bcrypt, argon2, pbkdf2 or scrypt"
                                + " ({noop} only in the e2e profile)");
                    }
                    return User.withUsername(user.username())
                            .password(user.password())
                            .roles(user.roles().toArray(String[]::new))
                            .build();
                })
                .toList();
    }
}
