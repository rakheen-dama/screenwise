package za.co.screenwise.app.archfixture.springcontext;

import org.springframework.boot.test.context.SpringBootTest;

/** Breaks the Spring-context-test ban on purpose. Has no test methods and no Surefire-matching name, so never runs. */
@SpringBootTest
public class BootContextFixture {}
