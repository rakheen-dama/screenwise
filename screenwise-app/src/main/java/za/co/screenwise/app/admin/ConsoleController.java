package za.co.screenwise.app.admin;

import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** The console's login page and home page. Sign-in and sign-out themselves are Spring Security's. */
@Controller
class ConsoleController {

    @GetMapping("/admin/login")
    String login() {
        return "admin/login";
    }

    @GetMapping({"/admin", "/admin/"})
    String home(Authentication authentication, Model model) {
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        model.addAttribute("username", authentication.getName());
        model.addAttribute("reviewer", authorities.contains("ROLE_reviewer"));
        model.addAttribute("editor", authorities.contains("ROLE_lexicon_editor"));
        model.addAttribute("approver", authorities.contains("ROLE_approver"));
        return "admin/home";
    }
}
