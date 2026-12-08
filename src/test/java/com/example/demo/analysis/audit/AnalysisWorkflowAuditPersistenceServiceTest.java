package com.example.demo.analysis.audit;

import com.example.demo.analysis.AnalysisResult;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

class AnalysisWorkflowAuditPersistenceServiceTest {

    @Test
    void persistsOnlyWorkflowAndEngineMetadata() {
        AnalysisWorkflowAuditRepository repository = mock(AnalysisWorkflowAuditRepository.class);
        AnalysisWorkflowAuditPersistenceService service = new AnalysisWorkflowAuditPersistenceService(repository);
        Instant startedAt = Instant.parse("2026-12-01T04:00:00Z");
        Instant completedAt = startedAt.plusSeconds(5);

        service.persist(new AnalysisWorkflowAudit(
                "request-123",
                "NIFTY",
                "1m",
                startedAt,
                completedAt,
                AnalysisWorkflowAudit.WorkflowStatus.COMPLETED,
                List.of(
                        new AnalysisWorkflowAudit.EngineAudit("trend", AnalysisResult.Status.SUCCESS),
                        new AnalysisWorkflowAudit.EngineAudit("momentum", AnalysisResult.Status.FAILED)
                )
        ));

        ArgumentCaptor<AnalysisWorkflowAuditEntity> captor =
                ArgumentCaptor.forClass(AnalysisWorkflowAuditEntity.class);
        verify(repository).saveAndFlush(captor.capture());
        AnalysisWorkflowAuditEntity saved = captor.getValue();
        assertEquals("request-123", saved.getCorrelationId());
        assertEquals("NIFTY", saved.getInstrument());
        assertEquals("1m", saved.getTimeframe());
        assertEquals(startedAt, saved.getStartedAt());
        assertEquals(completedAt, saved.getCompletedAt());
        assertEquals("COMPLETED", saved.getWorkflowStatus());
        assertEquals(List.of("trend:SUCCESS", "momentum:FAILED"),
                saved.getEngines().stream()
                        .map(engine -> engine.getEngineName() + ":" + engine.getEngineStatus())
                        .toList());
    }

    @Test
    void propagatesPersistenceFailure() {
        AnalysisWorkflowAuditRepository repository = mock(AnalysisWorkflowAuditRepository.class);
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("database unavailable");
        when(repository.saveAndFlush(org.mockito.ArgumentMatchers.any(AnalysisWorkflowAuditEntity.class)))
                .thenThrow(failure);
        AnalysisWorkflowAuditPersistenceService service = new AnalysisWorkflowAuditPersistenceService(repository);
        AnalysisWorkflowAudit audit = new AnalysisWorkflowAudit(
                null, "NIFTY", "1m", Instant.now(), Instant.now(),
                AnalysisWorkflowAudit.WorkflowStatus.COMPLETED, List.of());

        DataAccessResourceFailureException thrown =
                assertThrows(DataAccessResourceFailureException.class, () -> service.persist(audit));

        assertEquals(failure, thrown);
    }
}
