package com.example.demo.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.demo.domain.AuthSessionEntity;
import com.example.demo.exception.AuthenticationRequiredException;
import com.example.demo.service.AuthService;
import com.example.demo.service.SmartApiClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:candleworkflow;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never",
        "angel-one.websocket.enabled=false"
})
class CandleWorkflowIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private MarketCandleRepository candles;
    @Autowired private CandleFetchCoverageRepository coverage;
    @Autowired private ObjectMapper mapper;
    @MockBean private SmartApiClient client;
    @MockBean private AuthService auth;

    @BeforeEach
    void setUp() {
        coverage.deleteAll();
        candles.deleteAll();
        reset(client, auth);
        AuthSessionEntity session = new AuthSessionEntity();
        session.setJwtToken("test-token");
        when(auth.requireSession()).thenReturn(session);
    }

    @Test
    void firstCallFetchesHistoryAndSecondRefreshesOverlapWithoutDuplicates() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response("101"), response("102"));

        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.lookbackCalendarDays").value(5))
                .andExpect(jsonPath("$.candleData.storedCandles").value(1))
                .andExpect(jsonPath("$.liveFeed.status").value("DISABLED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'candle-indicators')].signal")
                        .value("INSUFFICIENT_DATA"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'candle-indicators')].status")
                        .value("DEGRADED"));
        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.storedCandles").value(1));

        assertEquals(1, candles.count());
        assertEquals(0, candles.findAll().get(0).toObservation().close().compareTo(new java.math.BigDecimal("102")));
        assertEquals(1, coverage.count());
        ArgumentCaptor<String> from = ArgumentCaptor.forClass(String.class);
        verify(client, org.mockito.Mockito.times(2)).candleData(
                org.mockito.ArgumentMatchers.eq("test-token"),
                org.mockito.ArgumentMatchers.eq("NSE"),
                org.mockito.ArgumentMatchers.eq("99926000"),
                org.mockito.ArgumentMatchers.eq("ONE_MINUTE"),
                from.capture(), anyString());
        DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        LocalDateTime initialFrom = LocalDateTime.parse(from.getAllValues().get(0), format);
        LocalDateTime refreshFrom = LocalDateTime.parse(from.getAllValues().get(1), format);
        assertEquals(LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(5), initialFrom.toLocalDate());
        assertTrue(refreshFrom.isAfter(initialFrom.plusDays(2)));
    }

    @Test
    void workflowCalculatesIndicatorsFromPreparedBrokerCandles() throws Exception {
        ObjectNode response = mapper.createObjectNode();
        ArrayNode data = response.putArray("data");
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(51, ChronoUnit.MINUTES);
        for (int i = 0; i < 50; i++) {
            int price = i + 1;
            data.addArray().add(start.plus(i, ChronoUnit.MINUTES).atZone(ZoneId.of("Asia/Kolkata"))
                            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                    .add(price).add(price).add(price).add(price).add(0);
        }
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response);

        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.storedCandles").value(50))
                .andExpect(jsonPath("$.totalEngines").value(15))
                .andExpect(jsonPath("$.successfulEngines").value(0))
                .andExpect(jsonPath("$.degradedEngines").value(15))
                .andExpect(jsonPath("$.coveragePercent").value(0))
                .andExpect(jsonPath("$.results[?(@.engineName == 'macd')].signal").value("INDICATOR_AVAILABLE"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'macd')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'macd')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem("MACD(12,26): 7.0000"))))
                .andExpect(jsonPath("$.results[?(@.engineName == 'ema')].signal").value("INDICATOR_AVAILABLE"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'ema')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'ema')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem("EMA(20): 40.5000"))))
                .andExpect(jsonPath("$.results[?(@.engineName == 'momentum')].signal").value("PRICE_INCREASED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'momentum')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'momentum')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem(
                                "Rate of change over 10 observed candle intervals: 25.0000%"))))
                .andExpect(jsonPath("$.results[?(@.engineName == 'rsi')].signal").value("INDICATOR_AVAILABLE"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'rsi')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'rsi')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem("RSI(14), Wilder smoothing: 100.0000"))))
                .andExpect(jsonPath("$.results[?(@.engineName == 'historical-candle-quality')].signal")
                        .value("NOT_VERIFIED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'historical-candle-quality')].status")
                        .value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'volume')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'trend')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'market-structure')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'support-resistance')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'liquidity')].signal").value("INDEX_DEPTH_UNSUPPORTED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'candle-indicators')].status")
                        .value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'candle-indicators')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem("SMA(50): 25.5000"))));
    }

    @Test
    void workflowReportsDetectedCandlestickPattern() throws Exception {
        ObjectNode response = mapper.createObjectNode();
        ArrayNode data = response.putArray("data");
        Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(3, ChronoUnit.MINUTES);
        data.addArray().add(start.atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime().toString())
                .add(110).add(111).add(99).add(100).add(10);
        data.addArray().add(start.plusSeconds(60).atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime().toString())
                .add(99).add(112).add(98).add(111).add(10);
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response);
        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[?(@.engineName == 'candlestick-patterns')].status").value("DEGRADED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'candlestick-patterns')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem(
                                org.hamcrest.Matchers.containsString("BULLISH_ENGULFING")))));
    }

    @Test
    void workflowFetchesStockDepthAndReportsBrokerFailuresIndependently() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response("101"));
        ObjectNode quoteResponse = mapper.createObjectNode();
        ObjectNode quote = quoteResponse.putObject("data").putArray("fetched").addObject();
        quote.put("exchange", "NSE").put("symbolToken", "3045");
        quote.put("exchFeedTime", DateTimeFormatter.ofPattern("dd-MMM-uuuu HH:mm:ss", java.util.Locale.ENGLISH)
                .withZone(ZoneId.of("Asia/Kolkata")).format(Instant.now()));
        ObjectNode depth = quote.putObject("depth");
        depth.putArray("buy").addObject().put("price", 100).put("quantity", 10);
        depth.putArray("sell").addObject().put("price", 101).put("quantity", 20);
        when(client.fullMarketQuote("test-token", "NSE", java.util.List.of("3045")))
                .thenReturn(quoteResponse)
                .thenThrow(new com.example.demo.exception.SmartApiException("Quote request failed"));

        analyze("SBIN", "1m").andExpect(status().isOk())
                .andExpect(jsonPath("$.results[?(@.engineName == 'liquidity')].status").value("SUCCESS"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'liquidity')].signal").value("ORDER_BOOK_AVAILABLE"));
        analyze("SBIN", "1m").andExpect(status().isOk())
                .andExpect(jsonPath("$.results[?(@.engineName == 'liquidity')].status").value("FAILED"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'liquidity')].error")
                        .value("Analysis engine failed; refer to server logs using the correlation ID"));
        verify(client, org.mockito.Mockito.times(2)).fullMarketQuote("test-token", "NSE", java.util.List.of("3045"));
    }

    @Test
    void dailyTimeframeUsesSixtyDaysAndAutomaticallyLogsInIfNeeded() throws Exception {
        AuthSessionEntity session = new AuthSessionEntity();
        session.setJwtToken("test-token");
        when(auth.requireSession()).thenThrow(new AuthenticationRequiredException("expired")).thenReturn(session);
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response("101"));

        analyze("NIFTY", "1d")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.lookbackCalendarDays").value(60))
                .andExpect(jsonPath("$.timeframe").value("1d"));

        verify(auth).login(com.example.demo.dto.LoginRequest.useConfiguredCredentials());
        verify(client).candleData(anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.eq("ONE_DAY"), anyString(), anyString());
    }

    @ParameterizedTest
    @CsvSource({
            "3m,THREE_MINUTE", "5m,FIVE_MINUTE", "10m,TEN_MINUTE",
            "15m,FIFTEEN_MINUTE", "30m,THIRTY_MINUTE", "1h,ONE_HOUR"
    })
    void newTimeframesUseCorrectBrokerInterval(String timeframe, String brokerInterval) throws Exception {
        ObjectNode historical = response("101");
        ((ArrayNode) historical.path("data").get(0)).set(0, mapper.getNodeFactory().textNode(
                Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(2, ChronoUnit.HOURS)
                        .atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime().toString()));
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(historical);
        analyze("NIFTY", timeframe).andExpect(status().isOk())
                .andExpect(jsonPath("$.timeframe").value(timeframe))
                .andExpect(jsonPath("$.candleData.lookbackCalendarDays").value(30))
                .andExpect(jsonPath("$.results[?(@.engineName == 'historical-candle-quality')].signal")
                        .value("NOT_VERIFIED"));
        verify(client).candleData(anyString(), org.mockito.ArgumentMatchers.eq("NSE"),
                org.mockito.ArgumentMatchers.eq("99926000"), org.mockito.ArgumentMatchers.eq(brokerInterval),
                anyString(), anyString());
    }

    @Test
    void workflowReportsPotentialFifteenMinuteGap() throws Exception {
        ObjectNode historical = mapper.createObjectNode();
        ArrayNode data = historical.putArray("data");
        Instant start = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1)
                .atTime(10, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        for (int minutes : new int[] {0, 15, 45}) {
            data.addArray().add(start.plus(minutes, ChronoUnit.MINUTES).atZone(ZoneId.of("Asia/Kolkata"))
                            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                    .add(100).add(100).add(100).add(100).add(0);
        }
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(historical);

        analyze("NIFTY", "15m").andExpect(status().isOk())
                .andExpect(jsonPath("$.results[?(@.engineName == 'historical-candle-quality')].signal")
                        .value("POTENTIAL_GAPS"))
                .andExpect(jsonPath("$.results[?(@.engineName == 'historical-candle-quality')].evidence",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasItem(
                                "Potential missing 15m intervals between observed candles: 1"))));
    }

    @Test
    void malformedBrokerResponseDoesNotStoreDataOrCoverage() throws Exception {
        ObjectNode invalid = mapper.createObjectNode();
        invalid.putArray("data").addArray().add("bad timestamp").add(100).add(105).add(99).add(101).add(10);
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(invalid);

        analyze("NIFTY", "1m").andExpect(status().isBadGateway());
        assertEquals(0, candles.count());
        assertEquals(0, coverage.count());
    }

    @Test
    void duplicateBrokerTimestampsRejectEntireFetchWithoutSaving() throws Exception {
        ObjectNode invalid = response("101");
        ArrayNode data = (ArrayNode) invalid.path("data");
        data.add(data.get(0).deepCopy());
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(invalid);
        analyze("NIFTY", "1m").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Market data provider request failed"));
        assertEquals(0, candles.count());
        assertEquals(0, coverage.count());
    }

    @Test
    void logsOnlySafeMetadataForUnexpectedCandleResponse() throws Exception {
        ObjectNode response = mapper.createObjectNode();
        response.put("status", true);
        response.put("errorcode", "AB123");
        response.put("message", "private-message");
        response.putNull("data");
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response);
        Logger logger = (Logger) LoggerFactory.getLogger(CandlePreparationService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            analyze("NIFTY", "1m").andExpect(status().isBadGateway());
            assertEquals(1, appender.list.size());
            String message = appender.list.get(0).getFormattedMessage();
            assertTrue(message.contains("status=true"));
            assertTrue(message.contains("errorCode=AB123"));
            assertTrue(message.contains("dataType=NULL"));
            assertTrue(message.contains("dataShape=not-a-string"));
            assertTrue(message.contains("responseType=OBJECT"));
            assertTrue(message.contains("symbolToken=99926000"));
            assertTrue(message.contains("interval=ONE_MINUTE"));
            assertTrue(!message.contains("private-message"));
            assertTrue(!message.contains("test-token"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void categorizesStringPayloadsWithoutLoggingTheirContents() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(CandlePreparationService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            String[][] cases = {
                    {"", "empty-string"},
                    {"  [private-token]", "string-starting-with-array"},
                    {" {private-token}", "string-starting-with-object"},
                    {" null ", "string-null"},
                    {"private-token", "other-string"}
            };
            for (String[] testCase : cases) {
                ObjectNode response = mapper.createObjectNode();
                response.put("data", testCase[0]);
                when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                        .thenReturn(response);
                appender.list.clear();
                analyze("NIFTY", "1m").andExpect(status().isBadGateway());
                assertEquals(1, appender.list.size());
                String message = appender.list.get(0).getFormattedMessage();
                assertTrue(message.contains("dataType=STRING"));
                assertTrue(message.contains("dataShape=" + testCase[1]));
                assertFalse(message.contains("private-token"));
                assertFalse(message.contains("test-token"));
            }
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void emptyRefreshIsReportedAndRetainsStoredCandles() throws Exception {
        ObjectNode empty = mapper.createObjectNode();
        empty.putArray("data");
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response("101"), empty);

        analyze("NIFTY", "1m").andExpect(status().isOk());
        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("REFRESH_EMPTY"))
                .andExpect(jsonPath("$.candleData.storedCandles").value(1));
        assertEquals(1, candles.count());
    }

    @Test
    void outOfRangeOnlyRefreshRetainsCandlesAndDoesNotAdvanceCoverage() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(response("101"))
                .thenAnswer(invocation -> responseAt(LocalDateTime.parse(invocation.getArgument(4),
                                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        .atZone(ZoneId.of("Asia/Kolkata")).toInstant().minusSeconds(60), 100));
        analyze("NIFTY", "15m").andExpect(status().isOk());
        Instant coveredThrough = coverage.findAll().get(0).getFetchedThrough();
        analyze("NIFTY", "15m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("REFRESH_EMPTY"))
                .andExpect(jsonPath("$.candleData.storedCandles").value(1))
                .andExpect(jsonPath("$.candleData.brokerCandles").value(0))
                .andExpect(jsonPath("$.candleData.message",
                        org.hamcrest.Matchers.containsString("Excluded 1 broker candles")));
        assertEquals(1, candles.count());
        assertEquals(coveredThrough, coverage.findAll().get(0).getFetchedThrough());
    }

    @Test
    void mixedInRangeAndOutOfRangeCandlesSaveOnlyInRange() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
                    Instant from = LocalDateTime.parse(invocation.getArgument(4), format)
                            .atZone(ZoneId.of("Asia/Kolkata")).toInstant();
                    Instant through = LocalDateTime.parse(invocation.getArgument(5), format)
                            .atZone(ZoneId.of("Asia/Kolkata")).toInstant();
                    ObjectNode mixed = responseAt(from, 100);
                    ArrayNode data = (ArrayNode) mixed.get("data");
                    data.add(responseAt(from.minusSeconds(60), 100).get("data").get(0));
                    data.add(responseAt(through.plusSeconds(60), 100).get("data").get(0));
                    return mixed;
                });
        analyze("NIFTY", "15m").andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.candleData.brokerCandles").value(1))
                .andExpect(jsonPath("$.candleData.message",
                        org.hamcrest.Matchers.containsString("Excluded 2 broker candles")));
        assertEquals(1, candles.count());
    }

    @Test
    void allOutOfRangeInitialResponseIsRetried() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> responseAt(LocalDateTime.parse(invocation.getArgument(4),
                        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        .atZone(ZoneId.of("Asia/Kolkata")).toInstant().minusSeconds(60), 100));
        analyze("NIFTY", "15m").andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("NO_DATA"))
                .andExpect(jsonPath("$.candleData.brokerCandles").value(0));
        assertEquals(0, coverage.count());
        assertEquals(0, candles.count());
        analyze("NIFTY", "15m").andExpect(status().isOk());
        verify(client, org.mockito.Mockito.times(2)).candleData(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void outOfRangeCandleWithInvalidValuesIsStillRejected() throws Exception {
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> responseAt(LocalDateTime.parse(invocation.getArgument(4),
                        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                        .atZone(ZoneId.of("Asia/Kolkata")).toInstant().minusSeconds(60), -1));
        analyze("NIFTY", "15m").andExpect(status().isBadGateway());
        assertEquals(0, coverage.count());
        assertEquals(0, candles.count());
    }

    @Test
    void emptyInitialResponseIsRetriedRatherThanRecordedAsCovered() throws Exception {
        ObjectNode empty = mapper.createObjectNode();
        empty.putArray("data");
        when(client.candleData(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(empty, response("101"));

        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("NO_DATA"));
        assertEquals(0, coverage.count());
        analyze("NIFTY", "1m")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candleData.status").value("AVAILABLE"));
        assertEquals(1, candles.count());
    }

    @Test
    void unsupportedTimeframeIsRejectedBeforeBrokerCall() throws Exception {
        analyze("NIFTY", "2m").andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(client);
    }

    private org.springframework.test.web.servlet.ResultActions analyze(String instrument, String timeframe) throws Exception {
        return mvc.perform(post("/api/v1/analysis/analyze").contentType(MediaType.APPLICATION_JSON)
                .content("{\"instrument\":\"" + instrument + "\",\"timeframe\":\"" + timeframe + "\"}"));
    }

    private ObjectNode response(String close) {
        ObjectNode response = mapper.createObjectNode();
        ArrayNode row = response.putArray("data").addArray();
        row.add(Instant.now().truncatedTo(ChronoUnit.MINUTES).minusSeconds(60)
                .atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime().toString());
        row.add(100);
        row.add(105);
        row.add(99);
        row.add(new java.math.BigDecimal(close));
        row.add(10);
        return response;
    }

    private ObjectNode responseAt(Instant timestamp, int price) {
        ObjectNode response = mapper.createObjectNode();
        response.putArray("data").addArray()
                .add(timestamp.atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime().toString())
                .add(price).add(price).add(price).add(price).add(0);
        return response;
    }
}
