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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import za.co.screenwise.app.lexicon.LexiconEditor;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.taxonomy.TargetGroup;

/** The lexicon list and the add form, for lexicon editors. */
@Controller
class LexiconController {

    private static final List<String> CATEGORIES =
            Arrays.stream(Category.values()).map(Enum::name).toList();
    private static final List<String> TARGET_GROUPS =
            Arrays.stream(TargetGroup.values()).map(Enum::name).toList();
    // NONE is not a lexicon severity.
    private static final List<String> SEVERITIES = Arrays.stream(Severity.values())
            .filter(severity -> severity != Severity.NONE)
            .map(Enum::name)
            .toList();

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
            LexiconEditor.Added added = editor.addAndActivate(form, editorUser.getName());
            redirect.addFlashAttribute("added", added);
            return "redirect:/admin/lexicon";
        } catch (LexiconEditor.InvalidTerm e) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            return form(model, form, e.getMessage());
        }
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
