package za.co.screenwise.app.archfixture.thin.gamma;

/** Fixture: feature gamma's persistence, which no controller may use. */
public class GammaRepository {

    public String load() {
        return "row";
    }
}
