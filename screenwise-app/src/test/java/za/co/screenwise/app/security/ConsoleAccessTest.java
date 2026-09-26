package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

class ConsoleAccessTest {

    private static final Authentication ANONYMOUS = new AnonymousAuthenticationToken(
            "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    private static final Authentication REVIEWER = user("reviewer", "ROLE_reviewer");
    private static final Authentication EDITOR = user("editor", "ROLE_lexicon_editor");
    private static final Authentication APPROVER = user("approver", "ROLE_approver");

    private final ConsoleAccess access = new ConsoleAccess();

    private static Authentication user(String name, String... roles) {
        return UsernamePasswordAuthenticationToken.authenticated(
                name, "n/a", AuthorityUtils.createAuthorityList(roles));
    }

    private boolean allowed(String path, @Nullable Authentication who) {
        return allowed("GET", path, who);
    }

    private boolean allowed(String method, String path, @Nullable Authentication who) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        return access.authorize(() -> who, new RequestAuthorizationContext(request))
                .isGranted();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"/admin", "/admin/", "/admin/queue", "/admin/queue/items", "/admin/lexicon", "/admin/lexicon/new"
            })
    void anonymousIsDeniedEveryConsolePageSoSpringSendsThemToLogin(String path) {
        assertThat(allowed(path, ANONYMOUS)).isFalse();
        assertThat(allowed(path, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/admin/login",
                "/admin/assets/console.css",
                "/admin/assets/console.js",
                "/vendor/htmx/2.0.11/htmx.min.js"
            })
    void theLoginPageAndAssetsAreOpen(String path) {
        assertThat(allowed(path, ANONYMOUS)).isTrue();
    }

    @Test
    void aReviewerWorksTheQueueButCannotOpenTheLexicon() {
        assertThat(allowed("/admin", REVIEWER)).isTrue();
        assertThat(allowed("/admin/queue", REVIEWER)).isTrue();
        assertThat(allowed("/admin/queue/0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12/allow", REVIEWER))
                .isTrue();
        assertThat(allowed("/admin/lexicon", REVIEWER)).isFalse();
        assertThat(allowed("/admin/lexicon/new", REVIEWER)).isFalse();
        // The add itself, not just its form.
        assertThat(allowed("POST", "/admin/lexicon", REVIEWER)).isFalse();
    }

    @Test
    void anEditorWorksTheLexiconButNotTheQueueOrTheDrafts() {
        assertThat(allowed("/admin/lexicon/new", EDITOR)).isTrue();
        assertThat(allowed("/admin/lexicon", EDITOR)).isTrue();
        assertThat(allowed("/admin/queue", EDITOR)).isFalse();
        // Two-person rule: an editor cannot reach the activation page or its actions.
        assertThat(allowed("/admin/lexicon/drafts", EDITOR)).isFalse();
        assertThat(allowed("POST", "/admin/lexicon/drafts/LEX-en-0001/activate", EDITOR))
                .isFalse();
        assertThat(allowed("POST", "/admin/lexicon/drafts/LEX-en-0001/reject", EDITOR))
                .isFalse();
    }

    @Test
    void anApproverWorksTheDraftsAndNothingElseOfTheLexicon() {
        assertThat(allowed("/admin/lexicon/drafts", APPROVER)).isTrue();
        assertThat(allowed("POST", "/admin/lexicon/drafts/LEX-en-0001/activate", APPROVER))
                .isTrue();
        assertThat(allowed("POST", "/admin/lexicon/drafts/LEX-en-0001/reject", APPROVER))
                .isTrue();
        assertThat(allowed("/admin/lexicon", APPROVER)).isFalse();
        assertThat(allowed("/admin/lexicon/new", APPROVER)).isFalse();
        assertThat(allowed("POST", "/admin/lexicon", APPROVER)).isFalse();
        assertThat(allowed("/admin/queue", APPROVER)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/admin/users",
                "/admin/queuex",
                "/admin/lexicon-export",
                "/other",
                "/",
                "/admin/console.css",
                "/vendor/README.md"
            })
    void routesTheTableDoesNotNameAreDeniedEvenToEveryRole(String path) {
        Authentication everyone = user(
                "root", "ROLE_reviewer", "ROLE_lexicon_editor", "ROLE_legal_editor", "ROLE_approver", "ROLE_auditor");

        assertThat(allowed(path, everyone)).isFalse();
    }

    @Test
    void signingOutNeedsASignedInUserOfAnyRole() {
        assertThat(allowed("POST", "/admin/logout", REVIEWER)).isTrue();
        assertThat(allowed("POST", "/admin/logout", EDITOR)).isTrue();
        assertThat(allowed("POST", "/admin/logout", ANONYMOUS)).isFalse();
    }

    @Test
    void anEncodedPathIsJudgedAsThePageItReaches() {
        // MVC routes /admin/%71ueue to the queue, so the queue's rule must apply to it.
        assertThat(allowed("/admin/%71ueue", REVIEWER)).isTrue();
        assertThat(allowed("/admin/%71ueue", EDITOR)).isFalse();
        assertThat(allowed("/admin/lexicon/%6Eew", REVIEWER)).isFalse();
        assertThat(allowed("/admin/lexicon/%64rafts", EDITOR)).isFalse();
        assertThat(allowed("/admin/lexicon/%64rafts", APPROVER)).isTrue();
    }

    @Test
    void anAuthenticationThatIsNotAuthenticatedIsTreatedAsAnonymous() {
        Authentication unauthenticated = UsernamePasswordAuthenticationToken.unauthenticated("reviewer", "guess");

        assertThat(allowed("/admin/queue", unauthenticated)).isFalse();
    }

    @Test
    void requirementsAreNamedPerRoute() {
        assertThat(ConsoleAccess.requirement("/admin/queue/items"))
                .isEqualTo(new ConsoleAccess.Requirement.Role("reviewer"));
        assertThat(ConsoleAccess.requirement("/admin/lexicon"))
                .isEqualTo(new ConsoleAccess.Requirement.Role("lexicon_editor"));
        assertThat(ConsoleAccess.requirement("/admin/lexicon/drafts/LEX-en-0001/activate"))
                .isEqualTo(new ConsoleAccess.Requirement.Role("approver"));
        assertThat(List.of(ConsoleAccess.requirement("/nowhere")))
                .containsExactly(new ConsoleAccess.Requirement.Nobody());
    }
}
