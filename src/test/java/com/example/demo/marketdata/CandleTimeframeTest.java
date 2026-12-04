package com.example.demo.marketdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.CompletedCandles;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CandleTimeframeTest {
    @ParameterizedTest
    @CsvSource({
            "1m,ONE_MINUTE,1,30", "3m,THREE_MINUTE,3,60", "5m,FIVE_MINUTE,5,100",
            "10m,TEN_MINUTE,10,100", "15m,FIFTEEN_MINUTE,15,200",
            "30m,THIRTY_MINUTE,30,200", "1h,ONE_HOUR,60,400", "1d,ONE_DAY,0,2000"
    })
    void mapsEveryBrokerInterval(String label, String broker, int minutes, int maxDays) {
        CandleTimeframe timeframe = CandleTimeframe.parse(label.toUpperCase());
        assertEquals(broker, timeframe.brokerInterval());
        assertEquals(minutes, timeframe.minutes());
        assertEquals(maxDays, timeframe.maxDaysPerRequest());
    }

    @ParameterizedTest
    @CsvSource({"1m,1", "3m,3", "5m,5", "10m,10", "15m,15", "30m,30", "1h,60"})
    void excludesIntradayCandleUntilFullDurationHasElapsed(String label, int minutes) {
        Instant start = Instant.parse("2026-12-01T04:00:00Z");
        CandleObservation candle = new CandleObservation(start, BigDecimal.TEN, BigDecimal.TEN,
                BigDecimal.TEN, BigDecimal.TEN, 0);
        assertEquals(0, CompletedCandles.from(new AnalysisContext("NIFTY", label,
                start.plusSeconds(minutes * 60L - 1), List.of(candle), "AVAILABLE")).size());
        assertEquals(1, CompletedCandles.from(new AnalysisContext("NIFTY", label,
                start.plusSeconds(minutes * 60L), List.of(candle), "AVAILABLE")).size());
    }

    @Test
    void rejectsUnsupportedInterval() {
        assertThrows(IllegalArgumentException.class, () -> CandleTimeframe.parse("2m"));
    }

    @Test
    void rejectsOversizedWindowBeforeAuthenticationOrBrokerRequest() {
        InstrumentResolver resolver = mock(InstrumentResolver.class);
        CandleFetchCoverageRepository coverage = mock(CandleFetchCoverageRepository.class);
        CandleStore store = mock(CandleStore.class);
        com.example.demo.service.AuthService auth = mock(com.example.demo.service.AuthService.class);
        com.example.demo.service.SmartApiClient client = mock(com.example.demo.service.SmartApiClient.class);
        when(resolver.resolve("NIFTY")).thenReturn(new InstrumentResolver.Instrument("NSE", "99926000"));
        CandlePreparationService service = new CandlePreparationService(resolver,
                new CandleSettings(31, 60, 30, 1), coverage, store, auth, client);
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.prepare("NIFTY", CandleTimeframe.ONE_MINUTE));
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("30-day"));
        verifyNoInteractions(auth, client, coverage, store);
    }
}
