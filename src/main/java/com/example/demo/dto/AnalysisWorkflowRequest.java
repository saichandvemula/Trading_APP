package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;

public record AnalysisWorkflowRequest(
        @NotBlank String instrument,
        @NotBlank String timeframe
) {
}
