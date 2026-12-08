package com.example.demo.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.demo.analysis.audit.AnalysisAuditPersistenceException;
import com.example.demo.service.AnalysisWorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AnalysisController.class)
class AnalysisAuditFailureApiTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AnalysisWorkflowService workflow;

    @Test
    void auditFailureReturnsAnExplicitSanitizedServerError() throws Exception {
        when(workflow.analyze(anyString(), anyString())).thenThrow(
                new AnalysisAuditPersistenceException(new IllegalStateException("private database detail")));

        mockMvc.perform(post("/api/v1/analysis/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instrument\":\"NIFTY\",\"timeframe\":\"15m\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(jsonPath("$.message").value("Analysis audit persistence failed"))
                .andExpect(content().string(not(containsString("private database detail"))));
    }
}
