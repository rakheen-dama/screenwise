package za.co.screenwise.app.archfixture.springcontext;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Starts a Spring context without Boot's annotations, which the ban must also catch. Never runs. */
@ExtendWith(SpringExtension.class)
public class SpringExtensionFixture {}
