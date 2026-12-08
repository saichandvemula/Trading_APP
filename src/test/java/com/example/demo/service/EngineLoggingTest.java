package com.example.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.audit.AnalysisWorkflowAuditPersistenceService;
import com.example.demo.marketdata.CandlePreparation;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandleTimeframe;
import com.example.demo.marketdata.LiveFeedPreparation;
import com.example.demo.marketdata.LiveFeedPreparationService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

class EngineLoggingTest {
    @Test
    void engineFailureIsReportedWithoutLoggingExceptionDetails() {
        Logger logger = (Logger) LoggerFactory.getLogger(AnalysisWorkflowService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        MDC.put("correlationId", "test-correlation");
        try {
            AnalysisEngine engine = new AnalysisEngine() {
                public String getEngineName() {
                    return "test-engine";
                }

                public AnalysisResult analyze(AnalysisContext context) {
                    throw new IllegalStateException("sensitive exception detail");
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
            AnalysisWorkflowService service = new AnalysisWorkflowService(
                    List.of(engine), candles, feed, mock(AnalysisWorkflowAuditPersistenceService.class));

            AnalysisResult result = service.analyze("NIFTY", "1m").results().get(0);
            assertEquals(AnalysisResult.Status.FAILED, result.status());
            assertFalse(result.error().contains("sensitive exception detail"));
            ILoggingEvent failure = appender.list.stream()
                    .filter(event -> event.getLevel().equals(Level.ERROR)).findFirst().orElseThrow();
            assertTrue(failure.getFormattedMessage().contains("engine=test-engine"));
            assertTrue(failure.getFormattedMessage().contains("instrument=NIFTY"));
            assertTrue(failure.getFormattedMessage().contains("timeframe=1m"));
            assertFalse(failure.getFormattedMessage().contains("sensitive exception detail"));
            assertEquals("test-correlation", failure.getMDCPropertyMap().get("correlationId"));
            assertNull(failure.getThrowableProxy());
        } finally {
            MDC.remove("correlationId");
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
