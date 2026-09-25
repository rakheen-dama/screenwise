package za.co.screenwise.app.admin;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * The human review queue. The list refreshes itself as an htmx fragment; Allow and Block answer
 * with an empty body, which htmx swaps in for the row, so it disappears.
 */
@Controller
class QueueController {

    private final ReviewQueueService queue;

    QueueController(ReviewQueueService queue) {
        this.queue = queue;
    }

    @GetMapping("/admin/queue")
    String page(Model model) {
        model.addAttribute("rows", queue.open());
        return "admin/queue";
    }

    @GetMapping("/admin/queue/items")
    String items(Model model) {
        model.addAttribute("rows", queue.open());
        return "admin/queue :: items";
    }

    @PostMapping("/admin/queue/{itemId}/allow")
    ResponseEntity<String> allow(@PathVariable UUID itemId, Principal reviewer) {
        queue.resolve(itemId, ReviewVerdict.ALLOW, reviewer.getName());
        return ResponseEntity.ok("");
    }

    @PostMapping("/admin/queue/{itemId}/block")
    ResponseEntity<String> block(@PathVariable UUID itemId, Principal reviewer) {
        queue.resolve(itemId, ReviewVerdict.BLOCK, reviewer.getName());
        return ResponseEntity.ok("");
    }
}
