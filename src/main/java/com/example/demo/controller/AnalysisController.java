package com.example.demo.controller;

import com.example.demo.analysis.AnalysisWorkflowResponse;
import com.example.demo.dto.AnalysisWorkflowRequest;
import com.example.demo.service.AnalysisWorkflowService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/analysis")
public class AnalysisController {

    private final AnalysisWorkflowService analysisWorkflowService;

    public AnalysisController(AnalysisWorkflowService analysisWorkflowService) {
        this.analysisWorkflowService = analysisWorkflowService;
    }

    @PostMapping("/analyze")
    public AnalysisWorkflowResponse analyze(@Valid @RequestBody AnalysisWorkflowRequest request) {
        return analysisWorkflowService.analyze(request.instrument(), request.timeframe());
    }
}
