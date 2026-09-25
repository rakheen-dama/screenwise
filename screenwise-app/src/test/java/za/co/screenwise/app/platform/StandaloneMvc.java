package za.co.screenwise.app.platform;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** MockMvc around controllers with the app's problem-details advice, and no Spring context (ADR 0007). */
public final class StandaloneMvc {

    private StandaloneMvc() {}

    /** The app's problem-details advice, for tests that build their own MockMvc. */
    public static Object advice() {
        return new ProblemDetailsAdvice();
    }

    public static MockMvc of(Object... controllers) {
        return MockMvcBuilders.standaloneSetup(controllers)
                .setControllerAdvice(new ProblemDetailsAdvice())
                .build();
    }
}
