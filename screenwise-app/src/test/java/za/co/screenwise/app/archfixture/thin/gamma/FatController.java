package za.co.screenwise.app.archfixture.thin.gamma;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.archfixture.thin.delta.DeltaService;
import za.co.screenwise.core.taxonomy.Severity;

/** Fixture: a controller holding business logic, reaching another feature's service, a repository and core. */
@RestController
public class FatController {

    private final DeltaService otherFeature;
    private final GammaRepository repository;

    public FatController(DeltaService otherFeature, GammaRepository repository) {
        this.otherFeature = otherFeature;
        this.repository = repository;
    }

    @GetMapping("/fat")
    public String get() {
        return Severity.HIGH.isAtLeast(Severity.MEDIUM) ? otherFeature.name() : repository.load();
    }
}
