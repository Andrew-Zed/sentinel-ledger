package io.sentinel.reconciliation.api;

import io.sentinel.reconciliation.service.ReconciliationService;
import io.sentinel.reconciliation.service.ReconciliationService.ReconciliationReport;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reconciliation")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @PostMapping("/run")
    public ReconciliationReport runNow() {
        return reconciliationService.runAudit();
    }
}
