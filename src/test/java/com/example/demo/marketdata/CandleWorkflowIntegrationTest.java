package com.example.demo.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.mockito.ArgumentCaptor;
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
                .andExpect(jsonPath("$.liveFeed.status").value("DISABLED"));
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
        analyze("NIFTY", "5m").andExpect(status().isBadRequest());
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
}
