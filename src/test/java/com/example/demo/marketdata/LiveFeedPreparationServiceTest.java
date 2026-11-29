package com.example.demo.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.demo.config.AngelOneProperties;
import com.example.demo.service.AngelOneWebSocketService;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class LiveFeedPreparationServiceTest {
    @Test
    void connectsForConfiguredIndexAndReportsConnection() {
        AngelOneWebSocketService socket = mock(AngelOneWebSocketService.class);
        WebSocketSession session = mock(WebSocketSession.class);
        when(socket.connectAsync()).thenReturn(CompletableFuture.completedFuture(session));
        when(socket.isConnected()).thenReturn(true);

        LiveFeedPreparation result = new LiveFeedPreparationService(properties(true), socket).prepare("NIFTY");

        assertEquals("CONNECTED", result.status());
    }

    @Test
    void doesNotClaimThatStockTicksAreConfigured() {
        AngelOneWebSocketService socket = mock(AngelOneWebSocketService.class);
        LiveFeedPreparation result = new LiveFeedPreparationService(properties(true), socket).prepare("RELIANCE");

        assertEquals("NOT_CONFIGURED", result.status());
        verifyNoInteractions(socket);
    }

    @Test
    void reportsConnectionFailure() {
        AngelOneWebSocketService socket = mock(AngelOneWebSocketService.class);
        when(socket.connectAsync()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("failed")));

        LiveFeedPreparation result = new LiveFeedPreparationService(properties(true), socket).prepare("NIFTY");

        assertEquals("FAILED", result.status());
    }

    private AngelOneProperties properties(boolean enabled) {
        return new AngelOneProperties(
                "", "", "", "", "", "", "", "https://example.test", "wss://example.test",
                new AngelOneProperties.OptionChain("", "", 10),
                new AngelOneProperties.Websocket(enabled, "test", 1, List.of("99926000", "99926009")));
    }
}
