package za.co.screenwise.app.archfixture.thin.gamma;

import org.springframework.stereotype.Service;

/** Fixture: feature gamma's application service. */
@Service
public class GammaService {

    public GammaView view() {
        return new GammaView("gamma");
    }
}
