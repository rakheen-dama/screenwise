package za.co.screenwise.app.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import za.co.screenwise.app.lexicon.LexiconEditor;
import za.co.screenwise.app.lexicon.LexiconEditorFixture;

class LexiconControllerTest {

    private final LexiconEditorFixture lexicon = new LexiconEditorFixture();
    private final MockMvc mvc = ConsoleMvc.of(new LexiconController(lexicon.editor()));
    private final UsernamePasswordAuthenticationToken editor =
            UsernamePasswordAuthenticationToken.authenticated("editor", "n/a", List.of());

    @Test
    void theFormOffersEveryCategoryAndTheFourLexiconSeverities() throws Exception {
        mvc.perform(get("/admin/lexicon/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<label for=\"term\">Term</label>")))
                .andExpect(content().string(containsString("<option value=\"PROFANITY\">PROFANITY</option>")))
                .andExpect(content().string(containsString("<option value=\"RACE\">RACE</option>")))
                .andExpect(content().string(containsString("<option value=\"SEVERE\">SEVERE</option>")))
                .andExpect(content().string(not(containsString("<option value=\"NONE\">"))))
                .andExpect(content().string(containsString("Save and activate")));
    }

    @Test
    void aValidTermIsAddedForTheSignedInEditorAndRedirectsWithTheVersion() throws Exception {
        mvc.perform(post("/admin/lexicon")
                        .principal(editor)
                        .param("term", "zznewterm")
                        .param("category", "PROFANITY")
                        .param("targetGroup", "")
                        .param("severity", "HIGH")
                        .param("languages", "en"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/lexicon"))
                .andExpect(flash().attribute("added", new LexiconEditor.Added("LEX-en-0007", 12)));

        assertThat(lexicon.addedCount()).isEqualTo(1);
        assertThat(lexicon.editors()).containsExactly("editor");
    }

    @Test
    void anInvalidTermRedisplaysTheFormWithTheRuleAnd400() throws Exception {
        mvc.perform(post("/admin/lexicon")
                        .principal(editor)
                        .param("term", "zznewterm")
                        .param("category", "PROFANITY")
                        .param("severity", "NONE")
                        .param("languages", "en"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Severity must be LOW, MEDIUM, HIGH or SEVERE.")))
                .andExpect(content().string(containsString("value=\"zznewterm\"")))
                .andExpect(content().string(containsString("<option value=\"PROFANITY\" selected=\"selected\">")));

        assertThat(lexicon.addedCount()).isZero();
    }

    @Test
    void theListShowsTheVersionAfterAnAddAndBlursSevereTerms() throws Exception {
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0002", "zzslurlongterm", "HATE_SPEECH", "SEVERE", "ACTIVE"));
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE"));

        String page = mvc.perform(get("/admin/lexicon").flashAttr("added", new LexiconEditor.Added("LEX-en-0007", 12)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(page)
                .contains("data-testid=\"lexicon-added\"")
                .contains("<span>12</span> is live")
                .contains("data-testid=\"lexicon-entry-LEX-zz-0002\"")
                .contains("<span data-testid=\"lexicon-term\" class=\"severe\">zzslurlongterm</span>")
                .contains("<span data-testid=\"lexicon-term\">zzbadword</span>");
        // The e2e spec finds the confirmation by this text, so it must appear exactly once.
        assertThat(page.split("Lexicon version", -1)).hasSize(2);
    }

    @Test
    void withoutAnAddThereIsNoConfirmation() throws Exception {
        mvc.perform(get("/admin/lexicon")).andExpect(content().string(not(containsString("Lexicon version"))));
    }
}
