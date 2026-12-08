package com.example.demo.marketdata;

import com.example.demo.config.AngelOneProperties;
import com.example.demo.service.AngelOneWebSocketService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class LiveFeedPreparationService {
    private static final Logger log = LoggerFactory.getLogger(LiveFeedPreparationService.class);
    private final AngelOneProperties properties;
    private final AngelOneWebSocketService webSocket;

    public LiveFeedPreparationService(AngelOneProperties properties, AngelOneWebSocketService webSocket) {
        this.properties = properties;
        this.webSocket = webSocket;
    }

    public LiveFeedPreparation prepare(String symbol) {
        if (!properties.websocket().enabled()) {
            return new LiveFeedPreparation("DISABLED", "Angel One WebSocket is disabled in configuration.");
        }
        String token = switch (symbol) {
            case "NIFTY" -> "99926000";
            case "BANKNIFTY" -> "99926009";
            default -> null;
        };
        if (token == null || properties.websocket().tokens() == null
                || !properties.websocket().tokens().contains(token)) {
            return new LiveFeedPreparation("NOT_CONFIGURED",
                    "The live tick feed is not configured for this instrument.");
        }
        try {
            webSocket.connectAsync().get(5, TimeUnit.SECONDS);
            return webSocket.isConnected()
                    ? new LiveFeedPreparation("CONNECTED", "WebSocket connected; a fresh tick is not guaranteed.")
                    : new LiveFeedPreparation("FAILED", "WebSocket connection did not remain open.");
        } catch (TimeoutException exception) {
            return new LiveFeedPreparation("CONNECTING", "WebSocket connection is still pending.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while connecting the live feed", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            log.warn("Angel One WebSocket connection failed: exceptionType={}",
                    cause == null ? "unknown" : cause.getClass().getName());
            return new LiveFeedPreparation("FAILED", "WebSocket connection failed; check application logs.");
        }
    }
}
