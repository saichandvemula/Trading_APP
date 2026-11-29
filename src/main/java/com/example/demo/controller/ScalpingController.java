package com.example.demo.controller;

import com.example.demo.dto.ScalpingSignalDto;
import com.example.demo.service.AngelOneWebSocketService;
import com.example.demo.service.ScalpingService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/scalping")
public class ScalpingController {

    private final ScalpingService scalpingService;
    private final AngelOneWebSocketService webSocketService;

    public ScalpingController(ScalpingService scalpingService, AngelOneWebSocketService webSocketService) {
        this.scalpingService = scalpingService;
        this.webSocketService = webSocketService;
    }

    @GetMapping("/{stockName}/signal")
    public ScalpingSignalDto signal(
            @PathVariable String stockName,
            @RequestParam(required = false) Integer lookbackMinutes
    ) {
        return scalpingService.signal(stockName, lookbackMinutes);
    }

    @PostMapping("/{stockName}/signal")
    public ScalpingSignalDto signalPost(
            @PathVariable String stockName,
            @RequestParam(required = false) Integer lookbackMinutes
    ) {
        return scalpingService.signal(stockName, lookbackMinutes);
    }

    @GetMapping("/status")
    public Map<String, Boolean> status() {
        return Map.of("webSocketConnected", webSocketService.isConnected());
    }
}
