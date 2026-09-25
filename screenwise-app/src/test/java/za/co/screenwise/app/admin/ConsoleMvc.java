package za.co.screenwise.app.admin;

import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import za.co.screenwise.app.platform.StandaloneMvc;

/**
 * MockMvc around console controllers that renders the real templates, with no Spring context
 * (ADR 0007). Every request carries a CSRF token attribute, as Spring Security's filter would add.
 */
final class ConsoleMvc {

    static final DefaultCsrfToken CSRF = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-csrf-token");

    private ConsoleMvc() {}

    static MockMvc of(Object... controllers) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(templates);
        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setCharacterEncoding("UTF-8");
        return MockMvcBuilders.standaloneSetup(controllers)
                .setControllerAdvice(StandaloneMvc.advice())
                .setViewResolvers(views)
                .defaultRequest(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/")
                        .requestAttr("_csrf", CSRF))
                .build();
    }
}
