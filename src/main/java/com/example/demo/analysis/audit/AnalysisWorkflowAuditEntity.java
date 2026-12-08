package com.example.demo.analysis.audit;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "analysis_workflow_audit")
public class AnalysisWorkflowAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Column(length = 64)
    private String instrument;

    @Column(nullable = false, length = 8)
    private String timeframe;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    @Column(name = "workflow_status", nullable = false, length = 16)
    private String workflowStatus;

    @OneToMany(mappedBy = "workflowAudit", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.LAZY)
    private List<AnalysisEngineAuditEntity> engines = new ArrayList<>();

    protected AnalysisWorkflowAuditEntity() {
    }

    public AnalysisWorkflowAuditEntity(AnalysisWorkflowAudit audit) {
        this.correlationId = audit.correlationId();
        this.instrument = audit.instrument();
        this.timeframe = audit.timeframe();
        this.startedAt = audit.startedAt();
        this.completedAt = audit.completedAt();
        this.workflowStatus = audit.workflowStatus().name();
        for (AnalysisWorkflowAudit.EngineAudit engine : audit.engines()) {
            engines.add(new AnalysisEngineAuditEntity(this, engine.engineName(), engine.status().name()));
        }
    }

    public Long getId() {
        return id;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getInstrument() {
        return instrument;
    }

    public String getTimeframe() {
        return timeframe;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public String getWorkflowStatus() {
        return workflowStatus;
    }

    public List<AnalysisEngineAuditEntity> getEngines() {
        return List.copyOf(engines);
    }
}
