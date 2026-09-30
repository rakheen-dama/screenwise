package za.co.screenwise.app.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class QueueControllerTest {

    private static final UUID ITEM = UUID.fromString("0199a7c2-0000-7000-8000-000000000001");
    private static final UUID DECISION = UUID.fromString("0199a7c2-0000-7000-8000-0000000000d1");
    private static final UUID PENDING = UUID.fromString("0199a7c2-0000-7000-8000-0000000000d2");
    private static final Instant AT = Instant.parse("2026-09-25T10:15:30Z");

    private final FakeReviewQueueStore store = new FakeReviewQueueStore();
    private final MockMvc mvc = ConsoleMvc.of(new QueueController(new ReviewQueueService(store)));
    private final UsernamePasswordAuthenticationToken reviewer =
            UsernamePasswordAuthenticationToken.authenticated("reviewer", "n/a", java.util.List.of());

    @Test
    void thePageListsOpenItemsWithTheirActionsAndBlursSevereText() throws Exception {
        store.rows.add(
                new QueueRow(ITEM, DECISION, "client-a", "DEEP_REVIEW_ESCALATED", AT, "zzslur club", null, true));
        store.rows.add(
                new QueueRow(UUID.randomUUID(), PENDING, "client-b", "DEEP_REVIEW_ESCALATED", AT, null, null, false));

        mvc.perform(get("/admin/queue"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-testid=\"queue-item-" + DECISION + "\"")))
                .andExpect(content().string(containsString("hx-post=\"/admin/queue/" + ITEM + "/allow\"")))
                .andExpect(content().string(containsString("hx-post=\"/admin/queue/" + ITEM + "/block\"")))
                .andExpect(content().string(containsString("class=\"severe\"")))
                .andExpect(content().string(containsString("not stored yet")))
                .andExpect(content().string(containsString("2026-09-25 10:15:30")))
                .andExpect(content().string(containsString("content=\"test-csrf-token\"")))
                .andExpect(content().string(containsString("hx-trigger=\"every 5s\"")));
        assertThat(store.lastLimit).isEqualTo(ReviewQueueService.PAGE);
    }

    @Test
    void theFragmentHasOnlyTheRows() throws Exception {
        store.rows.add(
                new QueueRow(ITEM, DECISION, "client-a", "DEEP_REVIEW_ESCALATED", AT, "qwxv plonk", null, false));

        mvc.perform(get("/admin/queue/items"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("queue-item-" + DECISION)))
                .andExpect(content().string(not(containsString("<html"))))
                .andExpect(content().string(not(containsString("class=\"severe\""))))
                .andExpect(content().string(not(containsString("data-testid=\"appeal-reason\""))));
    }

    @Test
    void anAppealShowsItsReasonCodeAndTheUsersReasonAlwaysBlurred() throws Exception {
        store.rows.add(
                new QueueRow(ITEM, DECISION, "client-a", "APPEAL", AT, "qwxv plonk", "Named after a river.", false));

        mvc.perform(get("/admin/queue/items"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span data-testid=\"queue-reason\">APPEAL</span>")))
                .andExpect(content()
                        .string(containsString(
                                "<p class=\"severe\" data-testid=\"appeal-reason\">Named after a river.</p>")))
                .andExpect(content().string(containsString("<span data-testid=\"queue-text\">qwxv plonk</span>")));
    }

    @Test
    void anEmptyQueueSaysSo() throws Exception {
        mvc.perform(get("/admin/queue/items")).andExpect(content().string(containsString("The queue is empty.")));
    }

    @Test
    void allowAndBlockRecordTheSignedInReviewerAndAnswerEmpty() throws Exception {
        mvc.perform(post("/admin/queue/{id}/allow", ITEM).principal(reviewer))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
        mvc.perform(post("/admin/queue/{id}/block", ITEM).principal(reviewer)).andExpect(status().isOk());

        assertThat(store.resolved)
                .containsExactly(
                        new FakeReviewQueueStore.Resolved(ITEM, ReviewVerdict.ALLOW, "reviewer"),
                        new FakeReviewQueueStore.Resolved(ITEM, ReviewVerdict.BLOCK, "reviewer"));
    }

    @Test
    void anItemNoLongerOpenIs404AndAnUnstoredDecisionIs409() throws Exception {
        store.next = ReviewQueueStore.Resolution.NOT_OPEN;
        mvc.perform(post("/admin/queue/{id}/allow", ITEM).principal(reviewer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No open queue item with that id."));

        store.next = ReviewQueueStore.Resolution.DECISION_NOT_STORED;
        mvc.perform(post("/admin/queue/{id}/block", ITEM).principal(reviewer)).andExpect(status().isConflict());
    }

    @Test
    void rowsPrintWithoutTheirText() {
        assertThat(new QueueRow(ITEM, DECISION, "client-a", "R", AT, "zzbadword", "zzslur", false).toString())
                .doesNotContain("zzbadword")
                .doesNotContain("zzslur");
    }
}
