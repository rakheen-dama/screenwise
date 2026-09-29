package za.co.screenwise.app.archfixture.thin.gamma;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.screenwise.app.archfixture.thin.delta.DeltaView;
import za.co.screenwise.app.archfixture.thin.platform.FixtureProblem;

/** Fixture: a thin controller, using its own service and DTO, another feature's DTO, platform and Spring web. */
@RestController
public class GammaController {

    private final GammaService service;

    public GammaController(GammaService service) {
        this.service = service;
    }

    @GetMapping("/gamma")
    public ResponseEntity<GammaView> get(List<DeltaView> views) {
        if (views.isEmpty()) {
            throw new FixtureProblem();
        }
        return ResponseEntity.ok(service.view());
    }
}
