package za.co.screenwise.app.admin;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;

class ConsoleControllerTest {

    private final MockMvc mvc = ConsoleMvc.of(new ConsoleController());

    @Test
    void theLoginPageHasTheLabelsAndButtonTheSpecsUse() throws Exception {
        mvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<label for=\"username\">Username</label>")))
                .andExpect(content().string(containsString("<label for=\"password\">Password</label>")))
                .andExpect(content().string(containsString(">Sign in</button>")))
                .andExpect(content().string(not(containsString("Sign-in failed"))));
        mvc.perform(get("/admin/login").param("error", ""))
                .andExpect(content().string(containsString("Sign-in failed")));
    }

    @Test
    void homeLinksOnlyWhatTheUsersRolesOpen() throws Exception {
        var reviewer = UsernamePasswordAuthenticationToken.authenticated(
                "reviewer", "n/a", AuthorityUtils.createAuthorityList("ROLE_reviewer"));
        var editor = UsernamePasswordAuthenticationToken.authenticated(
                "editor", "n/a", AuthorityUtils.createAuthorityList("ROLE_lexicon_editor"));
        var approver = UsernamePasswordAuthenticationToken.authenticated(
                "approver", "n/a", AuthorityUtils.createAuthorityList("ROLE_approver"));

        mvc.perform(get("/admin").principal(reviewer))
                .andExpect(content().string(containsString("data-testid=\"link-queue\"")))
                .andExpect(content().string(not(containsString("data-testid=\"link-lexicon\""))));
        mvc.perform(get("/admin/").principal(editor))
                .andExpect(content().string(containsString("data-testid=\"link-lexicon\"")))
                .andExpect(content().string(not(containsString("data-testid=\"link-queue\""))))
                .andExpect(content().string(not(containsString("data-testid=\"link-drafts\""))))
                .andExpect(content().string(containsString(">editor</span>")));
        mvc.perform(get("/admin").principal(approver))
                .andExpect(content().string(containsString("data-testid=\"link-drafts\"")))
                .andExpect(content().string(not(containsString("data-testid=\"link-lexicon\""))));
    }
}
