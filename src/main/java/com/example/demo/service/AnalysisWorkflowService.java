package com.example.demo.service;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.AnalysisWorkflowResponse;
import com.example.demo.analysis.audit.AnalysisWorkflowAudit;
import com.example.demo.analysis.audit.AnalysisAuditPersistenceException;
import com.example.demo.analysis.audit.AnalysisWorkflowAuditPersistenceService;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandleTimeframe;
import com.example.demo.marketdata.LiveFeedPreparation;
import com.example.demo.marketdata.LiveFeedPreparationService;
import com.example.demo.observability.CorrelationIdFilter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

@Service
public class AnalysisWorkflowService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AnalysisWorkflowService.class);

    private final List<AnalysisEngine> engines;
    private final CandlePreparationService candlePreparationService;
    private final LiveFeedPreparationService liveFeedPreparationService;
    private final AnalysisWorkflowAuditPersistenceService auditPersistenceService;

    public AnalysisWorkflowService(
            List<AnalysisEngine> engines, CandlePreparationService candlePreparationService,
            LiveFeedPreparationService liveFeedPreparationService,
            AnalysisWorkflowAuditPersistenceService auditPersistenceService
    ) {
        this.engines = List.copyOf(engines);
        this.candlePreparationService = candlePreparationService;
        this.liveFeedPreparationService = liveFeedPreparationService;
        this.auditPersistenceService = auditPersistenceService;
    }

    public AnalysisWorkflowResponse analyze(String instrument, String timeframe) {
        Instant startedAt = Instant.now();
        CandleTimeframe selectedTimeframe = CandleTimeframe.parse(timeframe);
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        String normalizedInstrument = null;
        List<AnalysisResult> results = new ArrayList<>();
        AnalysisWorkflowResponse response;
        try {
            normalizedInstrument = instrument.trim().toUpperCase(Locale.ROOT);
            CandlePreparationService.PreparedCandles prepared =
                    candlePreparationService.prepare(normalizedInstrument, selectedTimeframe);
            LiveFeedPreparation liveFeed = liveFeedPreparationService.prepare(normalizedInstrument);
            AnalysisContext context = new AnalysisContext(
                    normalizedInstrument, selectedTimeframe.label(), Instant.now(), prepared.candles(),
                    prepared.summary().status());
            for (AnalysisEngine engine : engines) {
                results.add(runEngine(engine, context));
            }
            int failedEngines = (int) results.stream()
                    .filter(result -> result.status() == AnalysisResult.Status.FAILED)
                    .count();
            int successfulEngines = (int) results.stream()
                    .filter(result -> result.status() == AnalysisResult.Status.SUCCESS)
                    .count();
            int degradedEngines = (int) results.stream()
                    .filter(result -> result.status() == AnalysisResult.Status.DEGRADED)
                    .count();
            int coveragePercent = results.isEmpty() ? 0 : successfulEngines * 100 / results.size();
            Instant completedAt = Instant.now();
            response = new AnalysisWorkflowResponse(
                    normalizedInstrument,
                    selectedTimeframe.label(),
                    completedAt,
                    prepared.summary(),
                    liveFeed,
                    results.size(),
                    successfulEngines,
                    degradedEngines,
                    failedEngines,
                    coveragePercent,
                    "Percentage of engines reporting SUCCESS; not calculation coverage, data completeness or accuracy",
                    List.copyOf(results)
            );
        } catch (RuntimeException exception) {
            persistAudit(correlationId, normalizedInstrument, selectedTimeframe.label(), startedAt,
                    Instant.now(), AnalysisWorkflowAudit.WorkflowStatus.FAILED, results);
            LOGGER.error("Analysis workflow failed: timeframe={}, exceptionClass={}",
                    selectedTimeframe.label(), exception.getClass().getName());
            throw exception;
        }
        persistAudit(correlationId, normalizedInstrument, selectedTimeframe.label(), startedAt,
                response.completedAt(), AnalysisWorkflowAudit.WorkflowStatus.COMPLETED, results);
        LOGGER.info("Analysis workflow completed: instrument={}, timeframe={}, totalEngines={}, "
                        + "successfulEngines={}, degradedEngines={}, failedEngines={}, correlationId={}",
                normalizedInstrument, selectedTimeframe.label(), response.totalEngines(),
                response.successfulEngines(), response.degradedEngines(), response.failedEngines(), correlationId);
        return response;
    }

    private void persistAudit(String correlationId, String instrument, String timeframe, Instant startedAt,
            Instant completedAt, AnalysisWorkflowAudit.WorkflowStatus status, List<AnalysisResult> results) {
        try {
            auditPersistenceService.persist(new AnalysisWorkflowAudit(
                    correlationId, instrument, timeframe, startedAt, completedAt, status,
                    results.stream().filter(result -> result != null && result.status() != null)
                            .map(result -> new AnalysisWorkflowAudit.EngineAudit(
                                    result.engineName(), result.status()))
                            .toList()));
        } catch (RuntimeException exception) {
            LOGGER.error("Analysis audit persistence failed: exceptionClass={}", exception.getClass().getName());
            throw new AnalysisAuditPersistenceException(exception);
        }
    }

    private AnalysisResult runEngine(AnalysisEngine engine, AnalysisContext context) {
        String engineName = engine.getEngineName();
        try {
            return engine.analyze(context);
        } catch (RuntimeException exception) {
            LOGGER.error("Analysis engine failed: engine={}, instrument={}, timeframe={}, exceptionClass={}",
                    engineName, context.instrument(), context.timeframe(), exception.getClass().getName());
            return AnalysisResult.failed(context, engineName);
        }
    }
}
