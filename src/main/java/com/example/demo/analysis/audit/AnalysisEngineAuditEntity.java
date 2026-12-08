package com.example.demo.analysis.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "analysis_engine_audit")
public class AnalysisEngineAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_audit_id", nullable = false)
    private AnalysisWorkflowAuditEntity workflowAudit;

    @Column(name = "engine_name", nullable = false, length = 96)
    private String engineName;

    @Column(name = "engine_status", nullable = false, length = 16)
    private String engineStatus;

    protected AnalysisEngineAuditEntity() {
    }

    AnalysisEngineAuditEntity(AnalysisWorkflowAuditEntity workflowAudit, String engineName, String engineStatus) {
        this.workflowAudit = workflowAudit;
        this.engineName = engineName;
        this.engineStatus = engineStatus;
    }

    public Long getId() {
        return id;
    }

    public String getEngineName() {
        return engineName;
    }

    public String getEngineStatus() {
        return engineStatus;
    }
}
