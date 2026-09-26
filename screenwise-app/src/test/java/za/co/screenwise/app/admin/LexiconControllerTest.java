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
    private final UsernamePasswordAuthenticationToken approver =
            UsernamePasswordAuthenticationToken.authenticated("approver", "n/a", List.of());

    @Test
    void theFormOffersEveryCategoryAndTheFourLexiconSeverities() throws Exception {
        mvc.perform(get("/admin/lexicon/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<label for=\"term\">Term</label>")))
                .andExpect(content().string(containsString("<option value=\"PROFANITY\">PROFANITY</option>")))
                .andExpect(content().string(containsString("<option value=\"RACE\">RACE</option>")))
                .andExpect(content().string(containsString("<option value=\"SEVERE\">SEVERE</option>")))
                .andExpect(content().string(not(containsString("<option value=\"NONE\">"))))
                .andExpect(content().string(containsString("Save as draft")))
                .andExpect(content().string(not(containsString("activate"))));
    }

    @Test
    void aValidTermIsAddedAsADraftForTheSignedInEditorAndRedirects() throws Exception {
        mvc.perform(post("/admin/lexicon")
                        .principal(editor)
                        .param("term", "zznewterm")
                        .param("category", "PROFANITY")
                        .param("targetGroup", "")
                        .param("severity", "HIGH")
                        .param("languages", "en"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/lexicon"))
                .andExpect(flash().attribute("added", new LexiconEditor.Added("LEX-en-0007")));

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
    void theListSaysTheNewEntryIsADraftAndShowsStatusesAndBlursSevereTerms() throws Exception {
        lexicon.addEntry(
                new LexiconEditor.Entry("LEX-zz-0002", "zzslurlongterm", "HATE_SPEECH", "SEVERE", "ACTIVE", null));
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE", null));
        lexicon.addEntry(new LexiconEditor.Entry("LEX-en-0007", "zznewterm", "PROFANITY", "HIGH", "DRAFT", "editor"));

        String page = mvc.perform(get("/admin/lexicon").flashAttr("added", new LexiconEditor.Added("LEX-en-0007")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(page)
                .contains("data-testid=\"lexicon-added\"")
                .contains("<span>LEX-en-0007</span> as a draft")
                .doesNotContain("is live")
                .contains("data-testid=\"lexicon-entry-LEX-zz-0002\"")
                .contains("<span data-testid=\"lexicon-term\" class=\"severe\">zzslurlongterm</span>")
                .contains("<span data-testid=\"lexicon-term\">zzbadword</span>")
                .contains("<td data-testid=\"lexicon-status\">DRAFT</td>");
    }

    @Test
    void withoutAnAddThereIsNoConfirmation() throws Exception {
        mvc.perform(get("/admin/lexicon"))
                .andExpect(content().string(not(containsString("data-testid=\"lexicon-added\""))));
    }

    @Test
    void theDraftsPageListsOnlyDraftsWithTheirCreatorAndTheTwoActions() throws Exception {
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0001", "zzbadword", "PROFANITY", "HIGH", "ACTIVE", null));
        lexicon.addEntry(
                new LexiconEditor.Entry("LEX-zz-0003", "zzslurdraft", "HATE_SPEECH", "SEVERE", "DRAFT", "editor"));
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0004", "zzseeddraft", "PROFANITY", "LOW", "DRAFT", null));

        String page = mvc.perform(get("/admin/lexicon/drafts"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(page)
                .contains("data-testid=\"draft-LEX-zz-0003\"")
                .contains("data-testid=\"draft-LEX-zz-0004\"")
                .doesNotContain("LEX-zz-0001")
                .contains("<span data-testid=\"lexicon-term\" class=\"severe\">zzslurdraft</span>")
                .contains("<td data-testid=\"draft-creator\">editor</td>")
                .contains("<td data-testid=\"draft-creator\">seed</td>")
                .contains("action=\"/admin/lexicon/drafts/LEX-zz-0003/activate\" method=\"post\"")
                .contains("action=\"/admin/lexicon/drafts/LEX-zz-0003/reject\" method=\"post\"")
                .contains(">Activate</button>")
                .contains(">Reject</button>")
                .doesNotContain("data-testid=\"drafts-empty\"");
        mvc.perform(get("/admin/lexicon/drafts").flashAttr("activated", new LexiconEditor.Activated("LEX-zz-0003", 12)))
                .andExpect(content().string(containsString("data-testid=\"draft-activated\"")))
                .andExpect(content().string(containsString("<span>12</span> is live")));
        mvc.perform(get("/admin/lexicon/drafts").flashAttr("rejected", "LEX-zz-0004"))
                .andExpect(content().string(containsString("data-testid=\"draft-rejected\"")))
                .andExpect(content().string(containsString("<span>LEX-zz-0004</span>")));
    }

    @Test
    void anEmptyDraftsPageSaysSo() throws Exception {
        mvc.perform(get("/admin/lexicon/drafts"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-testid=\"drafts-empty\"")));
    }

    @Test
    void activationIsDoneAsTheSignedInApproverAndRedirectsWithTheVersion() throws Exception {
        mvc.perform(post("/admin/lexicon/drafts/LEX-zz-0003/activate").principal(approver))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/lexicon/drafts"))
                .andExpect(flash().attribute("activated", new LexiconEditor.Activated("LEX-zz-0003", 12)));

        assertThat(lexicon.activations()).containsExactly("LEX-zz-0003 by approver");
    }

    @Test
    void rejectionIsDoneAsTheSignedInApproverAndRedirects() throws Exception {
        mvc.perform(post("/admin/lexicon/drafts/LEX-zz-0003/reject").principal(approver))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/lexicon/drafts"))
                .andExpect(flash().attribute("rejected", "LEX-zz-0003"));

        assertThat(lexicon.rejections()).containsExactly("LEX-zz-0003 by approver");
    }

    @Test
    void aRefusedActionRedisplaysTheDraftsWithTheReasonAnd409() throws Exception {
        lexicon.addEntry(new LexiconEditor.Entry("LEX-zz-0003", "zzdraft", "PROFANITY", "HIGH", "DRAFT", "approver"));
        lexicon.refuse(LexiconEditor.OWN_DRAFT);

        mvc.perform(post("/admin/lexicon/drafts/LEX-zz-0003/activate").principal(approver))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("data-testid=\"drafts-error\"")))
                .andExpect(content().string(containsString(LexiconEditor.OWN_DRAFT)))
                .andExpect(content().string(containsString("data-testid=\"draft-LEX-zz-0003\"")));
        mvc.perform(post("/admin/lexicon/drafts/LEX-zz-0003/reject").principal(approver))
                .andExpect(status().isConflict())
                .andExpect(content().string(containsString("data-testid=\"drafts-error\"")));

        assertThat(lexicon.activations()).isEmpty();
        assertThat(lexicon.rejections()).isEmpty();
    }
}
