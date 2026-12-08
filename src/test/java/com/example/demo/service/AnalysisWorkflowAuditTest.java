package com.example.demo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.audit.AnalysisAuditPersistenceException;
import com.example.demo.analysis.audit.AnalysisWorkflowAudit;
import com.example.demo.analysis.audit.AnalysisWorkflowAuditPersistenceService;
import com.example.demo.marketdata.CandlePreparation;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandleTimeframe;
import com.example.demo.marketdata.LiveFeedPreparation;
import com.example.demo.marketdata.LiveFeedPreparationService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;

class AnalysisWorkflowAuditTest {

    private final CandlePreparationService candles = mock(CandlePreparationService.class);
    private final LiveFeedPreparationService feed = mock(LiveFeedPreparationService.class);
    private final AnalysisWorkflowAuditPersistenceService audit = mock(AnalysisWorkflowAuditPersistenceService.class);
    private final AnalysisEngine engine = mock(AnalysisEngine.class);
    private final AnalysisWorkflowService service =
            new AnalysisWorkflowService(List.of(engine), candles, feed, audit);

    @AfterEach
    void clearMdc() {
        MDC.remove("correlationId");
    }

    @Test
    void persistsCompletedMetadataWithCorrelationAndEngineStatuses() {
        prepareSuccess();
        MDC.put("correlationId", "request-123");

        service.analyze("nifty", "1m");

        AnalysisWorkflowAudit saved = capturedAudit();
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.COMPLETED, saved.workflowStatus());
        assertEquals("request-123", saved.correlationId());
        assertEquals("NIFTY", saved.instrument());
        assertEquals("1m", saved.timeframe());
        assertEquals(List.of(new AnalysisWorkflowAudit.EngineAudit("test-engine", AnalysisResult.Status.SUCCESS)),
                saved.engines());
    }

    @Test
    void failsRequestOnCompletedAuditFailureWithoutRetrying() {
        prepareSuccess();
        RuntimeException failure = auditFailure();

        AnalysisAuditPersistenceException thrown =
                assertThrows(AnalysisAuditPersistenceException.class, () -> service.analyze("NIFTY", "1m"));

        assertSame(failure, thrown.getCause());
        AnalysisWorkflowAudit saved = capturedAudit();
        assertNull(saved.correlationId());
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.COMPLETED, saved.workflowStatus());
    }

    @Test
    void preparationFailurePersistsFailedRunWithoutEngineRowsAndPreservesOriginalException() {
        RuntimeException failure = new IllegalStateException("private provider details");
        when(candles.prepare("NIFTY", CandleTimeframe.ONE_MINUTE)).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.analyze("NIFTY", "1m")));

        AnalysisWorkflowAudit saved = capturedAudit();
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.FAILED, saved.workflowStatus());
        assertEquals("NIFTY", saved.instrument());
        assertEquals(List.of(), saved.engines());
        verifyNoInteractions(engine, feed);
    }

    @Test
    void failsExplicitlyWhenFailedRunCannotBePersistedWithoutRetrying() {
        when(candles.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
                .thenThrow(new IllegalArgumentException("private input detail"));
        RuntimeException failure = auditFailure();

        AnalysisAuditPersistenceException thrown =
                assertThrows(AnalysisAuditPersistenceException.class, () -> service.analyze("NIFTY", "1m"));

        assertSame(failure, thrown.getCause());
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.FAILED, capturedAudit().workflowStatus());
        verifyNoInteractions(engine);
    }

    @Test
    void orchestrationFailureAuditsOnlyEnginesThatAlreadyReturnedResults() {
        prepareSuccess();
        AnalysisEngine nextEngine = mock(AnalysisEngine.class);
        IllegalStateException failure = new IllegalStateException("private orchestration detail");
        when(nextEngine.getEngineName()).thenThrow(failure);
        AnalysisWorkflowService workflow = new AnalysisWorkflowService(
                List.of(engine, nextEngine), candles, feed, audit);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> workflow.analyze("NIFTY", "1m")));

        AnalysisWorkflowAudit saved = capturedAudit();
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.FAILED, saved.workflowStatus());
        assertEquals(List.of(new AnalysisWorkflowAudit.EngineAudit("test-engine", AnalysisResult.Status.SUCCESS)),
                saved.engines());
    }

    @Test
    void invalidTimeframeDoesNotAttemptAudit() {
        assertThrows(IllegalArgumentException.class, () -> service.analyze("NIFTY", "invalid"));
        verifyNoInteractions(audit, candles, feed, engine);
    }

    @Test
    void oversizedAndInvalidInstrumentMetadataCannotTurnOriginalFailureIntoDatabaseFailure() {
        for (String instrument : List.of("X".repeat(65), "PRIVATE\nVALUE", "")) {
            IllegalArgumentException failure = new IllegalArgumentException("invalid instrument");
            when(candles.prepare(instrument, CandleTimeframe.ONE_MINUTE)).thenThrow(failure);
            assertSame(failure, assertThrows(IllegalArgumentException.class, () -> service.analyze(instrument, "1m")));
        }
        ArgumentCaptor<AnalysisWorkflowAudit> captor = ArgumentCaptor.forClass(AnalysisWorkflowAudit.class);
        verify(audit, org.mockito.Mockito.times(3)).persist(captor.capture());
        for (AnalysisWorkflowAudit saved : captor.getAllValues()) {
            assertNull(saved.instrument());
            assertEquals(AnalysisWorkflowAudit.WorkflowStatus.FAILED, saved.workflowStatus());
        }
    }

    @Test
    void nullInstrumentFailureAfterValidTimeframeStillHasSafeAudit() {
        assertThrows(NullPointerException.class, () -> service.analyze(null, "1m"));
        AnalysisWorkflowAudit saved = capturedAudit();
        assertNull(saved.instrument());
        assertEquals(AnalysisWorkflowAudit.WorkflowStatus.FAILED, saved.workflowStatus());
    }

    private void prepareSuccess() {
        when(candles.prepare("NIFTY", CandleTimeframe.ONE_MINUTE))
                .thenReturn(new CandlePreparationService.PreparedCandles(
                        new CandlePreparation("test", "NSE", "token", "1m", 5,
                                Instant.now(), Instant.now(), 0, 0, "NO_DATA", "no data"),
                        List.of()));
        when(feed.prepare("NIFTY")).thenReturn(new LiveFeedPreparation("DISABLED", "disabled"));
        when(engine.getEngineName()).thenReturn("test-engine");
        when(engine.analyze(any(AnalysisContext.class))).thenAnswer(invocation -> {
            AnalysisContext context = invocation.getArgument(0);
            return new AnalysisResult(
                    context.instrument(), "test-engine", "1", context.timeframe(), Instant.now(),
                    "NONE", 0, List.of("private evidence"), null, null, AnalysisResult.Status.SUCCESS, null);
        });
    }

    private RuntimeException auditFailure() {
        RuntimeException failure = new DataAccessResourceFailureException("database unavailable");
        doThrow(failure).when(audit).persist(any());
        return failure;
    }

    private AnalysisWorkflowAudit capturedAudit() {
        ArgumentCaptor<AnalysisWorkflowAudit> captor = ArgumentCaptor.forClass(AnalysisWorkflowAudit.class);
        verify(audit).persist(captor.capture());
        verifyNoMoreInteractions(audit);
        return captor.getValue();
    }
}
