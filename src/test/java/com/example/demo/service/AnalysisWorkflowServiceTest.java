package com.example.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.AnalysisWorkflowResponse;
import com.example.demo.analysis.audit.AnalysisWorkflowAuditPersistenceService;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandlePreparation;
import com.example.demo.marketdata.CandleTimeframe;
import com.example.demo.marketdata.LiveFeedPreparation;
import com.example.demo.marketdata.LiveFeedPreparationService;
import com.example.demo.domain.MarketTickEntity;
import com.example.demo.dto.MarketTickDto;
import com.example.demo.repository.MarketTickRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

class AnalysisWorkflowServiceTest {

    @Test
    void parsesBinaryExchangeTimestampFromPayloadStart() {
        Instant time = Instant.parse("2026-12-01T04:00:00Z");
        ByteBuffer payload = ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN);
        payload.position(5);
        payload.putLong(40, time.toEpochMilli());
        assertEquals(time, AngelOneWebSocketService.binaryExchangeTime(payload));
        payload.putLong(40, 0);
        assertNull(AngelOneWebSocketService.binaryExchangeTime(payload));
    }

    @Test
    void storesReceiptAndExchangeTimestampsSeparately() {
        MarketTickRepository repository = mock(MarketTickRepository.class);
        CacheService cache = mock(CacheService.class);
        MapperService mapper = new MapperService();
        when(repository.save(ArgumentMatchers.any(MarketTickEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        Instant receipt = Instant.parse("2026-12-01T04:01:00Z");
        Instant exchange = receipt.minusSeconds(30);
        MarketTickDto tick = new MarketDataService(repository, cache, mapper)
                .saveTick("nifty", "99926000", BigDecimal.TEN, null, null, receipt, exchange);
        ArgumentCaptor<MarketTickEntity> stored = ArgumentCaptor.forClass(MarketTickEntity.class);
        verify(repository).save(stored.capture());
        assertEquals(receipt, stored.getValue().getTickTime());
        assertEquals(exchange, stored.getValue().getExchangeTime());
        verify(cache).cacheTick(tick);
    }

    @Test
    void includesFailuresAndContinuesRunningOtherEngines() {
        AnalysisEngine failingEngine = new AnalysisEngine() {
            @Override
            public String getEngineName() {
                return "failing-engine";
            }

            @Override
            public AnalysisResult analyze(AnalysisContext context) {
                throw new IllegalStateException("test failure");
            }
        };
        AnalysisEngine successfulEngine = new AnalysisEngine() {
            @Override
            public String getEngineName() {
                return "successful-engine";
            }

            @Override
            public AnalysisResult analyze(AnalysisContext context) {
                return new AnalysisResult(
                        context.instrument(),
                        getEngineName(),
                        "1.0",
                        context.timeframe(),
                        Instant.now(),
                        "FRESH",
                        100,
                        List.of("test evidence"),
                        null,
                        "test",
                        AnalysisResult.Status.SUCCESS,
                        null
                );
            }
        };

        CandlePreparationService candles = mock(CandlePreparationService.class);
        LiveFeedPreparationService feed = mock(LiveFeedPreparationService.class);
        when(candles.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
                .thenReturn(new CandlePreparationService.PreparedCandles(
                        new CandlePreparation("test", "NSE", "token", "1m", 5,
                                Instant.now(), Instant.now(), 0, 0, "NO_DATA", "no data"),
                        List.of()));
        when(feed.prepare("NIFTY")).thenReturn(new LiveFeedPreparation("DISABLED", "disabled"));
        AnalysisWorkflowResponse response = new AnalysisWorkflowService(
                List.of(failingEngine, successfulEngine), candles, feed,
                mock(AnalysisWorkflowAuditPersistenceService.class))
                .analyze("nifty", "1m");

        assertEquals("NIFTY", response.instrument());
        assertEquals(2, response.totalEngines());
        assertEquals(1, response.successfulEngines());
        assertEquals(0, response.degradedEngines());
        assertEquals(1, response.failedEngines());
        assertEquals(50, response.coveragePercent());
        assertEquals(AnalysisResult.Status.FAILED, response.results().get(0).status());
        assertNotNull(response.results().get(0).error());
        assertEquals(AnalysisResult.Status.SUCCESS, response.results().get(1).status());
    }
}
