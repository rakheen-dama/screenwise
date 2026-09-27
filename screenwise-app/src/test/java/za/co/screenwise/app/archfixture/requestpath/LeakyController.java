package za.co.screenwise.app.archfixture.requestpath;

/** A request-path entry point that reaches the database two hops away: breaks the rule on purpose. */
public final class LeakyController {

    private final LeakyService service;

    public LeakyController(LeakyService service) {
        this.service = service;
    }

    public int screen() {
        return service.count();
    }
}
