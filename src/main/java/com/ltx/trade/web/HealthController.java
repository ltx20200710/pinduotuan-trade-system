package com.ltx.trade.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 公开健康检查：只暴露存活状态，内部组件模式见管理端 /api/admin/system。 */
@RestController
public class HealthController {
    @GetMapping("/api/health")
    public Api.Response<Map<String, String>> health() {
        return Api.ok(Map.of("status", "UP"));
    }
}
