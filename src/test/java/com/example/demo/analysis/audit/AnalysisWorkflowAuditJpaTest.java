package com.example.demo.analysis.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.demo.analysis.AnalysisResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(showSql = false)
@Import(AnalysisWorkflowAuditPersistenceService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AnalysisWorkflowAuditJpaTest {

    @Autowired
    private AnalysisWorkflowAuditPersistenceService service;

    @Autowired
    private AnalysisWorkflowAuditRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clearAudits() {
        repository.deleteAll();
    }

    @Test
    void savesWorkflowAndEngineRowsTogether() {
        service.persist(audit("test-engine"));

        assertEquals(1, repository.count());
        assertEquals(1, jdbc.queryForObject("select count(*) from analysis_engine_audit", Integer.class));
        assertEquals("FAILED", jdbc.queryForObject(
                "select workflow_status from analysis_workflow_audit", String.class));
        assertEquals("DEGRADED", jdbc.queryForObject(
                "select engine_status from analysis_engine_audit", String.class));
    }

    @Test
    void rollsBackWorkflowWhenEngineInsertFails() {
        assertThrows(RuntimeException.class, () -> service.persist(audit("X".repeat(97))));

        assertEquals(0, repository.count());
        assertEquals(0, jdbc.queryForObject("select count(*) from analysis_engine_audit", Integer.class));
    }

    private AnalysisWorkflowAudit audit(String engineName) {
        return new AnalysisWorkflowAudit(
                null, null, "1m", Instant.now(), Instant.now(), AnalysisWorkflowAudit.WorkflowStatus.FAILED,
                List.of(new AnalysisWorkflowAudit.EngineAudit(engineName, AnalysisResult.Status.DEGRADED)));
    }
}
