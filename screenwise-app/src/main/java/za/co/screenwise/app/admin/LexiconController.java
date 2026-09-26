package za.co.screenwise.app.admin;

import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import za.co.screenwise.app.lexicon.LexiconEditor;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.TargetGroup;

/**
 * The lexicon list and the add form for lexicon editors, and the drafts page for approvers. Route
 * roles are {@code security.ConsoleAccess}'s; the creator rule is the store's.
 */
@Controller
class LexiconController {

    private static final List<String> CATEGORIES =
            Arrays.stream(Category.values()).map(Enum::name).toList();
    private static final List<String> TARGET_GROUPS =
            Arrays.stream(TargetGroup.values()).map(Enum::name).toList();
    private static final List<String> SEVERITIES =
            LexiconEditor.SEVERITIES.stream().map(Enum::name).toList();

    private final LexiconEditor editor;

    LexiconController(LexiconEditor editor) {
        this.editor = editor;
    }

    @GetMapping("/admin/lexicon")
    String list(Model model) {
        model.addAttribute("entries", editor.list());
        return "admin/lexicon";
    }

    @GetMapping("/admin/lexicon/new")
    String form(Model model) {
        return form(model, new LexiconEditor.Form(null, null, null, null, null), null);
    }

    @PostMapping("/admin/lexicon")
    String add(
            @ModelAttribute LexiconEditor.Form form,
            Principal editorUser,
            Model model,
            RedirectAttributes redirect,
            HttpServletResponse response) {
        try {
            LexiconEditor.Added added = editor.add(form, editorUser.getName());
            redirect.addFlashAttribute("added", added);
            return "redirect:/admin/lexicon";
        } catch (LexiconEditor.InvalidTerm e) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return form(model, form, e.getMessage());
        }
    }

    @GetMapping("/admin/lexicon/drafts")
    String drafts(Model model) {
        return drafts(model, null);
    }

    @PostMapping("/admin/lexicon/drafts/{id}/activate")
    String activate(
            @PathVariable String id,
            Principal approver,
            Model model,
            RedirectAttributes redirect,
            HttpServletResponse response) {
        try {
            redirect.addFlashAttribute("activated", editor.activate(id, approver.getName()));
            return "redirect:/admin/lexicon/drafts";
        } catch (LexiconEditor.Refused e) {
            response.setStatus(HttpStatus.CONFLICT.value());
            return drafts(model, e.getMessage());
        }
    }

    @PostMapping("/admin/lexicon/drafts/{id}/reject")
    String reject(
            @PathVariable String id,
            Principal approver,
            Model model,
            RedirectAttributes redirect,
            HttpServletResponse response) {
        try {
            editor.reject(id, approver.getName());
            redirect.addFlashAttribute("rejected", id);
            return "redirect:/admin/lexicon/drafts";
        } catch (LexiconEditor.Refused e) {
            response.setStatus(HttpStatus.CONFLICT.value());
            return drafts(model, e.getMessage());
        }
    }

    private String drafts(Model model, @Nullable String error) {
        model.addAttribute("drafts", editor.drafts());
        model.addAttribute("error", error);
        return "admin/lexicon-drafts";
    }

    private static String form(Model model, LexiconEditor.Form form, @Nullable String error) {
        model.addAttribute("form", form);
        model.addAttribute("error", error);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("targetGroups", TARGET_GROUPS);
        model.addAttribute("severities", SEVERITIES);
        return "admin/lexicon-new";
    }
}
