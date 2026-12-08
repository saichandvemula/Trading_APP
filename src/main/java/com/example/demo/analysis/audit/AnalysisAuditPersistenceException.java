package com.example.demo.analysis.audit;

public class AnalysisAuditPersistenceException extends RuntimeException {

    public AnalysisAuditPersistenceException(RuntimeException cause) {
        super("Analysis audit persistence failed", cause);
    }
}
