package com.example.demo.controller;

import com.example.demo.service.AngelOneWebSocketService;
import java.time.Instant;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
public class VersionedHealthController {

    private final HealthEndpoint healthEndpoint;
    private final AngelOneWebSocketService webSocketService;

    public VersionedHealthController(
            HealthEndpoint healthEndpoint,
            AngelOneWebSocketService webSocketService
    ) {
        this.healthEndpoint = healthEndpoint;
        this.webSocketService = webSocketService;
    }

    @GetMapping
    public HealthResponse health() {
        HealthComponent health = healthEndpoint.health();
        return new HealthResponse(
                health.getStatus().getCode(),
                webSocketService.isConnected(),
                Instant.now()
        );
    }

    public record HealthResponse(
            String status,
            boolean angelOneWebSocketConnected,
            Instant checkedAt
    ) {
    }
}
