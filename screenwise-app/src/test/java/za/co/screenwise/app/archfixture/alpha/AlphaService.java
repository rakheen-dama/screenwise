package za.co.screenwise.app.archfixture.alpha;

import za.co.screenwise.app.archfixture.alpha.internal.AlphaHelper;
import za.co.screenwise.app.archfixture.beta.BetaRepository;
import za.co.screenwise.app.archfixture.beta.BetaService;
import za.co.screenwise.app.archfixture.beta.internal.BetaHelper;

/** Fixture: uses one allowed and two forbidden types from feature beta, and its own internal. */
public final class AlphaService {

    public String allowed(BetaService betaService, AlphaHelper ownHelper) {
        return betaService.name() + ownHelper.help();
    }

    public int reachesIntoRepository(BetaRepository repository) {
        return repository.count();
    }

    public int reachesIntoInternals(BetaHelper helper) {
        return helper.help();
    }
}
