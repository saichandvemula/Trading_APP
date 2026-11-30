package com.example.demo.analysis.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.domain.AuthSessionEntity;
import com.example.demo.exception.SmartApiException;
import com.example.demo.marketdata.InstrumentResolver;
import com.example.demo.service.AuthService;
import com.example.demo.service.SmartApiClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiquidityEngineTest {
    private final InstrumentResolver resolver = mock(InstrumentResolver.class);
    private final AuthService auth = mock(AuthService.class);
    private final SmartApiClient client = mock(SmartApiClient.class);
    private final LiquidityEngine engine = new LiquidityEngine(resolver, auth, client);
    private final ObjectMapper mapper = new ObjectMapper();
    private final DateTimeFormatter format = DateTimeFormatter.ofPattern("dd-MMM-uuuu HH:mm:ss", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"));

    @BeforeEach
    void setUp() {
        when(resolver.resolve("SBIN")).thenReturn(new InstrumentResolver.Instrument("NSE", "3045"));
        AuthSessionEntity session = new AuthSessionEntity();
        session.setJwtToken("test-token");
        when(auth.requireSession()).thenReturn(session);
    }

    @Test
    void freshStockQuoteIncludesDepthSpreadAndExchangeTime() {
        when(client.fullMarketQuote("test-token", "NSE", List.of("3045"))).thenReturn(quote(Instant.now()));
        AnalysisResult result = engine.analyze(context("SBIN"));
        assertEquals("ORDER_BOOK_AVAILABLE", result.signal());
        assertEquals(AnalysisResult.Status.SUCCESS, result.status());
        assertEquals("ANGEL_ONE_FULL_QUOTE", result.source());
        assertTrue(result.evidence().contains("Best bid: 100.00 quantity: 50"));
        assertTrue(result.evidence().contains("Best ask: 100.10 quantity: 60"));
        assertTrue(result.evidence().contains("Spread: 0.10 (0.1000% of midpoint)"));
        assertTrue(result.evidence().contains("Bid level: price=99.90, quantity=25"));
        assertNotNull(result.validUntil());
        verify(client).fullMarketQuote("test-token", "NSE", List.of("3045"));
    }

    @Test
    void indexNeverRequestsAProxyQuote() {
        AnalysisResult result = engine.analyze(context("NIFTY"));
        assertEquals("INDEX_DEPTH_UNSUPPORTED", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        verifyNoInteractions(resolver, auth, client);
    }

    @Test
    void staleFutureAndMissingTimestampsNeverClaimFreshness() {
        ObjectNode stale = quote(Instant.now().minusSeconds(120));
        ObjectNode future = quote(Instant.now().plusSeconds(120));
        ObjectNode missing = quote(Instant.now());
        ((ObjectNode) missing.path("data").path("fetched").get(0)).remove("exchFeedTime");
        when(client.fullMarketQuote("test-token", "NSE", List.of("3045"))).thenReturn(stale, future, missing);
        for (int i = 0; i < 3; i++) {
            AnalysisResult result = engine.analyze(context("SBIN"));
            assertEquals("ORDER_BOOK_AVAILABLE", result.signal());
            assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        }
    }

    @Test
    void absentOrEmptyDepthAndUnfetchedInstrumentAreExplicit() {
        ObjectNode missing = quote(Instant.now());
        ((ObjectNode) missing.path("data").path("fetched").get(0)).remove("depth");
        ObjectNode empty = quote(Instant.now());
        ((ObjectNode) empty.path("data").path("fetched").get(0).path("depth")).putArray("buy");
        ObjectNode unfetched = mapper.createObjectNode();
        unfetched.putObject("data").putArray("fetched");
        when(client.fullMarketQuote("test-token", "NSE", List.of("3045"))).thenReturn(missing, empty, unfetched);
        for (int i = 0; i < 3; i++) {
            AnalysisResult result = engine.analyze(context("SBIN"));
            assertEquals("ORDER_BOOK_UNAVAILABLE", result.signal());
            assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        }
    }

    @Test
    void rejectsMalformedMismatchedCrossedOrUnorderedQuotes() {
        ObjectNode malformed = mapper.createObjectNode();
        ObjectNode mismatch = quote(Instant.now());
        ((ObjectNode) mismatch.path("data").path("fetched").get(0)).put("symbolToken", "wrong");
        ObjectNode crossed = quote(Instant.now());
        ((ObjectNode) crossed.path("data").path("fetched").get(0).path("depth").path("sell").get(0))
                .put("price", 99);
        ObjectNode unordered = quote(Instant.now());
        ((ObjectNode) unordered.path("data").path("fetched").get(0).path("depth").path("buy").get(1))
                .put("price", 101);
        when(client.fullMarketQuote("test-token", "NSE", List.of("3045")))
                .thenReturn(malformed, mismatch, crossed, unordered);
        for (int i = 0; i < 4; i++) {
            assertThrows(IllegalArgumentException.class, () -> engine.analyze(context("SBIN")));
        }
    }

    @Test
    void brokerFailuresPropagateRatherThanPretendDepthIsUnavailable() {
        when(client.fullMarketQuote("test-token", "NSE", List.of("3045")))
                .thenThrow(new SmartApiException("Broker rejected quote"));
        assertThrows(SmartApiException.class, () -> engine.analyze(context("SBIN")));
    }

    private ObjectNode quote(Instant time) {
        ObjectNode response = mapper.createObjectNode();
        ObjectNode quote = response.putObject("data").putArray("fetched").addObject();
        quote.put("exchange", "NSE");
        quote.put("symbolToken", "3045");
        quote.put("exchFeedTime", format.format(time));
        ObjectNode depth = quote.putObject("depth");
        depth.putArray("buy").addObject().put("price", new java.math.BigDecimal("100.00")).put("quantity", 50);
        depth.withArray("buy").addObject().put("price", new java.math.BigDecimal("99.90")).put("quantity", 25);
        depth.putArray("sell").addObject().put("price", new java.math.BigDecimal("100.10")).put("quantity", 60);
        return response;
    }

    private AnalysisContext context(String symbol) {
        return new AnalysisContext(symbol, "1m", Instant.now());
    }
}
