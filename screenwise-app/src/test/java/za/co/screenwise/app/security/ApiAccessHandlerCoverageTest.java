package za.co.screenwise.app.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Every client-API handler needs a scope. A method or path the table does not name for a scope falls
 * to a no-scope rule (so another method gets 405) or is denied; this test stops a new handler, such as
 * a DELETE on an existing path, from landing on the no-scope rule unnoticed. Reads the controllers'
 * mapping annotations, without a Spring context (ADR 0007).
 */
class ApiAccessHandlerCoverageTest {

    private static final String SAMPLE_ID = "0199a7c2-5b1e-7c3a-9f10-2d4e6a8b0c12";

    /** One handler as Spring MVC would route it: method and concrete path. */
    private record Route(String method, String path) {}

    private static List<Route> apiRoutes() {
        List<Route> routes = new ArrayList<>();
        for (JavaClass controller : new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("za.co.screenwise.app")) {
            if (!controller.isAnnotatedWith(RestController.class)) {
                continue;
            }
            Class<?> type = controller.reflect();
            RequestMapping onType = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            String prefix = onType == null || onType.path().length == 0 ? "" : onType.path()[0];
            for (Method handler : type.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                for (String path : mapping.path()) {
                    String concrete = (prefix + path).replaceAll("\\{[^}]+}", SAMPLE_ID);
                    for (var method : mapping.method()) {
                        routes.add(new Route(method.name(), concrete));
                        if (method.name().equals("GET")) {
                            routes.add(new Route("HEAD", concrete));
                        }
                    }
                }
            }
        }
        return routes;
    }

    @Test
    void everyClientApiHandlerNeedsAScope() {
        List<Route> api = apiRoutes().stream()
                .filter(route -> route.path().startsWith("/v1/"))
                .toList();

        assertThat(api).as("the client API's handlers were found").hasSizeGreaterThanOrEqualTo(3);
        assertThat(api)
                .allSatisfy(route -> assertThat(ApiAccess.requirement(route.method(), route.path()))
                        .as("%s %s", route.method(), route.path())
                        .isInstanceOf(ApiAccess.Requirement.Scope.class));
    }
}
