package com.ltx.trade.web;

import com.ltx.trade.service.ReconciliationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理员库存一致性对账接口（受 AuthInterceptor 的 /api/admin/** ADMIN 鉴权保护）。 */
@RestController
@RequestMapping("/api/admin/stock")
public class ReconciliationController {
    private final ReconciliationService reconciliation;

    public ReconciliationController(ReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    /** 执行库存网关与 DB 对账；fix=true 时以 DB 最终账本校准库存网关。 */
    @PostMapping("/reconcile")
    public Api.Response<ReconciliationService.Report> reconcile(
            @RequestParam(defaultValue = "false") boolean fix) {
        return Api.ok(reconciliation.reconcile(fix));
    }
}
