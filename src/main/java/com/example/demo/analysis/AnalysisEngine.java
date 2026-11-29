package com.example.demo.analysis;

public interface AnalysisEngine {

    String getEngineName();

    AnalysisResult analyze(AnalysisContext context);
}
