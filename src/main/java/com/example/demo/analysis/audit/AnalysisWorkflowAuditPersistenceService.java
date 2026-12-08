package com.example.demo.analysis.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalysisWorkflowAuditPersistenceService {

    private final AnalysisWorkflowAuditRepository repository;

    public AnalysisWorkflowAuditPersistenceService(AnalysisWorkflowAuditRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void persist(AnalysisWorkflowAudit audit) {
        repository.saveAndFlush(new AnalysisWorkflowAuditEntity(audit));
    }
}
