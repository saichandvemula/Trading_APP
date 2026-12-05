package com.example.demo.analysis.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.domain.MarketTickEntity;
import com.example.demo.repository.MarketTickRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MarketDataQualityEngineTest {

    @Mock
    private MarketTickRepository marketTickRepository;

    private MarketDataQualityEngine engine;

    @BeforeEach
    void setUp() {
        engine = new MarketDataQualityEngine(marketTickRepository, new MarketDataQualityProperties(60));
    }

    @Test
    void reportsMissingLiveTickAsDegradedInsteadOfNeutral() {
        when(marketTickRepository.findTopByStockNameOrderByTickTimeDesc("NIFTY"))
                .thenReturn(Optional.empty());

        AnalysisResult result = engine.analyze(context("nifty"));

        assertEquals("NO_DATA", result.signal());
        assertEquals(0, result.confidence());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().get(0).contains("No persisted live tick"));
    }

    @Test
    void reportsFreshLiveTickWithItsSourceAndEvidence() {
        MarketTickEntity tick = tickAt(Instant.now().minusSeconds(2));
        when(marketTickRepository.findTopByStockNameOrderByTickTimeDesc("NIFTY"))
                .thenReturn(Optional.of(tick));

        AnalysisResult result = engine.analyze(context("nifty"));

        assertEquals("FRESH", result.signal());
        assertEquals(100, result.confidence());
        assertEquals("ANGEL_ONE_WEBSOCKET", result.source());
        assertEquals(AnalysisResult.Status.SUCCESS, result.status());
        assertTrue(result.evidence().stream().anyMatch(value -> value.contains("Last traded price")));
    }

    @Test
    void reportsOldTickAsStale() {
        MarketTickEntity tick = tickAt(Instant.now().minusSeconds(120));
        when(marketTickRepository.findTopByStockNameOrderByTickTimeDesc("NIFTY"))
                .thenReturn(Optional.of(tick));

        AnalysisResult result = engine.analyze(context("nifty"));

        assertEquals("STALE", result.signal());
        assertEquals(0, result.confidence());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
    }

    @Test
    void distinguishesReceiptTimeFromStaleOrMissingExchangeTimestamp() {
        MarketTickEntity tick = tickAt(Instant.now().minusSeconds(1));
        tick.setExchangeTime(Instant.now().minusSeconds(120));
        when(marketTickRepository.findTopByStockNameOrderByTickTimeDesc("NIFTY"))
                .thenReturn(Optional.of(tick));
        assertEquals("STALE", engine.analyze(context("nifty")).signal());
        tick.setExchangeTime(null);
        AnalysisResult missing = engine.analyze(context("nifty"));
        assertEquals("EXCHANGE_TIME_UNAVAILABLE", missing.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, missing.status());
        tick.setExchangeTime(Instant.now().plusSeconds(120));
        assertEquals("STALE", engine.analyze(context("nifty")).signal());
    }

    private AnalysisContext context(String instrument) {
        return new AnalysisContext(instrument, "1m", Instant.now());
    }

    private MarketTickEntity tickAt(Instant tickTime) {
        MarketTickEntity tick = new MarketTickEntity();
        tick.setStockName("NIFTY");
        tick.setLastTradedPrice(new BigDecimal("25000.00"));
        tick.setTickTime(tickTime);
        tick.setExchangeTime(tickTime);
        return tick;
    }
}
