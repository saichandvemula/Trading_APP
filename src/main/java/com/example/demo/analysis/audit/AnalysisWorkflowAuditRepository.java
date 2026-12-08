package com.example.demo.analysis.audit;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AnalysisWorkflowAuditRepository extends JpaRepository<AnalysisWorkflowAuditEntity, Long> {
}
